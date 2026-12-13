// 소켓 연결과 종료를 관리한다.
package l1j.server.server.model.network.core.connection;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.diagnostics.CProfile;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.buffer.Disassemble;
import l1j.server.server.model.network.codec.SocketSecureKey;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport.Connection;

public abstract class CSocket extends CIOSocket {
    private static final Logger LOG = Logger.getLogger(CUserSocket.class.getName());
    volatile int _disconnecting;
    volatile long _partialReadStartedNs;
    static final int READ_PASS_MIN_BUFFERED_BYTES = 64;
    static final int FUSED_READ_MAX_BYTES = 256;
    int _readOffset;
    boolean _readPassBurstActive;
    static final VarHandle DISCONNECTING, PARTIAL_READ_STARTED;
    static {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup();
            DISCONNECTING = lookup.findVarHandle(CSocket.class, "_disconnecting", int.class);
            PARTIAL_READ_STARTED = lookup.findVarHandle(CSocket.class, "_partialReadStartedNs", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    volatile long _networkWriteProgress;
    volatile long _partialReadPausedAtNs;
    CIOBufferEx[] _pending;
    final int _maxQueuedFrames;
    static final int WRITE_DONE = 1;
    static final int WRITE_FAILED = 2;
    static final int GATHER_DONE = 3;
    static final int GATHER_FAILED = 4;
    int _head;
    int _tail;
    int _queued;
    int _stagedSends;
    static final int MAX_PENDING_WIRE_BYTES = 2 * 1024 * 1024;
    static final boolean SEND_READ_WATERMARK = true;
    static final int SEND_READ_HIGH_WATER_BYTES = 256 * 1024;
    static final int SEND_READ_LOW_WATER_BYTES = SEND_READ_HIGH_WATER_BYTES / 2;
    static final int SEND_READ_HIGH_WATER_FRAMES = 256;
    static final int SEND_READ_LOW_WATER_FRAMES = SEND_READ_HIGH_WATER_FRAMES / 2;
    int _outstandingWireBytes;
    int _reservedWireBytes;
    int _outstandingFrames;
    int _reservedDirect;
    static final int GATHER_MAX_FRAMES = 8;
    static final int GATHER_MAX_BYTES = 64 * 1024;
    CIOBufferEx[] _gatherFrames;
    int _zeroWriteCompletions;

    CSocket(Connection peer, long id, CIOBufferPool pool, int maxQueuedFrames) {
        super(peer, id, pool);
        _maxQueuedFrames = maxQueuedFrames;
    }

    abstract void onSendProgress();

    public abstract boolean isConnected();
    public abstract void disconnect();
    public abstract int incrementEmptyPacketCount();
    public abstract void resetEmptyPacketCount();
    abstract boolean dispatchPlaintext(Disassemble decoded);
    abstract void beginReadPassSendBurst();
    abstract void endReadPassSendBurst();

    private static final class DecodeState {
        final Disassemble buffer = new Disassemble();
        boolean active;
        DecodeState nested;
    }
    private static final ThreadLocal<DecodeState> DECODE = ThreadLocal.withInitial(DecodeState::new);
    private static DecodeState acquireDecodeState() {
        DecodeState state = DECODE.get();
        while (state.active) {
            if (state.nested == null) state.nested = new DecodeState();
            state = state.nested;
        }
        state.active = true;
        return state;
    }
    private volatile SocketSecureKey _cryptor;
    private volatile boolean _handshakePlainPending;
    public void SetKey(long seed) {
        final SocketSecureKey cryptor = new SocketSecureKey();
        cryptor.initKey(seed);
        _cryptor = cryptor;
        _handshakePlainPending = true;
    }
    public void clearCipher() {
        _handshakePlainPending = false;
        _cryptor = null;
    }
    public boolean encrypt(Assemble buffer, int offset, int length) {
        if (_handshakePlainPending) {
            _handshakePlainPending = false;
            return true;
        }
        final SocketSecureKey cipher = _cryptor;
        if (cipher == null) return true;
        try {
            cipher.encrypt(buffer, offset, length);
            return true;
        } catch (Exception error) {
            LOG.log(Level.SEVERE, "[CUserSocket] packet encryption failed", error);
            return false;
        }
    }
    private boolean encryptActionBurst(Assemble writer, int frameCount) {
        int frameOffset = 0;
        if (_handshakePlainPending) {
            _handshakePlainPending = false;
            frameOffset = Long.BYTES;
            frameCount--;
        }
        final SocketSecureKey cipher = _cryptor;
        if (cipher == null) return true;
        try {
            cipher.encryptActionBurst(writer, frameOffset, frameCount);
            return true;
        } catch (Exception error) {
            LOG.log(Level.SEVERE, "[CUserSocket] packet encryption failed", error);
            return false;
        }
    }

    public boolean decrypt(Disassemble buffer, int offset, int length) {
        final SocketSecureKey cipher = _cryptor;
        if (cipher == null) return true;
        try {
            cipher.decrypt(buffer, offset, length);
            return true;
        } catch (Exception error) {
            LOG.log(Level.WARNING, "[CUserSocket] packet decryption failed", error);
            return false;
        }
    }

    private boolean PreparePacket(Assemble writer, int offset, int length) {
        final long stamp = CProfile.Begin(CProfile.SEND);
        if (stamp == 0L) return encrypt(writer, offset, length);
        final int opcode = writer.readByte(offset) & 0xff;
        try {
            return encrypt(writer, offset, length);
        } finally {
            CProfile.End(CProfile.SEND, opcode, stamp, length + CIOBufferPool.HEADER_BYTES);
        }
    }

    private boolean PrepareActionBurst(Assemble writer, int frames) {
        final long stamp = CProfile.Begin(CProfile.SEND);
        if (stamp == 0L) return encryptActionBurst(writer, frames);
        final int opcode = writer.readByte(CIOBufferPool.HEADER_BYTES) & 0xff;
        try {
            return encryptActionBurst(writer, frames);
        } finally {
            CProfile.End(CProfile.SEND, opcode, stamp, frames * Long.BYTES, frames);
        }
    }

    final boolean preparePackedEncryption(CIOBufferEx lease) {
        final Assemble writer = lease.writer();
        final int length = lease.wireLength();
        if (lease._actionOnly) {
            final int frameCount = lease._frameCount;
            if (length != frameCount * Long.BYTES) return false;
            if (frameCount >= 4) return PrepareActionBurst(writer, frameCount);
            for (int offset = 0; offset < length; offset += Long.BYTES) {
                if (!PreparePacket(writer, offset + CIOBufferPool.HEADER_BYTES, 6)) return false;
            }
            return true;
        }
        final ByteBuffer bytes = lease.buffer();
        int offset = 0;
        while (offset < length) {
            if (length - offset < CIOBufferPool.HEADER_BYTES) return false;
            final int frameLength = Short.toUnsignedInt(bytes.getShort(offset));
            if (frameLength <= CIOBufferPool.HEADER_BYTES
                    || frameLength > length - offset) return false;
            if (!PreparePacket(writer,
                    offset + CIOBufferPool.HEADER_BYTES,
                    frameLength - CIOBufferPool.HEADER_BYTES)) return false;
            offset += frameLength;
        }
        return true;
    }

    @Override final boolean tryOwnReadWritePass() {
        if (!READ_WRITE_OWNER_FUSION || _closed != 0 || _closing != 0
                || _sendReadPaused || _readYielded || _reading == null || _readOffset != 0) return false;
        final ByteBuffer recv = _reading.buffer();
        final int filled = recv.position();
        if (filled < CIOBufferPool.HEADER_BYTES + 1
                || filled > FUSED_READ_MAX_BYTES
                || Short.toUnsignedInt(recv.getShort(0)) != filled) return false;
        if ((int) SOCKET_PENDING.getVolatile(this) != 0
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead
                || (COALESCE_SEND_START
                    && (int) SOCKET_START_PENDING.getAcquire(this) != 0)
                || (long) WRITE_EVENT.getVolatile(this) != 0L) return false;
        if (!SOCKET_DRAINING.compareAndSet(this, 0, 1)) return false;
        if ((int) SOCKET_PENDING.getVolatile(this) != 0
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead
                || (COALESCE_SEND_START
                    && (int) SOCKET_START_PENDING.getAcquire(this) != 0)
                || (long) WRITE_EVENT.getVolatile(this) != 0L) {
            drainSocketCallbacksAcquired();
            return false;
        }
        _socketOwner = Thread.currentThread();
        _readSocketOwnerActive = true;
        return true;
    }

    @Override final boolean onReadSingleCompleteFrame() {
        _readYielded = false;
        if (_closed != 0 || _closing != 0 || _sendReadPaused) return OnRead();
        final ByteBuffer recv = _reading.buffer();
        final int wireLength = recv.position();
        recv.flip();
        if (!onReadFrame(recv, CIOBufferPool.HEADER_BYTES,
                wireLength - CIOBufferPool.HEADER_BYTES) || _closed != 0) return false;
        recv.position(wireLength);
        _partialReadStartedNs = 0L;
        if (_closing != 0) return true;
        if (_sendReadPaused) _readYielded = true;
        recv.clear();
        return true;
    }

    private void refreshPartialReadDeadline(ByteBuffer inbound) {
        final int buffered = inbound.position() - _readOffset;
        if (buffered == 0) {
            _partialReadStartedNs = 0L;
            return;
        }
        if (buffered >= CIOBufferPool.HEADER_BYTES) {
            final int frameBytes = Short.toUnsignedInt(inbound.getShort(_readOffset));
            if (frameBytes >= CIOBufferPool.HEADER_BYTES && frameBytes <= buffered) {
                _partialReadStartedNs = 0L;
                return;
            }
        }
        if (_partialReadStartedNs == 0L) _partialReadStartedNs = System.nanoTime();
    }

    @Override final boolean OnRead() {
        _readYielded = false;
        ByteBuffer recv = _reading.buffer();
        final int filled = recv.position() - _readOffset;
        if (filled == 0) return true;
        boolean passBurst = false;
        if (filled >= READ_PASS_MIN_BUFFERED_BYTES) {
            final int first = Short.toUnsignedInt(recv.getShort(_readOffset));
            if (first >= CIOBufferPool.HEADER_BYTES
                    && first <= filled - CIOBufferPool.HEADER_BYTES) {
                final int second = Short.toUnsignedInt(recv.getShort(_readOffset + first));
                passBurst = second >= CIOBufferPool.HEADER_BYTES
                        && second <= filled - first;
            }
        }
        if (passBurst) {
            beginReadPassSendBurst();
            _readPassBurstActive = true;
        }
        try {
        recv.flip().position(_readOffset);
        final boolean javaTransport = true;
        final int frameBudget = javaTransport
                ? Math.max(1, CIOConfig.MAX_PACKETS_PER_COMPLETION) : Integer.MAX_VALUE;
        int completed = 0;
        while (recv.remaining() >= CIOBufferPool.HEADER_BYTES) {
            if (_closing != 0) break;
            if (_sendReadPaused) {
                _readYielded = true;
                break;
            }
            final int start = recv.position();
            final int wireLength = Short.toUnsignedInt(recv.getShort(start));
            if (wireLength < CIOBufferPool.HEADER_BYTES
                    || wireLength > CIOBufferPool.MAX_WIRE_BYTES) return false;
            if (recv.remaining() < wireLength) break;
            if (completed == frameBudget) {
                _readYielded = true;
                break;
            }
            completed++;
            _partialReadStartedNs = 0L;
            final boolean accepted = onReadFrame(recv, start + CIOBufferPool.HEADER_BYTES,
                    wireLength - CIOBufferPool.HEADER_BYTES);
            if (!accepted || (_closed != 0)) return false;
            recv.position(start + wireLength);
            if (_closing != 0) break;
            if (_sendReadPaused) {
                _readYielded = true;
                break;
            }
        }
        if (_closing != 0) return true;
        if (!recv.hasRemaining()) {
            recv.clear();
            _readOffset = 0;
        } else if (recv.position() == 0 || javaTransport && (recv.limit() < recv.capacity() || _readYielded)) {
            _readOffset = recv.position();
            final int buffered = recv.limit();
            recv.clear();
            recv.position(buffered);
        } else {
            recv.compact();
            _readOffset = 0;
        }
        if (!recv.hasRemaining()) {
            if (_readYielded) return true;
            if (recv.position() < CIOBufferPool.HEADER_BYTES) return false;
            final int wireLength = Short.toUnsignedInt(recv.getShort(0));
            if (wireLength <= recv.capacity()) return false;
            final CIOBufferEx large = _pool.acquireLargeRecv(_affinityShard);
            if (large == null) return false;
            recv.flip();
            large.buffer().put(recv);
            final CIOBufferEx old = _reading;
            _reading = large;
            _pool.release(old);
        } else if (_reading.buffer().capacity() > CIOBufferPool.RECV_BYTES
                && recv.position() == 0) {
            final CIOBufferEx compact = _pool.acquireRecv(_affinityShard);
            if (compact != null) {
                final CIOBufferEx old = _reading;
                _reading = compact;
                _pool.release(old);
            }
        }
        refreshPartialReadDeadline(_reading.buffer());
        return true;
        } finally {
            if (passBurst) {
                _readPassBurstActive = false;
                endReadPassSendBurst();
            }
        }
    }

    private boolean onReadFrame(ByteBuffer wire, int bodyStart, int bodyLength) {
        if (_closing != 0) return _closed == 0 && _disconnecting == 0;
        if (!this.isConnected()) return false;

        if (bodyLength == 0) {
            if (this.incrementEmptyPacketCount() <= CIOConfig.PACKET_LIMIT_PER_SEC) {
                return true;
            }
            this.disconnect();
            return false;
        }
        this.resetEmptyPacketCount();

        if (bodyLength < 8) {
            this.disconnect();
            return false;
        }

        final DecodeState state = acquireDecodeState();
        try {
            final Disassemble decoded = state.buffer;
            decoded.resetTrusted(wire, bodyStart, bodyLength);
            if (decrypt(decoded, 0, bodyLength)) {
                int bytes = bodyLength - 4;
                decoded.limit(bytes);
                return dispatchPlaintext(decoded);
            }
            return false;
        } catch (Throwable error) {
            LOG.log(Level.WARNING, "[I/O OnRead] packet decode failed", error);
            return false;
        } finally {
            state.buffer.clear();
            state.active = false;
        }
    }

    @Override final void releaseFusedReadSendOwner() {
        if (!_readSocketOwnerActive) return;
        if (_socketOwner != Thread.currentThread()
                || (int) SOCKET_DRAINING.getVolatile(this) == 0)
            throw new IllegalStateException("fused READ lost socket serializer ownership");
        _readSocketOwnerActive = false;
        drainSocketCallbacksAcquired();
    }

    final boolean canAdmitBytes(int count) {
        return count > 0 && count <= MAX_PENDING_WIRE_BYTES - _outstandingWireBytes - _reservedWireBytes;
    }

    final int physicalSendLeasesLocked() {
        return _queued + _reservedDirect + _stagedSends
                + (_writing == null ? 0 : _gatherCount > 0 ? _gatherCount : 1);
    }

    final boolean physicalSendFullLocked() {
        return physicalSendLeasesLocked() >= _maxQueuedFrames + 1;
    }

    final void bytesAdmitted(int count) {
        bytesAdmittedBatch(count, 1);
    }

    final void bytesAdmittedBatch(int wireBytes, int frames) {
        _outstandingWireBytes += wireBytes;
        _outstandingFrames += frames;
        updateSendReadPauseLocked();
    }

    final boolean updateSendReadPauseLocked() {
        if (!SEND_READ_WATERMARK) return false;
        final int bytes = _outstandingWireBytes + _reservedWireBytes;
        final int frames = _outstandingFrames + _reservedDirect;
        if (!_sendReadPaused && (bytes >= SEND_READ_HIGH_WATER_BYTES
                || frames >= SEND_READ_HIGH_WATER_FRAMES)) {
            _partialReadPausedAtNs = System.nanoTime();
            _sendReadPaused = true;
        } else if (_sendReadPaused && bytes <= SEND_READ_LOW_WATER_BYTES
                && frames <= SEND_READ_LOW_WATER_FRAMES) {
            final long pausedAt = _partialReadPausedAtNs;
            if (pausedAt != 0L) {
                final long now = System.nanoTime();
                for (;;) {
                    final long started = (long) PARTIAL_READ_STARTED.getVolatile(this);
                    if (started == 0L) break;
                    final long overlapFrom = Math.max(started, pausedAt);
                    if (now <= overlapFrom || PARTIAL_READ_STARTED.compareAndSet(this,
                            started, started + now - overlapFrom)) break;
                }
            }
            _partialReadPausedAtNs = 0L;
            _sendReadPaused = false;
            return _closed == 0 && _readActive != 0;
        }
        return false;
    }

    final boolean bytesReleased(int count, int frames) {
        _outstandingWireBytes -= count;
        _outstandingFrames -= frames;
        if (_outstandingWireBytes < 0 || _outstandingFrames < 0)
            throw new IllegalStateException("negative outstanding SEND accounting");
        return updateSendReadPauseLocked();
    }

    @Override public void onRawWrite(long bytes, boolean gather) {
        if (gather) publishWriteCompletion(GATHER_DONE, GATHER_FAILED, bytes);
        else publishWriteCompletion(WRITE_DONE, WRITE_FAILED, bytes);
    }

    final void publishWriteCompletion(int okKind, int failKind, long transferred) {

        final boolean ok = transferred >= 0L && transferred <= Integer.MAX_VALUE;
        final long event = (ok ? (transferred << 3) | okKind : failKind);
        if (!WRITE_EVENT.compareAndSet(this, 0L, event)) {
            close();
            return;
        }
        if (INLINE_WRITE_COMPLETION && deferOwnerInlineWriteCompletion(event)) return;
        if (tryRetireCommittedWriteAcrossUnpublishedSend(event)) return;
        if (!serializeSocketCallback(SOCKET_WRITE_COMPLETE, event)) {
            close();
        }
    }

    final boolean deferOwnerInlineWriteCompletion(long event) {
        if (!_socketPosting || _socketOwner != Thread.currentThread()
                || _inlineWriteCompletion != 0L) return false;
        final int active = _socketExecutingTicket ? 1 : 0;
        if ((int) SOCKET_PENDING.getVolatile(this) != active
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead
                || (COALESCE_SEND_START
                    && (int) SOCKET_START_PENDING.getAcquire(this) != 0)) {
            if (!hasUnpublishedSendBehindWriting(active)) return false;
        }
        _inlineWriteCompletion = event;
        return true;
    }

    final boolean hasUnpublishedSendBehindWriting(int active) {
        if (_writing == null || !_writing._ioPending || _closed != 0
                || (int) SOCKET_PENDING.getVolatile(this) <= active) return false;
        final int slot = (int) _socketHead & SOCKET_MASK;
        return (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, slot) == 0L;
    }

    final boolean tryRetireCommittedWriteAcrossUnpublishedSend(long event) {
        if (_socketPosting) {
            if (_closed != 0 || _socketOwner == Thread.currentThread()
                    || (int) SOCKET_PENDING.getAcquire(this) == 0
                    || (int) SOCKET_DRAINING.getAcquire(this) == 0) return false;
            final CIOBufferEx active = _writing;
            if (active == null || !active._ioPending) return false;
            _prefixWriteCompletion = event;
            drainSocketCallbacks();
            return true;
        }
        if (_closed != 0 || (int) SOCKET_PENDING.getAcquire(this) == 0) return false;
        if (SOCKET_DRAINING.compareAndSet(this, 0, 1)) {
            _socketOwner = Thread.currentThread();
            try {
                if (!hasUnpublishedSendBehindWriting(0)) return false;
                if (WRITE_EVENT.compareAndSet(this, event, 0L))
                    drainWriteCompletion(event);
                return true;
            } catch (Throwable failure) {
                close();
                return true;
            } finally {
                drainSocketCallbacksAcquired();
            }
        }
        final CIOBufferEx active = _writing;
        if (active == null || !active._ioPending) return false;
        _prefixWriteCompletion = event;
        drainSocketCallbacks();
        return true;
    }

    @Override final void drainWriteCompletion(long event) {

        final int kind = (int) (event & 7L);
        if (kind == WRITE_DONE || kind == GATHER_DONE)
            _networkWriteProgress += event >>> 3;
        if (kind == WRITE_FAILED) {
            final CIOBufferEx lease = _writing;
            if (lease != null) completeWrite(lease, false);
            else close();
            return;
        }
        if (kind == GATHER_FAILED) {
            completeGather(false);
            return;
        }
        if (kind == WRITE_DONE) {
            final CIOBufferEx lease = _writing;
            if (lease == null) { close(); return; }
            if (_closed != 0) { completeWrite(lease, false); return; }
            final ByteBuffer buffer = lease.buffer();
            if (buffer.hasRemaining()) {
                final long written = event >>> 3;

                if (written == 0L && ++_zeroWriteCompletions >= 8) {
                    completeWrite(lease, false);
                    return;
                }
                if (written != 0L) {
                    _zeroWriteCompletions = 0;
                }
                lease._ioPending = false;
                kickWrite();
            } else {
                _zeroWriteCompletions = 0;
                completeWrite(lease, true);
            }
            return;
        }
        if (kind == GATHER_DONE) {
            if (_closed != 0) { completeGather(false); return; }
            int firstRemaining = _gatherOffset;
            while (firstRemaining < _gatherCount && !_gatherBuffers[firstRemaining].hasRemaining()) ++firstRemaining;
            if (firstRemaining < _gatherCount) {
                _gatherOffset = firstRemaining;
                final long written = event >>> 3;

                if (written == 0L && ++_zeroWriteCompletions >= 8) {
                    completeGather(false);
                    return;
                }
                if (written != 0L) {
                    _zeroWriteCompletions = 0;
                }
                if (_writing == null) { close(); return; }
                _writing._ioPending = false;
                kickWrite();
            } else {
                _zeroWriteCompletions = 0;
                completeGather(true);
            }
            return;
        }
        close();
    }

    public CIOBufferEx beginOutboundFrame(int maxWireBytes) {
        return (_closed != 0) ? null : _pool.acquireSend(maxWireBytes);
    }

    final boolean ensurePendingSlot() {
        final CIOBufferEx[] old = _pending;
        if (old == null) {
            _pending = new CIOBufferEx[Math.min(_maxQueuedFrames, 8)];
            return true;
        }
        if (_queued < old.length) return true;
        if (old.length >= _maxQueuedFrames) return false;
        final int capacity = (int) Math.min((long) _maxQueuedFrames, (long) old.length << 1);
        final CIOBufferEx[] next = new CIOBufferEx[capacity];
        final int first = Math.min(_queued, old.length - _head);
        System.arraycopy(old, _head, next, 0, first);
        if (_queued > first) System.arraycopy(old, 0, next, first, _queued - first);
        _pending = next;
        _head = 0;
        _tail = _queued;
        return true;
    }

    public void abortOutboundFrame(CIOBufferEx lease) {
        if (lease == null) return;
        if (!_pool.ownsSend(lease) || !lease.reserved())
            throw new IllegalStateException("abort after commit or foreign SEND lease");
        _pool.release(lease);
    }

    @Override final boolean hasCommittedWriteReady() {
        _stateLock.lock();
        try {
            return _writing != null && !_writing._ioPending;
        } finally {
            _stateLock.unlock();
        }
    }

    @Override final void kickWrite() {
        if (!COALESCE_SEND_START) {
            if (!serializeSocketCallback(SOCKET_SEND_START, 0L)) close();
            return;
        }
        if (canExecuteOwnerControlDirect()) {
            final CIOBufferEx active = _writing;
            if (_closed == 0 && _closing == 0 && active != null && active._ioPending)
                return;
            driveWriteOnce();
            return;
        }
        SOCKET_START_PENDING.setRelease(this, 1);
        drainSocketCallbacks();
    }

    @Override final void driveWriteOnce() {
        CIOBufferEx current = null;
        boolean gather = false;
        boolean cancelled = false;
        _stateLock.lock();
        try {
            if (_writing != null && !_writing._ioPending) {
                current = _writing;
                cancelled = (_closed != 0);
                if (!cancelled && _gatherCount == 0) selectGatherLocked(current);
                gather = _gatherCount > 1;
                current._ioPending = true;
            }
        } finally {
            _stateLock.unlock();

        }

        if (current != null) {
            if (cancelled) {
                if (gather) completeGather(false);
                else completeWrite(current, false);
            } else if (gather) postGather();
            else postWrite(current);
        }
    }

    private void selectGatherLocked(CIOBufferEx current) {
        if (_queued == 0 || current.wireLength() + _pending[_head].wireLength() > GATHER_MAX_BYTES) return;
        if (_gatherFrames == null) {
            _gatherFrames = new CIOBufferEx[GATHER_MAX_FRAMES];
            _gatherBuffers = new ByteBuffer[GATHER_MAX_FRAMES];
        }
        int totalBytes = current.wireLength();
        _gatherFrames[0] = current;
        _gatherCount = 1;
        while (_queued != 0 && _gatherCount < GATHER_MAX_FRAMES) {
            final CIOBufferEx candidate = _pending[_head];
            if (totalBytes + candidate.wireLength() > GATHER_MAX_BYTES) break;
            _pending[_head] = null;
            if (++_head == _pending.length) _head = 0;
            --_queued;
            _gatherFrames[_gatherCount++] = candidate;
            totalBytes += candidate.wireLength();
        }
    }

    @Override public final void prepareRawSingleWrite(ByteBuffer first) {
        if (_queued == 0 || !SOCKET_DRAINING.compareAndSet(this, 0, 1)) return;
        _socketOwner = Thread.currentThread();
        try {
            if (!_stateLock.tryLock()) return;
            try {
                final CIOBufferEx active = _writing;
                if (_closed != 0 || _closing != 0 || _gatherCount != 0 || active == null
                        || !active._ioPending || !active._writePrepared || active.buffer() != first) return;
                selectGatherLocked(active);
                if (_gatherCount == 0) return;
                _gatherBuffers[0] = first;
                peer.promoteArmedSingleWrite(_gatherBuffers, _gatherCount);
            } finally {
                _stateLock.unlock();
            }
            if (!prepareGatherBuffers()) peer.abort();
        } catch (Throwable failure) {
            try { LOG.log(Level.WARNING, "[CIO WRITE] late gather failed remote=" + _remoteAddress, failure); }
            finally { peer.abort(); }
        } finally {
            drainSocketCallbacksAcquired();
        }
    }

    private boolean prepareGatherBuffers() {
        for (int i = _gatherOffset; i < _gatherCount; i++) {
            final CIOBufferEx lease = _gatherFrames[i];
            final ByteBuffer bytes = lease.buffer();
            if (!lease._writePrepared) {
                if (lease._packedFrames ? !preparePackedEncryption(lease)
                        : !PreparePacket(lease.writer(), CIOBufferPool.HEADER_BYTES,
                                lease.wireLength() - CIOBufferPool.HEADER_BYTES)) return false;
                bytes.limit(lease.wireLength());
                bytes.position(0);
                lease._writePrepared = true;
            }
            _gatherBuffers[i] = bytes;
        }
        return true;
    }

    final void postGather() {
        if (_closed != 0) {
            completeGather(false);
            return;
        }
        try {
            if (!prepareGatherBuffers()) {
                completeGather(false);
                return;
            }

            _socketPosting = true;
            try {
                submitTransportWrite(GATHER_WRITE);
            } finally {
                _socketPosting = false;

            }
        } catch (Throwable error) {
            LOG.log(Level.WARNING, "[CIO WRITE] gather post failed remote=" + _remoteAddress, error);
            if (INLINE_WRITE_COMPLETION && (long) WRITE_EVENT.getVolatile(this) != 0L) close();
            else completeGather(false);
        }
    }

    final void completeGather(boolean success) {

        CIOBufferEx next = null;
        boolean resumeInbound = false;
        Throwable releaseFailure = null;
        _stateLock.lock();
        try {
            if (_gatherCount <= 1 || _writing != _gatherFrames[0]) {
                close();
                return;
            }
            int releasedBytes = 0;
            int releasedFrames = 0;
            for (int i = 0; i < _gatherCount; i++) {
                final CIOBufferEx frame = _gatherFrames[i];
                releasedBytes += frame.wireLength();
                releasedFrames += frame._frameCount;
                try { _pool.release(frame); }
                catch (Throwable failed) {
                    if (releaseFailure == null) releaseFailure = failed;
                    else if (releaseFailure != failed) releaseFailure.addSuppressed(failed);
                    success = false;
                } finally {
                    _gatherFrames[i] = null;
                    _gatherBuffers[i] = null;
                }
            }
            resumeInbound = bytesReleased(releasedBytes, releasedFrames);
            _gatherCount = 0;
            _gatherOffset = 0;
            _writing = null;
            if (success && _closed == 0 && _queued != 0) {
                next = _pending[_head];
                _pending[_head] = null;
                if (++_head == _pending.length) _head = 0;
                --_queued;
                _writing = next;
                _zeroWriteCompletions = 0;
            }
        } finally {
            _stateLock.unlock();

        }
        if (releaseFailure != null) try {
            LOG.log(Level.WARNING, "[CIO WRITE] gather lease release failed remote="
                    + _remoteAddress, releaseFailure);
        } catch (Throwable ignored) { }
        if (!success) close();
        else if (next != null) {

            kickWrite();
        }
        if (resumeInbound && _closed == 0) kickRead();
        if (success && _closed == 0) notifySendSlotAvailable();
        notifyClosedWhenReleased();
    }

    final void notifySendSlotAvailable() {
        try { onSendProgress(); } catch (Throwable failure) { close(); }
    }

    final void postWrite(CIOBufferEx lease) {
        if (_closed != 0) {
            lease._ioPending = false;
            completeWrite(lease, false);
            return;
        }
        try {
            final ByteBuffer bytes = lease.buffer();
            final boolean preparing = !lease._writePrepared;
            if (preparing) {
                final Assemble writer = lease.writer();
                if (lease._packedFrames ? !preparePackedEncryption(lease)
                        : !PreparePacket(writer,
                                CIOBufferPool.HEADER_BYTES,
                                lease.wireLength() - CIOBufferPool.HEADER_BYTES)) {
                    lease._ioPending = false;
                    completeWrite(lease, false);
                    return;
                }
                bytes.limit(lease.wireLength());
                bytes.position(0);
                lease._writePrepared = true;

            }

            _socketPosting = true;
            try {
                submitTransportWrite(SINGLE_WRITE);
            } finally {
                _socketPosting = false;

            }
        } catch (Throwable error) {
            LOG.log(Level.WARNING, "[CIO WRITE] post failed remote=" + _remoteAddress, error);
            if (INLINE_WRITE_COMPLETION && (long) WRITE_EVENT.getVolatile(this) != 0L) close();
            else {
                lease._ioPending = false;
                completeWrite(lease, false);
            }
        }
    }

    final void completeWrite(CIOBufferEx lease, boolean success) {

        CIOBufferEx next = null;
        boolean resumeInbound;
        Throwable releaseFailure = null;
        _stateLock.lock();
        try {
            if (_writing != lease) {
                close();
                return;
            }
            resumeInbound = bytesReleased(lease.wireLength(), lease._frameCount);
            try { _pool.release(lease); }
            catch (Throwable failed) { releaseFailure = failed; success = false; }
            _writing = null;
            if (success && _closed == 0 && _queued != 0) {
                next = _pending[_head];
                _pending[_head] = null;
                if (++_head == _pending.length) _head = 0;
                --_queued;
                _writing = next;
                _zeroWriteCompletions = 0;
            }
        } finally {
            _stateLock.unlock();

        }
        if (releaseFailure != null) try {
            LOG.log(Level.WARNING, "[CIO WRITE] completed lease release failed remote="
                    + _remoteAddress, releaseFailure);
        } catch (Throwable ignored) { }
        if (!success) {
            close();
        } else if (next != null) {

            kickWrite();
        }
        if (resumeInbound && _closed == 0) kickRead();
        if (success && _closed == 0) notifySendSlotAvailable();
        notifyClosedWhenReleased();
    }

    public int pendingSendBytes() {
        _stateLock.lock();
        try { return _outstandingWireBytes + _reservedWireBytes; }
        finally { _stateLock.unlock(); }
    }

    public boolean isSendReadWritable() { return !_sendReadPaused; }

    public int pendingSendFrames() {
        _stateLock.lock();
        try { return physicalSendLeasesLocked(); }
        finally { _stateLock.unlock(); }
    }

    final boolean isWriteIdleLocked() {
        return _queued == 0 && _reservedDirect == 0 && _stagedSends == 0
                && _writing == null && _outstandingWireBytes == 0
                && _outstandingFrames == 0 && _reservedWireBytes == 0;
    }

    public boolean isWriteIdle() {
        _stateLock.lock();
        try { return isWriteIdleLocked(); }
        finally { _stateLock.unlock(); }
    }

    long networkWriteProgress() { return _networkWriteProgress; }
}
