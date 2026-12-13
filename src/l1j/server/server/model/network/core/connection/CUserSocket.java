// 사용자 접속부터 패킷 처리와 로그아웃까지 세션을 관리한다.
package l1j.server.server.model.network.core.connection;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.diagnostics.CProfile;
import l1j.server.server.Account;
import l1j.server.server.Opcodes;
import l1j.server.server.authd.CAccountContainer;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CAuctionBoard;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.warehouse.ClanWarehouse;
import l1j.server.server.model.inventory.warehouse.WarehouseManager;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.buffer.Disassemble;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedPacketFormat;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.sc.packet.SC_Disconnect;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport.Connection;
import l1j.server.server.model.network.packet.CBytesPacket;
import l1j.server.server.model.network.packet.CServerPacket;
import l1j.server.server.model.network.packet.IPacketWriter;
import l1j.server.server.model.network.packet.UserPacketCallbackMap;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.utill.CConnectionState;
import l1j.server.server.model.shop.NpcShopView;
import l1j.server.server.model.shop.PlayerShopView;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.ClientAutomationSession;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PlaySupport2019;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PssConfig;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CRAFT_LIST_ALL_ACK;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoOutputStream;
import l1j.server.server.storage.CacheD;

public final class CUserSocket extends CSocket {
    private static final boolean[] SESSION_OPCODE = new boolean[256];
    static {
        SESSION_OPCODE[Opcodes.C_LOGIN & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_ENTER_WORLD & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_CREATE_CUSTOM_CHARACTER & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_DELETE_CHARACTER & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_RESTART & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_QUIT & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_LOGOUT & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_CHANNEL & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_EXTENDED_PROTOBUF & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_EXTENDED & 0xFF] = true;
        SESSION_OPCODE[Opcodes.C_HYPERTEXT_INPUT_RESULT & 0xFF] = true;
    }
    public static boolean isSessionOpcode(int opcode) {
        return (opcode & ~255) == 0 && SESSION_OPCODE[opcode];
    }
    static boolean allowed(int opcode, CConnectionState state, boolean hasAccount,
                           boolean hasCharacter, boolean ready) {
        if (opcode < 0 || opcode > 255 || state == null || state == CConnectionState.DISCONNECTED) return false;
        if (opcode == (Opcodes.C_ALIVE & 255) || opcode == (Opcodes.C_QUIT & 255)
                || opcode == (Opcodes.C_EXTENDED & 255)
                || opcode == (Opcodes.C_EXTENDED_PROTOBUF & 255)
                || opcode == (Opcodes.C_CHANNEL & 255)
                || opcode == (Opcodes.C_HYPERTEXT_INPUT_RESULT & 255)) return true;
        if (opcode == (Opcodes.C_LOGIN & 255))
            return state == CConnectionState.CONNECTED && !hasAccount && !hasCharacter;
        if (opcode == (Opcodes.C_READ_NEWS & 255))
            return !hasCharacter;
        if (opcode == (Opcodes.C_CREATE_CUSTOM_CHARACTER & 255)
                || opcode == (Opcodes.C_DELETE_CHARACTER & 255)
                || opcode == (Opcodes.C_ENTER_WORLD & 255))
            return hasAccount && !hasCharacter && (state == CConnectionState.AUTHENTICATED
                    || state == CConnectionState.OUT_GAME);
        if (opcode == (Opcodes.C_RESTART & 255) || opcode == (Opcodes.C_LOGOUT & 255))
            return hasAccount;
        return state == CConnectionState.IN_GAME && hasAccount && hasCharacter && ready;
    }

    @FunctionalInterface
    public interface Closed {
        void onClosed(CUserSocket connection);
        default void onClosing(CUserSocket connection) {}
        default void onCleanupComplete(CUserSocket connection) {}
    }

    private final CIOServer registry;
    int transportAccount;
    long transportMac;
    boolean transportEntered;
    boolean cleanupIpReserved;
    private volatile long loginDeadlineNs;

    private static final Logger LOG = Logger.getLogger(CUserSocket.class.getName());
    public static final int REJECT_WIRE_BYTES = 1;
    public static final int REJECT_LOCAL_FRAMES = 2;
    public static final int REJECT_SERIALIZER = 3;
    public static final int REJECT_POOL = 4;
    public static final int REJECT_ENCODING = 5;
    private boolean rejectDirectSend(boolean optional, int reason) {
        if (optional) return false;
        return rejectSend(reason);
    }

    private volatile int _lastSendReject;
    private boolean rejectSend(int reason) {
        _lastSendReject = reason;
        return false;
    }
    private long deadlinePriorProgress,deadlineStalledSince;
    private final boolean _gameSession;
    static final long NETWORK_WRITE_STALL_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long NETWORK_GRACEFUL_CLOSE_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long NETWORK_PARTIAL_READ_NANOS = TimeUnit.SECONDS.toNanos(30);
    private volatile long _gracefulCloseStartedNs;
    private long _closeNotBeforeNs;
    private volatile boolean deadlinesConfigured;

    public void configureTransportDeadlines(boolean loginTimeout) {
        final int loginMs = loginTimeout ? CIOConfig.loginTimeoutMs() : 0;
        if (loginMs > 0) loginDeadlineNs = System.nanoTime() + loginMs * 1_000_000L;
        deadlinesConfigured = true;
        if (!requestTransportDeadline(loginMs == 0 ? 5000 : Math.min(loginMs, 5000)))
            throw new IllegalStateException("Network deadline admission failed");
    }

    @Override public void onRawDeadline() {
        if (!isOpen()) return;
        long login = loginDeadlineNs;
        long remaining = login == 0 ? Long.MAX_VALUE : login - System.nanoTime();
        int delay = transportNetworkDeadline();
        if (delay < 0 || remaining <= 0) close();
        else if (delay > 0) peer.scheduleRawDeadline(Math.min(delay, 1 + (remaining - 1) / 1_000_000));
    }

    public void onAccountChanged(Account account) {
        if (!isOpen()) return;
        final int accountId = account == null ? 0 : account.getAccountId();
        if ((account != null && accountId <= 0) || !registry.setAccount(this, accountId)) {
            close();
            throw new IllegalStateException("Account identity rejected (missing MAC, invalid account or closed socket)");
        }
    }
    public void onCharacterChanged(User pc) {
        if (isOpen() && !registry.setEntered(this, pc != null)) {
            close();
            throw new IllegalStateException("Entering-character account registration rejected");
        }
    }
    public boolean bindVerifiedMacIdentity(long identity) {
        return identity != 0 && isOpen() && registry.setMac(this, identity);
    }
    public void onSessionStateChanged(CConnectionState state) {
        if (!isOpen()) return;
        if (!registry.setState(this, state.ordinal())) {
            close();
            throw new IllegalStateException("Session registry transition rejected");
        }
        if (state.ordinal() != 0) loginDeadlineNs = 0;
    }
    private int transportNetworkDeadline() {
        _stateLock.lock();
        try {
            if(!isOpen())return 0;
            long now=System.nanoTime(),progress=networkWriteProgress();
            if(hasPendingNetworkSend()) {
                if(deadlineStalledSince==0||deadlinePriorProgress!=progress)deadlineStalledSince=now;
                if(now-deadlineStalledSince>=NETWORK_WRITE_STALL_NANOS){
                    return -1;
                }
            }else deadlineStalledSince=0;
            deadlinePriorProgress=progress;
            if (networkDeadlineExpired(now)) {
                return -1;
            }
            return (int)nextNetworkDeadlineDelayMs(now,5000);
        }finally{_stateLock.unlock();}
    }

    long nextNetworkDeadlineDelayMs(long now, long normalDelayMs) {
        _stateLock.lock();
        try {
            long delayMs = normalDelayMs;
            if (_closing != 0 && _gracefulCloseStartedNs != 0L) {
                final long remaining = NETWORK_GRACEFUL_CLOSE_NANOS
                        - (now - _gracefulCloseStartedNs);
                if (remaining > 0L)
                    delayMs = Math.min(delayMs, 1L + (remaining - 1L) / 1_000_000L);
            }
            if (_closing == 2 && _closeNotBeforeNs != 0L) {
                final long remaining = _closeNotBeforeNs - now;
                if (remaining > 0L)
                    delayMs = Math.min(delayMs, 1L + (remaining - 1L) / 1_000_000L);
            }
            return delayMs;
        } finally { _stateLock.unlock(); }
    }

    boolean hasPendingNetworkSend() {
        _stateLock.lock();
        try { return _closed == 0 && (_outstandingWireBytes != 0 || _reservedDirect != 0); }
        finally { _stateLock.unlock(); }
    }
    boolean networkDeadlineExpired(long now) {
        final long closeAt = _gracefulCloseStartedNs;
        if (closeAt != 0L && now - closeAt >= NETWORK_GRACEFUL_CLOSE_NANOS) return true;
        _stateLock.lock();
        try {
            if (_closing == 2 && _closeNotBeforeNs != 0L
                    && now - _closeNotBeforeNs >= 0L && isWriteIdleLocked()) return true;
            final long partialAt = _partialReadStartedNs;
            return partialAt != 0L && !_sendReadPaused
                    && now - partialAt >= NETWORK_PARTIAL_READ_NANOS;
        } finally {
            _stateLock.unlock();
        }
    }
    private volatile Runnable _onDrained;
    private IPacketWriter<CUserSocket> _deferredClosePacket;

    private final Closed _closedCallback;
    private volatile int _closeNotified;

    private static final VarHandle CLOSE_NOTIFIED, LIFECYCLE, ON_DRAINED;
    static {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup();
            CLOSE_NOTIFIED = lookup.findVarHandle(CUserSocket.class, "_closeNotified", int.class);
            LIFECYCLE = lookup.findVarHandle(CUserSocket.class, "socketLifecycle", int.class);
            ON_DRAINED = lookup.findVarHandle(CUserSocket.class, "_onDrained", Runnable.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final ThreadLocal<SendBurst> SEND_BURST = new ThreadLocal<>();
    private SendBurst _burstOwner;
    private int _burstWriteStartBytes = BURST_MAX_BYTES;
    private static final boolean DEFER_OWNED_BURST_DRAIN = true;
    private static final boolean FUSE_STAGED_WRITE_SELECTION = true;
    private CIOBufferEx _producerLease;
    private long _producerTicket;
    private int _payloadOrderEpoch;
    private int _producerOrderEpoch;
    private static final int BURST_MAX_BYTES = 8192;
    private static final int READ_PASS_WRITE_START_BYTES = 32 * 1024;
    private static final int BURST_INITIAL_SOCKETS = 32;
    private static final int BURST_MAX_SOCKETS = 256;

    private static final class SendBurst {
        final Thread thread = Thread.currentThread();
        CUserSocket[] sockets = new CUserSocket[BURST_INITIAL_SOCKETS];
        int size;
        int depth;
        int readPassDepth;
        boolean flushing;

        boolean attach(CUserSocket socket) {
            if (flushing) return false;
            if (socket._burstOwner == this) return true;
            if (size == sockets.length) {
                if (size >= BURST_MAX_SOCKETS) return false;
                sockets = Arrays.copyOf(sockets,
                        Math.min(BURST_MAX_SOCKETS, sockets.length << 1));
            }
            sockets[size++] = socket;
            socket._burstOwner = this;

            return true;
        }

        void flush() {
            if (flushing || size == 0) return;
            flushing = true;
            final int n = size;
            size = 0;
            try {
                for (int i = 0; i < n; i++) {
                    final CUserSocket socket = sockets[i];
                    sockets[i] = null;
                    final boolean publish;
                    boolean claimed = false;
                    CIOBufferEx fusedWrite = null;
                    boolean fusionFailed = false;
                    socket._stateLock.lock(); try {
                        publish = socket.publishProducerLeaseLocked();
                        final boolean owned = socket._burstOwner == this;
                        if (owned) {
                            socket._burstOwner = null;
                            socket._burstWriteStartBytes = BURST_MAX_BYTES;
                        }
                        if (owned && !publish) {

                                claimed = socket.claimSingleFlushOwnerLocked();
                                if (claimed) {
                                    try { fusedWrite = socket.commitSingleFlushSendLocked(); }
                                    catch (Throwable failure) { fusionFailed = true; }
                                }

                        }
                    } finally { socket._stateLock.unlock(); }
                    if (claimed) {
                        try {
                            if (fusionFailed) socket.close();
                            else if (fusedWrite != null) {
                                if (INLINE_WRITE_COMPLETION) socket._socketExecutingTicket = true;
                                try { socket.postWrite(fusedWrite); }
                                finally {
                                    if (INLINE_WRITE_COMPLETION) socket._socketExecutingTicket = false;
                                }
                            }
                        } catch (Throwable failure) {
                            socket.close();
                        } finally {
                            if (fusedWrite != null)
                                SOCKET_PENDING.getAndAdd(socket, -1);
                            socket.drainSocketCallbacksAcquired();
                        }
                        if (fusedWrite == null && !fusionFailed) {
                            try { socket.kickWrite(); }
                            catch (Throwable failure) { socket.close(); }
                        }
                    } else {
                        if (publish) socket.drainSocketCallbacks();
                        try { socket.kickWrite(); }
                        catch (Throwable failure) { socket.close(); }
                    }
                }
            } finally {
                flushing = false;
            }
        }
    }

    public static void beginSendBurst() {
        SendBurst burst = SEND_BURST.get();
        if (burst == null) {
            burst = new SendBurst();
            SEND_BURST.set(burst);
        }
        ++burst.depth;
    }

    @Override final void beginReadPassSendBurst() {
        beginSendBurst();
        ++SEND_BURST.get().readPassDepth;
    }

    @Override final void endReadPassSendBurst() {
        final SendBurst burst = SEND_BURST.get();
        if (burst == null || burst.readPassDepth <= 0)
            throw new IllegalStateException("unbalanced READ-pass SEND burst");
        --burst.readPassDepth;
        endSendBurst();
    }

    public static void endSendBurst() {
        final SendBurst burst = SEND_BURST.get();
        if (burst == null || burst.depth <= 0)
            throw new IllegalStateException("unbalanced SEND burst");
        if (--burst.depth == 0) burst.flush();
    }

    public static void flushSendBurst() {
        final SendBurst burst = SEND_BURST.get();
        if (burst != null && burst.depth != 0) burst.flush();
    }

    private CIOBufferEx _stagedPacketPack;
    private long _stagedPacketFirstTicket;
    private long _stagedPacketLastTicket;

    private CIOBufferEx _stagedBurstAction;
    private static final int PACK_MAX_FRAME_BYTES = 2048;

    CUserSocket(CIOServer registry, Connection peer, long id, CIOBufferPool pool,
            int maxQueuedFrames, Closed closedCallback, boolean gameSession) {
        super(validateSocketArguments(registry, peer, pool, maxQueuedFrames), id, pool, maxQueuedFrames);
        this.registry = registry;
        _closedCallback = closedCallback;
        _gameSession = gameSession;
    }

    private static Connection validateSocketArguments(CIOServer registry, Connection peer,
            CIOBufferPool pool, int maxQueuedFrames) {
        if (registry == null || peer == null || pool == null || maxQueuedFrames < 1)
            throw new IllegalArgumentException("invalid game socket arguments");
        return peer;
    }

    private static final int CLOSE_STARTED = 1, CLEANUP_COMPLETE = 2, SERVER_DRAIN_REPORTED = 4,
            LOGOUT_STARTED = 8, IO_DRAINED = 16, CRAFT_LIST_SENDING = 32, FORCED_CHARACTER_CLOSE = 64;
    private volatile int socketLifecycle;
    private record ForcedLogout(User pc, int stamp) { }
    private volatile ForcedLogout forcedLogout;
    private volatile CUserSocketReleaseTask terminalRelease;
    private static final AtomicReferenceFieldUpdater<CUserSocket, ForcedLogout> FORCED_LOGOUT =
            AtomicReferenceFieldUpdater.newUpdater(CUserSocket.class, ForcedLogout.class, "forcedLogout");

    private boolean markLifecycle(int event) {
        return ((int) LIFECYCLE.getAndBitwiseOr(this, event) & event) == 0;
    }

    public boolean isRetiringItemTransfers() {
        return !isClientCleanupComplete() && (_closed != 0 || _closing != 0
                || (socketLifecycle & (CLOSE_STARTED | LOGOUT_STARTED | FORCED_CHARACTER_CLOSE)) != 0);
    }

    public void onItemTransferFinished(User pc) {
        final CUserSocketReleaseTask release = terminalRelease;
        if (release != null && release.pc == pc) release.requestRelease();
    }

    public boolean requiresTransportLogout(User pc) {
        if (_activeChar != pc || !isRetiringItemTransfers()) return false;
        final CUserSocketReleaseTask release = terminalRelease;
        return release == null || release.pc != pc || release.logoutThread != Thread.currentThread();
    }

    boolean markServerDrainReported() { return markLifecycle(SERVER_DRAIN_REPORTED); }
    boolean isServerDrainReported() { return (socketLifecycle & SERVER_DRAIN_REPORTED) != 0; }
    public boolean isCraftListSending() { return (socketLifecycle & CRAFT_LIST_SENDING) != 0; }
    public boolean beginCraftListSend() {
        int state;
        do {
            state = socketLifecycle;
            if ((state & (CLOSE_STARTED | LOGOUT_STARTED | CRAFT_LIST_SENDING)) != 0
                    || !isConnected()) return false;
        } while (!LIFECYCLE.compareAndSet(this, state, state | CRAFT_LIST_SENDING));
        return true;
    }
    public void endCraftListSend() { LIFECYCLE.getAndBitwiseAnd(this, ~CRAFT_LIST_SENDING); }

    public void onTransportClosing() {
        if (!markLifecycle(CLOSE_STARTED)) return;
        final User closing = getActiveChar();
        if (closing != null) closing.dungeonTransportClosing(this);
        CWorld.playerSocketDisconnected(this);
        endCraftListSend();
        if (_gameSession) {
            _gameSessionReady = false;
            playerShopView = null;
            npcShopView = null;
        }
        if (_closedCallback != null) {
            try { _closedCallback.onClosing(this); }
            catch (Throwable failure) { LOG.log(Level.WARNING, "User-socket closing observer failed", failure); }
        }
    }
    void onTransportTerminated() {
        onTransportClosing();
        loginDeadlineNs = 0;
        markLifecycle(IO_DRAINED);
        try { cancelQueuedWrite(); }
        finally {
            close(false);
            notifyClosedWhenReleased();
        }
    }

    long[] selectorReport() {
        var remote = transportAddress();
        byte[] ip = remote.getAddress().getAddress();
        long address = (ip[0] & 255L) << 24 | (ip[1] & 255L) << 16 | (ip[2] & 255L) << 8 | ip[3] & 255L;
        return new long[] {id, id, 0, _closed != 0 ? 1 : 0, (socketLifecycle & IO_DRAINED) != 0 ? 1 : 0, 0,
                isTransportReadPending() ? 1 : 0, isTransportWritePending() ? 1 : 0, 0, 2, address, remote.getPort()};
    }

    public boolean isClientCleanupComplete() { return (socketLifecycle & CLEANUP_COMPLETE) != 0; }
    public void onClientCleanupComplete() {
        if (!markLifecycle(CLEANUP_COMPLETE)) return;
        if (_closedCallback != null) {
            try { _closedCallback.onCleanupComplete(this); }
            catch (Throwable failure) { LOG.log(Level.WARNING, "User-socket cleanup observer failed", failure); }
        }
    }

    public CUserSocket client() { return _gameSession ? this : null; }

    public boolean isClientConnected() {
        return isOpen() && _closing == 0 && _disconnecting == 0;
    }

    public int getEstimateQueueSize() { return pendingSendFrames(); }
    public void read() { startRead(); }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void enqueuePacket(IPacketWriter packet) {
        if (packet == null || !isClientConnected()) return;
        if (!_gameSession) close();
        else if (!tryWritePacket(this, packet)) close();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void requestClientClose(IPacketWriter packet) {
        if (beginClientClose()) finishClientClose(packet);
    }

    private boolean beginClientClose() {
        if (_disconnecting != 0 || !isOpen()
                || !CLOSING.compareAndSet(this, 0, 1)) return false;
        CWorld.playerSocketDisconnected(this);
        _gracefulCloseStartedNs = System.nanoTime();
        return true;
    }

    private void finishClientClose(IPacketWriter<CUserSocket> packet) {
        if (!_gameSession) {
            close();
            return;
        }
        boolean publish;
        _stateLock.lock();
        try {
            if (_closed != 0) return;
            _deferredClosePacket = packet;
            publish = publishProducerLeaseLocked();
        } finally { _stateLock.unlock(); }
        if (publish) drainSocketCallbacks();
        flushSendBurst();
        if (packet == null) CLOSING.setRelease(this, 2);
        kickWrite();
        onSendProgress();
    }

    public boolean sendAction(int objectId, int actionId) {
        if (!isClientConnected()) return false;
        if (tryWriteAction(objectId, actionId)) return true;
        close();
        return false;
    }

    public CAsyncSendConstBuffer.Source createConstBuffer(byte[] wire) {
        if (wire == null || wire.length < 3 || wire.length > 0xffff
                || ((wire[0] & 255) | ((wire[1] & 255) << 8)) != wire.length) return null;
        CAsyncSendConstBuffer.Source source = createPooledWritableConstBuffer(wire.length);
        if (source == null) return null;
        try {
            source.mutableWire.put(wire);
            source.sealJava(wire.length);
            return source;
        } catch (RuntimeException | Error failure) {
            releaseSharedSourceAfterFailure(source, failure);
            throw failure;
        }
    }

    public CIOBufferEx borrowFixedBroadcast(int kind, int opcode, boolean extended,
            int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9, int p10) {
        final CIOBufferEx source = _pool.acquireSharedSource(CIOBufferPool.SMALL_SEND_BYTES);
        if (source == null) return null;
        try {
            final ByteBuffer wire = source.buffer().order(ByteOrder.LITTLE_ENDIAN);
            wire.position(CIOBufferPool.HEADER_BYTES);
            if (extended) {
                CSharedPacketFormat.writeExtended(wire, kind, opcode, p0, p1, p2, p3, p4, p5, p6, p7, p8, p9, p10);
            } else {
                CSharedPacketFormat.writeFormatted(wire, kind, opcode, p0, p1, p2, p3);
            }
            final int length = wire.position();
            wire.put(0, (byte) length).put(1, (byte) (length >>> Byte.SIZE));
            wire.flip();
            return source;
        } catch (RuntimeException | Error failure) {
            try { releaseFixedBroadcast(source); }
            catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public void releaseFixedBroadcast(CIOBufferEx source) {
        _pool.release(source);
    }

    public CAsyncSendConstBuffer.Source createPooledExtendedConstBuffer(
            int kind, int opcode, int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9, int p10) {
        CAsyncSendConstBuffer.Source source = createPooledWritableConstBuffer();
        if (source == null) return null;
        try {
            source.mutableWire.position(2);
            CSharedPacketFormat.writeExtended(source.mutableWire, kind, opcode, p0, p1, p2, p3, p4, p5, p6, p7, p8, p9, p10);
            source.sealJava(source.mutableWire.position());
            return source;
        } catch (RuntimeException | Error failure) {
            releaseSharedSourceAfterFailure(source, failure);
            throw failure;
        }
    }

    private static void releaseSharedSourceAfterFailure(CAsyncSendConstBuffer.Source source, Throwable failure) {
        try { source.release(); }
        catch (RuntimeException | Error cleanup) {
            if (cleanup != failure) failure.addSuppressed(cleanup);
        }
    }

    public CAsyncSendConstBuffer.Source createPooledWritableConstBuffer() {
        return createPooledWritableConstBuffer(CIOBufferPool.SMALL_SEND_BYTES);
    }

    public CAsyncSendConstBuffer.Source createPooledWritableConstBuffer(int capacity) {
        CIOBufferEx lease = _pool.acquireSharedSource(capacity);
        if (lease == null) return null;
        try { return new CAsyncSendConstBuffer.Source(_pool, lease); }
        catch (RuntimeException | Error failure) {
            try { _pool.release(lease); }
            catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public void sealPooledWritableConstBuffer(CAsyncSendConstBuffer.Source source, int length) {
        source.sealJava(length);
    }

    public void requestClientCloseAfter(long delayMs) {
        if (delayMs < 0L || delayMs > 30_000L)
            throw new IllegalArgumentException("close grace must be between 0 and 30000 ms");
        final boolean deadlineConfigured;
        final boolean publish;
        _stateLock.lock();
        try {
            if (_closed != 0 || _disconnecting != 0
                    || !CLOSING.compareAndSet(this, 0, 1)) return;
            final long now = System.nanoTime();
            _gracefulCloseStartedNs = now;
            _closeNotBeforeNs = now + TimeUnit.MILLISECONDS.toNanos(delayMs);
            publish = publishProducerLeaseLocked();
            deadlineConfigured = deadlinesConfigured;
            CLOSING.setRelease(this, 2);
        } finally { _stateLock.unlock(); }
        CWorld.playerSocketDisconnected(this);
        if (publish) drainSocketCallbacks();
        flushSendBurst();
        kickWrite();
        onSendProgress();
        if (_closed == 0 && (!deadlineConfigured || !requestTransportDeadline(Math.max(1L, delayMs)))) close();
    }

    public boolean beginClientDisconnect() {
        if (!DISCONNECTING.compareAndSet(this, 0, 1)) return false;
        CWorld.playerSocketDisconnected(this);
        if (_gracefulCloseStartedNs == 0L) _gracefulCloseStartedNs = System.nanoTime();
        _closing = 1;
        ON_DRAINED.setVolatile(this, null);
        endCraftListSend();
        return true;
    }

    public void finishClientDisconnect() { close(); }
    public void onSendDrainedOwner() { onSendProgress(); }
    public boolean hasDrainWorkOnOwner() { return getEstimateQueueSize() != 0; }

    public boolean whenWriteDrained(Runnable callback) {
        if (callback == null || _closed != 0) return false;
        ON_DRAINED.setVolatile(this, callback);
        if (_closed != 0) {
            ON_DRAINED.compareAndSet(this, callback, null);
            return false;
        }
        if (isWriteIdle()) onSendProgress();
        return true;
    }

    public void cancelWriteDrainCallback() {
        ON_DRAINED.setVolatile(this, null);
    }

    @Override final void onSendProgress() {
        if (_closing == 0 && ON_DRAINED.getVolatile(this) == null) return;
        IPacketWriter<CUserSocket> finalPacket = null;
        Runnable callback = null;
        _stateLock.lock();
        try {
            if (!isWriteIdleLocked() || _closed != 0) return;
            if (_closing == 1 && _deferredClosePacket != null) {
                finalPacket = _deferredClosePacket;
                _deferredClosePacket = null;
                _closing = 3;
            } else if (_closing != 1 && _closing != 3) {
                callback = (Runnable) ON_DRAINED.getAndSet(this, null);
            }
        } finally { _stateLock.unlock(); }
        if (finalPacket != null) {
            final boolean accepted;
            try {
                accepted = tryWritePacketInternal(this, finalPacket, true);
            } catch (Throwable failed) {
                close();
                return;
            }
            if (!accepted) {
                close();
                return;
            }
            CLOSING.setRelease(this, 2);
            kickWrite();
            onSendProgress();
            return;
        }
        if (callback != null) callback.run();
        if (_closing == 2) {
            boolean closeNow;
            _stateLock.lock();
            try {
                closeNow = _closed == 0 && _closing == 2 && isWriteIdleLocked()
                        && (_closeNotBeforeNs == 0L
                                || System.nanoTime() - _closeNotBeforeNs >= 0L);
            }
            finally { _stateLock.unlock(); }
            if (closeNow) closeGracefully();
        }
    }

    public CIOFrame beginDirectFrame(int maxWireBytes) {
        return beginDirectFrame(maxWireBytes, 0, false);
    }

    public CIOFrame beginSafeDirectFrame(int maxWireBytes, int marginBytes) {
        if (maxWireBytes <= CIOBufferPool.HEADER_BYTES || maxWireBytes > CIOBufferPool.MAX_WIRE_BYTES
                || marginBytes < 0 || marginBytes > MAX_PENDING_WIRE_BYTES)
            throw new IllegalArgumentException("invalid SafeSend size or margin");
        return beginDirectFrame(maxWireBytes, marginBytes, true);
    }

    private CIOFrame beginDirectFrame(int maxWireBytes, int marginBytes, boolean optional) {
        if ((int) SOCKET_PENDING.getAcquire(this) >= SOCKET_REJECT_AT - 32)
            drainPublishedSocketCallbacks();
        int slot = -1;
        long ticket = -1L;
        boolean refused = false;
        boolean publishProducer = false;
        _stateLock.lock();
        try {
            if (_closed != 0 || _closing != 0) return null;
            if (maxWireBytes <= CIOBufferPool.HEADER_BYTES
                    || maxWireBytes > CIOBufferPool.MAX_WIRE_BYTES
                    || !canAdmitBytes(Math.max(maxWireBytes, marginBytes))) {
                rejectDirectSend(optional, REJECT_WIRE_BYTES);
                refused = true;
            } else {
                if (physicalSendFullLocked()) {
                    compactReadyStagedPacketsLocked();
                    if (physicalSendFullLocked()) {
                        rejectDirectSend(optional, REJECT_LOCAL_FRAMES);
                        refused = true;
                    }
                }
                if (!refused) for (;;) {
                    final int pending = (int) SOCKET_PENDING.getVolatile(this);
                    if (pending >= SOCKET_REJECT_AT) {
                        rejectDirectSend(optional, REJECT_SERIALIZER);
                        refused = true;
                        break;
                    }
                    if (SOCKET_PENDING.compareAndSet(this, pending, pending + 1)) break;
                }
                if (!refused) {
                    ticket = (long) SOCKET_TICKET.getAndAdd(this, 1L);
                    slot = (int) ticket & SOCKET_MASK;
                }
                if (!refused) {
                    if (_producerLease != null) {
                        ++_payloadOrderEpoch;
                        publishProducer = publishProducerLeaseLocked();
                    }
                    ++_reservedDirect;
                    _reservedWireBytes += maxWireBytes;
                    updateSendReadPauseLocked();
                }
            }
        } finally { _stateLock.unlock(); }
        if (refused) {
            if (!optional) close();
            return null;
        }

        CIOBufferEx lease = null;
        try {
            if (publishProducer) drainSocketCallbacks();
            if (_closed == 0) {
                lease = beginOutboundFrame(maxWireBytes);
                if (lease != null) {
                    final CIOFrame frame = lease.beginDirectFrame(this);
                    frame.setReservation(maxWireBytes, slot, ticket);
                    frame.setOptional(optional);
                    return frame;
                }
                rejectDirectSend(optional, REJECT_POOL);
            }
        } catch (Throwable failure) {
            rejectSend(REJECT_ENCODING);
            try { rollbackDirectBegin(maxWireBytes, slot, lease); }
            catch (Throwable cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            try { close(); }
            catch (Throwable closing) {
                if (closing != failure) failure.addSuppressed(closing);
            }
            throw failure;
        }
        try { rollbackDirectBegin(maxWireBytes, slot, lease); }
        catch (Throwable cleanup) {
            close();
            throw cleanup;
        }
        if (!optional) close();
        return null;
    }

    private void cancelReservedTicketLocked(int slot) {
        if (slot < 0) return;
        _socketSendArguments[slot] = null;
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_CANCELLED);
    }

    private void rollbackDirectBegin(int bytes, int slot,
            CIOBufferEx lease) {
        boolean resumeRead = false;
        Throwable failure = null;
        _stateLock.lock();
        try {
            --_reservedDirect;
            _reservedWireBytes -= bytes;
            cancelReservedTicketLocked(slot);
            try {
                if (lease != null && lease.reserved()) abortOutboundFrame(lease);
            } catch (Throwable releaseFailure) {
                failure = releaseFailure;
            }
            try { resumeRead = updateSendReadPauseLocked(); }
            catch (Throwable updateFailure) {
                if (failure == null) failure = updateFailure;
                else if (failure != updateFailure) failure.addSuppressed(updateFailure);
            }
        } finally { _stateLock.unlock(); }
        if (slot >= 0) try { drainPublishedSocketCallbacks(); }
        catch (Throwable drainFailure) {
            if (failure == null) failure = drainFailure;
            else if (failure != drainFailure) failure.addSuppressed(drainFailure);
        }
        if (resumeRead) try { kickRead(); }
        catch (Throwable readFailure) {
            if (failure == null) failure = readFailure;
            else if (failure != readFailure) failure.addSuppressed(readFailure);
        }
        try { notifyClosedWhenReleased(); }
        catch (Throwable notifyFailure) {
            if (failure == null) failure = notifyFailure;
            else if (failure != notifyFailure) failure.addSuppressed(notifyFailure);
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }

    public boolean commitDirectFrame(CIOFrame frame) {
        if (frame == null) return false;
        final CIOBufferEx lease = frame.ioLease(this);
        final int reservedBytes = frame.reservedBytes();
        final int slot = frame.reservedTicket();
        final long ticket = frame.reservedTicketId();
        final boolean optional = frame.optional();
        boolean accepted = false;
        boolean packed = false;
        boolean resumeRead = false;
        try {
        _stateLock.lock();
        try {
            --_reservedDirect;
            _reservedWireBytes -= reservedBytes;
            try {
                final int length = lease.writer().position();
                if (length > CIOBufferPool.HEADER_BYTES && length <= reservedBytes) {
                    packed = packAdjacentStagedPacketLocked(lease,
                            ticket, slot, true);
                    accepted = packed || stageOutboundFrameLocked(lease, false, slot, optional);
                    if (accepted) {
                        frame.finishIO();
                        if (packed) {
                            _pool.release(lease);
                        } else {
                            if (lease.reserved()
                                    && lease.buffer().capacity() == CIOBufferPool.SMALL_SEND_BYTES)
                                promoteDirectPackCapacityLocked(lease);
                            _stagedPacketPack = lease;
                            _stagedPacketFirstTicket = ticket;
                            _stagedPacketLastTicket = _stagedPacketFirstTicket;
                            if (_stagedSends >= Math.max(8, _maxQueuedFrames >>> 2)) {
                                compactReadyStagedPacketsLocked();
                                packed = (byte) SOCKET_CALLBACK_SLOT.getAcquire(
                                        _socketCallbacks, slot) == SOCKET_CANCELLED;
                            }
                        }
                    }
                }
            } finally {
                if (!accepted) {
                    ++_reservedDirect;
                    _reservedWireBytes += reservedBytes;
                }
                resumeRead = updateSendReadPauseLocked();
            }
        } finally { _stateLock.unlock(); }
        if (accepted) {
            if (packed) drainPublishedSocketCallbacks();
            else finishStagedSend(lease, false);
        }
        if (resumeRead && _closed == 0) kickRead();
        if (!accepted && !optional) {
            close();
        }
        return accepted;
        } catch (Throwable failure) {
            if (!accepted) throw failure;
            try {
                LOG.log(Level.SEVERE,
                        "[CIO SEND] failure after direct frame admission remote=" + _remoteAddress,
                        failure);
            } catch (Throwable ignored) {
            }
            try { close(); }
            catch (Throwable closing) {
                try { LOG.log(Level.SEVERE,
                        "[CIO SEND] close after admitted frame failed remote=" + _remoteAddress,
                        closing); }
                catch (Throwable ignored) { }
            }
            return true;
        }
    }

    public void abortDirectFrame(CIOFrame frame) {
        if (frame == null) return;
        final CIOBufferEx lease = frame.ioLease(this);
        final int bytes = frame.reservedBytes();
        final int slot = frame.reservedTicket();
        final boolean optional = frame.optional();
        frame.finishIO();
        Throwable failure = null;
        try { rollbackDirectBegin(bytes, slot, lease); }
        catch (Throwable cleanup) { failure = cleanup; }
        if (_closed == 0 && (!optional || failure != null)) {
            try { close(); }
            catch (Throwable closing) {
                if (failure == null) failure = closing;
                else if (failure != closing) failure.addSuppressed(closing);
            }
        }
        if (failure != null) {
            try { LOG.log(Level.WARNING,
                    "[CIO SEND] aborted frame cleanup failed remote=" + _remoteAddress,
                    failure); }
            catch (Throwable ignored) { }
        }
    }

    private boolean packAdjacentStagedPacketLocked(CIOBufferEx packet,
            long ticket, int slot) {
        return packAdjacentStagedPacketLocked(packet, ticket, slot, false);
    }

    private boolean packAdjacentStagedPacketLocked(CIOBufferEx packet,
            long ticket, int slot, boolean directFrame) {
        final CIOBufferEx earlier = _stagedPacketPack;
        if (earlier == null || ticket != _stagedPacketLastTicket + 1L
                || _socketHead > _stagedPacketFirstTicket || _closed != 0
                || !earlier.reserved() || earlier._writePrepared || earlier._ioPending
                || earlier.buffer().capacity() != CIOBufferPool.SMALL_SEND_BYTES)
            return false;
        final int length = packet.writer().position();
        final int prior = earlier.writer().position();
        if (length <= CIOBufferPool.HEADER_BYTES
                || length > packet._reservedWireBytes
                || length > PACK_MAX_FRAME_BYTES || !canAdmitBytes(length)
                || prior > CIOBufferPool.SMALL_SEND_BYTES - length
                || prior > earlier._reservedWireBytes - length)
            return false;
        if (_socketHead > _stagedPacketFirstTicket) return false;
        final boolean firstMerge = !earlier._packedFrames;
        if (firstMerge)
            earlier.writer().writeShort(0, (short) prior);
        packet.writer().writeShort(0, (short) length);
        final ByteBuffer dest = earlier.buffer();
        dest.limit(dest.capacity());
        dest.put(prior, packet.buffer(), 0, length);
        earlier.writer().position(prior + length);
        earlier._packedFrames = true;
        earlier._frameCount = firstMerge ? 2 : earlier._frameCount + 1;
        earlier._actionOnly = false;
        bytesAdmitted(length);
        _stagedPacketLastTicket = ticket;
        if (!directFrame) _pool.release(packet);
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_CANCELLED);
        return true;
    }

    private void promoteDirectPackCapacityLocked(CIOBufferEx lease) {
        if (lease._reservedWireBytes < CIOBufferPool.SMALL_SEND_BYTES) {
            lease.writer().expandExternalForPacking(CIOBufferPool.SMALL_SEND_BYTES);
            lease._reservedWireBytes = CIOBufferPool.SMALL_SEND_BYTES;
        }
    }

    private void compactReadyStagedPacketsLocked() {
        if (_stagedSends < 2 || _tailEncoding != null) return;
        final long end = (long) SOCKET_TICKET.getVolatile(this);
        final long start = Math.max(_socketHead, end - SOCKET_SLOTS);
        CIOBufferEx first = null;
        long firstTicket = -1L;
        for (long ticket = start; ticket < end; ++ticket) {
            if (ticket < _socketHead) { first = null; continue; }
            final int slot = (int) ticket & SOCKET_MASK;
            final long kind = (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, slot);
            if (kind == SOCKET_CANCELLED) continue;
            if (kind != SOCKET_SEND_ENQUEUE) { first = null; continue; }
            final CIOBufferEx next = _socketSendArguments[slot];
            if (next == null || !next.reserved() || next._writePrepared
                    || next._ioPending || next.buffer().capacity() != CIOBufferPool.SMALL_SEND_BYTES) {
                first = null;
                continue;
            }
            if (first != null && first != next && firstTicket >= _socketHead
                    && first.reserved() && !first._writePrepared && !first._ioPending) {
                final int before = first.writer().position();
                final int length = next.writer().position();
                if (before > CIOBufferPool.HEADER_BYTES
                        && length > CIOBufferPool.HEADER_BYTES
                        && length <= PACK_MAX_FRAME_BYTES
                        && before <= CIOBufferPool.SMALL_SEND_BYTES - length
                        && before <= first._reservedWireBytes - length) {
                    if (!first._packedFrames)
                        first.writer().writeShort(0, (short) before);
                    if (!next._packedFrames)
                        next.writer().writeShort(0, (short) length);
                    final ByteBuffer dst = first.buffer();
                    dst.limit(dst.capacity());
                    dst.put(before, next.buffer(), 0, length);
                    first.writer().position(before + length);
                    final int priorFrames = first._packedFrames ? first._frameCount : 1;
                    final int mergedFrames = next._packedFrames ? next._frameCount : 1;
                    first._frameCount = priorFrames + mergedFrames;
                    first._packedFrames = true;
                    first._actionOnly = false;
                    --_stagedSends;
                    if (_stagedPacketPack == next || _stagedPacketPack == first)
                        _stagedPacketPack = null;
                    _socketSendArguments[slot] = null;
                    SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
                    SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_CANCELLED);
                    _pool.release(next);
                    continue;
                }
            }
            first = next;
            firstTicket = ticket;
        }
    }

    public boolean commitOutboundFrame(CIOBufferEx lease) {
        final boolean admitted;
        final boolean direct = false;
        _stateLock.lock(); try {
            admitted = stageOutboundFrameLocked(lease, direct);
        } finally { _stateLock.unlock(); }
        if (admitted) finishStagedSend(lease, direct);
        return admitted;
    }

    private boolean stageOutboundFrameLocked(CIOBufferEx lease, boolean direct) {
        return stageOutboundFrameLocked(lease, direct, -1);
    }

    private boolean stageOutboundFrameLocked(CIOBufferEx lease, boolean direct,
            int reservedTicketSlot) {
        return stageOutboundFrameLocked(lease, direct, reservedTicketSlot, false);
    }

    private boolean stageOutboundFrameLocked(CIOBufferEx lease, boolean direct,
            int reservedTicketSlot, boolean optional) {
        if (!_pool.ownsSend(lease) || !lease.reserved()) return false;
        final int length = lease.writer().position();
        if (length <= CIOBufferPool.HEADER_BYTES
                || length > lease._reservedWireBytes
                || length > CIOBufferPool.MAX_WIRE_BYTES
                || _closed != 0) return false;
        if (!canAdmitBytes(length)) return rejectDirectSend(optional, REJECT_WIRE_BYTES);
        if (physicalSendFullLocked()) {
            compactReadyStagedPacketsLocked();
            if (physicalSendFullLocked())
                return rejectDirectSend(optional, REJECT_LOCAL_FRAMES);
        }

        final int frames = lease._packedFrames ? lease._frameCount : 1;
        if (frames < 1) return rejectDirectSend(optional, REJECT_LOCAL_FRAMES);

        int slot = reservedTicketSlot;
        if (!direct) {
            if (slot < 0) {
                final int pending = (int) SOCKET_PENDING.getAndAdd(this, 1);
                if (pending >= SOCKET_REJECT_AT) {
                    SOCKET_PENDING.getAndAdd(this, -1);
                    return rejectDirectSend(optional, REJECT_SERIALIZER);
                }
                slot = (int) (long) SOCKET_TICKET.getAndAdd(this, 1L) & SOCKET_MASK;
                if (_producerLease != null) {
                    ++_payloadOrderEpoch;
                    publishProducerLeaseLocked();
                }
            }
            _socketSendArguments[slot] = lease;
            SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
        }
        ++_stagedSends;
        bytesAdmittedBatch(length, frames);
        final SendBurst burst = SEND_BURST.get();
        if (_burstOwner == null && burst != null && burst.depth != 0
                && _writing == null && _queued == 0) {
            final int startBytes = burst.readPassDepth != 0
                    ? READ_PASS_WRITE_START_BYTES : BURST_MAX_BYTES;
            if (_outstandingWireBytes <= startBytes && burst.attach(this))
                _burstWriteStartBytes = startBytes;
        }
        if (!direct) {

            SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_SEND_ENQUEUE);
        }
        return true;
    }

    private boolean canInlineActionLocked() {
        if (!isSocketSerializerOwner() || _reservedDirect != 0 || _stagedSends != 0
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead) return false;
        final int pending = (int) SOCKET_PENDING.getVolatile(this);
        return _readSocketOwnerActive ? pending == 0 : pending == 1;
    }

    private boolean canDeferOwnedBurstDrainLocked() {
        if (!DEFER_OWNED_BURST_DRAIN || !COALESCE_SEND_START
                || _closed != 0 || _closing != 0
                || _sendReadPaused || _writing != null || _queued != 0
                || _stagedSends != 1 || _reservedDirect != 0
                || _producerLease != null
                || (int) SOCKET_START_PENDING.getVolatile(this) != 0
                || (int) SOCKET_DRAINING.getVolatile(this) != 0
                || (int) SOCKET_PENDING.getVolatile(this) != 1)
            return false;
        final SendBurst burst = _burstOwner;
        return burst != null && burst.thread == Thread.currentThread()
                && burst.depth != 0 && !burst.flushing;
    }

    private void finishStagedSend(CIOBufferEx lease, boolean direct,
            boolean deferDrain) {
        if (deferDrain) return;
        finishStagedSend(lease, direct);
    }

    private void finishStagedSend(CIOBufferEx lease, boolean direct) {
        if (!direct) {
            drainPublishedSocketCallbacks();
            return;
        }
        try {
            acceptStagedSend(lease);
        } catch (Throwable failure) {
            close();
        }
    }

    @Override final void acceptStagedSend(CIOBufferEx lease) {
        boolean start = false;
        boolean resumeRead = false;
        boolean success = false;
        CIOBufferEx selectedWrite = null;
        _stateLock.lock(); try {
            if (_stagedPacketPack == lease) _stagedPacketPack = null;
            if (_stagedBurstAction == lease) _stagedBurstAction = null;
            --_stagedSends;
            final int length = lease.writer().position();
            if (_closed == 0) {
                success = commitStagedOutboundFrameLocked(lease);
                if (success && _writing != null && !_writing._ioPending) {
                    start = _burstOwner == null
                            || _outstandingWireBytes >= _burstWriteStartBytes;
                    if (start && FUSE_STAGED_WRITE_SELECTION

                            && isSocketSerializerOwner()
                            && _queued == 0 && _gatherCount == 0
                            && _stagedSends == 0 && _reservedDirect == 0
                            && _producerLease == null
                            && (((int) SOCKET_PENDING.getVolatile(this)
                                    == (_readSocketOwnerActive ? 0 : 1))
                                || ((int) SOCKET_PENDING.getVolatile(this) == 0
                                    && (long) SOCKET_TICKET.getVolatile(this)
                                        == _socketHead))) {
                        final int startPending = COALESCE_SEND_START
                                ? (int) SOCKET_START_PENDING.getAcquire(this) : 0;
                        if (startPending == 0 || DEFER_OWNED_BURST_DRAIN) {
                            if (startPending != 0)
                                SOCKET_START_PENDING.getAndSet(this, 0);
                            selectedWrite = _writing;
                            selectedWrite._ioPending = true;
                            start = false;
                        }
                    }
                }
            }
            if (!success) {
                resumeRead = bytesReleased(length,
                        lease._packedFrames ? lease._frameCount : 1);
                _pool.release(lease);
            }
        } finally { _stateLock.unlock(); }
        if (!success && _closed == 0) close();
        if (selectedWrite != null) postWrite(selectedWrite);
        if (start && _closed == 0
                && !(DEFER_OWNED_BURST_DRAIN && COALESCE_SEND_START
                     && isSocketSerializerOwner()
                     && (int) SOCKET_START_PENDING.getAcquire(this) != 0))
            kickWrite();
        if (resumeRead && _closed == 0) kickRead();
        notifyClosedWhenReleased();
    }

    private boolean claimSingleFlushOwnerLocked() {
        if (!FUSE_STAGED_WRITE_SELECTION || !DEFER_OWNED_BURST_DRAIN
                || !COALESCE_SEND_START
                || _closed != 0 || _closing != 0
                || _socketPosting || _sendReadPaused || _writing != null
                || _queued != 0 || _gatherCount != 0 || _stagedSends != 1
                || _reservedDirect != 0 || _producerLease != null
                || (int) SOCKET_START_PENDING.getAcquire(this) != 0
                || (long) WRITE_EVENT.getVolatile(this) != 0L
                || (int) SOCKET_PENDING.getVolatile(this) != 1
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead + 1L)
            return false;
        final int slot = (int) _socketHead & SOCKET_MASK;
        final CIOBufferEx lease = _socketSendArguments[slot];
        if (lease == null || lease != _stagedBurstAction
                || !lease.reserved() || !lease._actionOnly
                || lease._packedFrames || lease._frameCount != 1
                || lease.writer().position() != 8
                || (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, slot)
                        != SOCKET_SEND_ENQUEUE)
            return false;
        if (!SOCKET_DRAINING.compareAndSet(this, 0, 1)) return false;
        _socketOwner = Thread.currentThread();
        return true;
    }

    private CIOBufferEx commitSingleFlushSendLocked() {
        if (_closed != 0 || _closing != 0
                || (int) SOCKET_START_PENDING.getAcquire(this) != 0
                || (int) SOCKET_PENDING.getVolatile(this) != 1
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead + 1L)
            return null;
        final int slot = (int) _socketHead & SOCKET_MASK;
        final CIOBufferEx lease = _socketSendArguments[slot];
        if (lease == null || lease != _stagedBurstAction
                || (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, slot)
                        != SOCKET_SEND_ENQUEUE)
            return null;
        --_stagedSends;
        if (!commitStagedOutboundFrameLocked(lease)) {
            ++_stagedSends;
            return null;
        }
        _stagedBurstAction = null;
        _socketSendArguments[slot] = null;
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, (byte) 0);
        ++_socketHead;
        lease._ioPending = true;
        return lease;
    }

    private boolean commitStagedOutboundFrameLocked(CIOBufferEx lease) {
        if (lease == null) return false;
        if (!_pool.ownsSend(lease)) throw new IllegalArgumentException("foreign SEND lease");
        final Assemble writer = lease.writer();
        final int length = writer.position();
        if (length <= CIOBufferPool.HEADER_BYTES
                || length > lease._reservedWireBytes
                || length > CIOBufferPool.MAX_WIRE_BYTES) return false;
        final int frameCount = lease._packedFrames ? lease._frameCount : 1;
        if (lease._packedFrames) {
            if (lease._actionOnly) {
                if (length != frameCount * 8) return false;
            } else {
                int pos = 0;
                final ByteBuffer packed = lease.buffer();
                for (int i = 0; i < frameCount; ++i) {
                    if (length - pos < CIOBufferPool.HEADER_BYTES) return false;
                    final int wireSize = Short.toUnsignedInt(packed.getShort(pos));
                    if (wireSize <= CIOBufferPool.HEADER_BYTES || wireSize > length - pos)
                        return false;
                    pos += wireSize;
                }
                if (pos != length) return false;
            }
        } else if (writer != null) {
            writer.writeShort(0, (short) length);
        }
        if (writer != null) writer.sealToPosition();
        lease._wireLength = length;
        lease._frameCount = frameCount;
        lease.publish();

        if (_closed != 0) {
            lease.unpublish();
            return false;
        }
        if (_writing != null && length <= PACK_MAX_FRAME_BYTES) {
            final CIOBufferEx tail = _queued != 0
                    ? _pending[_tail == 0 ? _pending.length - 1 : _tail - 1]
                    : (_burstOwner != null ? _writing : null);
            if (tail != null && !tail._ioPending && !tail._writePrepared
                    && tail.buffer().capacity() == CIOBufferPool.SMALL_SEND_BYTES
                    && tail._wireLength + length <= CIOBufferPool.SMALL_SEND_BYTES) {
                final ByteBuffer src = lease.buffer();
                final ByteBuffer dst = tail.buffer();
                final int offset = tail._wireLength;
                dst.limit(dst.capacity());
                dst.put(offset, src, 0, length);
                tail._wireLength += length;
                tail._frameCount += frameCount;
                tail._packedFrames = true;
                tail._actionOnly &= lease._actionOnly;
                _pool.release(lease);
                return true;
            }
        }
        if (physicalSendFullLocked()) {
            lease.unpublish();
            return false;
        }
        if (_writing == null) {
            _writing = lease;
            _zeroWriteCompletions = 0;

        } else {
            if (!ensurePendingSlot()) {
                lease.unpublish();
                return false;
            }
            _pending[_tail] = lease;
            if (++_tail == _pending.length) _tail = 0;
            ++_queued;

        }
        return true;
    }

    public boolean tryWritePacket(CUserSocket client, IPacketWriter<CUserSocket> packet) {
        return tryWritePacketInternal(client, packet, false);
    }

    private CIOBufferEx _tailEncoding;
    private Assemble _tailWriter;

    private CIOBufferEx reservePacketTailLocked(long ticket, int maxWireBytes) {
        final CIOBufferEx tail = _stagedPacketPack;
        if (maxWireBytes < 3 || maxWireBytes > PACK_MAX_FRAME_BYTES || tail == null
                || _tailEncoding != null || !tail.reserved() || tail._writePrepared || tail._ioPending
                || _stagedPacketLastTicket + 1 != ticket || _socketHead > _stagedPacketFirstTicket
                || tail.buffer().capacity() != CIOBufferPool.SMALL_SEND_BYTES || !canAdmitBytes(maxWireBytes)
                || tail.writer().position() > tail._reservedWireBytes - maxWireBytes)
            return null;
        if (!SOCKET_DRAINING.compareAndSet(this, 0, 1)) return null;
        _socketOwner = Thread.currentThread();
        _socketExecutingTicket = true;
        _tailEncoding = tail;
        _reservedWireBytes += maxWireBytes;
        updateSendReadPauseLocked();
        return tail;
    }

    private boolean encodePacketTail(CUserSocket client, IPacketWriter<CUserSocket> packet,
            CIOBufferEx tail, int slot, long ticket, int maxWireBytes) {
        final ByteBuffer bytes = tail.buffer();
        final int start = tail.writer().position();
        final int oldPosition = bytes.position();
        final int oldLimit = bytes.limit();
        boolean admitted = false;
        boolean encodeFailed = false;
        boolean resumeRead = false;
        int length = 0;
        try {
            try {
                if (_tailWriter == null) _tailWriter = new Assemble();
                _tailWriter.armExternal(bytes, start, maxWireBytes);
                _tailWriter.preparePacket(packet.getClass());
                packet.writeData(client, _tailWriter);
                length = _tailWriter.position();
                if (length < 3 || length > maxWireBytes || !_tailWriter.isExternalBacking(bytes)
                        || _tailWriter.baseOffset() != start)
                    throw new IllegalStateException("Invalid bounded tail encoder result");
                _tailWriter.notePacketSize();
            } catch (Throwable failure) {
                encodeFailed = true;
            } finally {
                if (_tailWriter != null) _tailWriter.releaseResources();
                bytes.clear().limit(oldLimit).position(oldPosition);
            }

            _stateLock.lock();
            final boolean pausedBeforeCommit = _sendReadPaused;
            try {
                --_reservedDirect;
                _reservedWireBytes -= maxWireBytes;
                if (!encodeFailed && _closed == 0) {
                    final boolean packed = tail._packedFrames;
                    if (!packed) tail.writer().writeShort(0, (short) start);
                    tail.writer().writeShort(start, (short) length);
                    tail.writer().position(start + length);
                    tail._packedFrames = true;
                    tail._frameCount = packed ? tail._frameCount + 1 : 2;
                    tail._actionOnly = false;
                    if (_stagedPacketPack == tail) _stagedPacketLastTicket = ticket;
                    bytesAdmitted(length);
                    admitted = true;
                }
            } catch (Throwable failure) {
                encodeFailed = true;
            } finally {
                _tailEncoding = null;
                SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
                SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_CANCELLED);
                try {
                    updateSendReadPauseLocked();
                    resumeRead = pausedBeforeCommit && !_sendReadPaused;
                }
                finally { _stateLock.unlock(); }
            }
            if (encodeFailed) {
                rejectSend(REJECT_ENCODING);
                close();
            }
        } finally {
            _socketExecutingTicket = false;
            drainSocketCallbacksAcquired();
        }
        if (resumeRead && _closed == 0) kickRead();
        return admitted;
    }

    private boolean tryWritePacketInternal(CUserSocket client,
            IPacketWriter<CUserSocket> packet, boolean finalPacket) {
        if (client == null || packet == null || !isOpen()
                || (!finalPacket && _closing != 0)) return false;
        if ((int) SOCKET_PENDING.getAcquire(this) >= SOCKET_REJECT_AT - 32)
            drainPublishedSocketCallbacks();
        final int learned = Assemble.learnedPacketSize(packet.getClass());
        final int maxTailWireBytes = packet instanceof IPacketWriter.DirectTail bounded
                && peer.isOwnerThread() ? bounded.maximumWireBytes() : 0;
        final boolean direct;
        final int slot;
        final long ticket;
        boolean publishProducer = false;
        CIOBufferEx packetTail = null;
        _stateLock.lock();
        try {
            if (_closed != 0 || (!finalPacket && _closing != 0)) return false;
            if (!canAdmitBytes(Math.max(3, learned))) return rejectSend(REJECT_WIRE_BYTES);
            if (physicalSendFullLocked()) {
                compactReadyStagedPacketsLocked();
                if (physicalSendFullLocked() && (_stagedPacketPack == null
                        || _socketHead > _stagedPacketFirstTicket
                        || (long) SOCKET_TICKET.getVolatile(this)
                                != _stagedPacketLastTicket + 1L))
                    return rejectSend(REJECT_LOCAL_FRAMES);
            }
            direct = false;
            for (;;) {
                final int pending = (int) SOCKET_PENDING.getVolatile(this);
                if (pending >= SOCKET_REJECT_AT) return rejectSend(REJECT_SERIALIZER);
                if (SOCKET_PENDING.compareAndSet(this, pending, pending + 1)) break;
            }
            ticket = (long) SOCKET_TICKET.getAndAdd(this, 1L);
            slot = (int) ticket & SOCKET_MASK;
            if (_producerLease != null) {
                ++_payloadOrderEpoch;
                publishProducer = publishProducerLeaseLocked();
            }
            ++_reservedDirect;
            if (maxTailWireBytes > 0 && !publishProducer)
                packetTail = reservePacketTailLocked(ticket, maxTailWireBytes);
        } finally {
            _stateLock.unlock();
        }
        if (publishProducer) drainSocketCallbacks();
        if (packetTail != null) return encodePacketTail(client, packet, packetTail, slot, ticket, maxTailWireBytes);

        CIOBufferEx encoded = null;
        boolean encodeFailed = false;
        int capacity = learned > CIOBufferPool.SMALL_SEND_BYTES
                ? CIOBufferPool.MAX_WIRE_BYTES : CIOBufferPool.SMALL_SEND_BYTES;
        for (int attempt = 0; attempt < 2; attempt++) {
            CIOBufferEx lease = null;
            boolean retryLarge = false;
            try {
                lease = beginOutboundFrame(capacity);
                if (lease == null) {
                    rejectSend(REJECT_POOL);
                    break;
                }
                final Assemble writer = lease.beginPacket(packet.getClass());
                packet.writeData(client, writer);
                writer.notePacketSize();
                encoded = lease;
            } catch (Assemble.RegisteredCapacityExceededException oversized) {
                retryLarge = capacity < CIOBufferPool.MAX_WIRE_BYTES;
                if (!retryLarge) encodeFailed = true;
            } catch (Throwable failure) {
                encodeFailed = true;
            } finally {
                if (lease != null && lease != encoded && lease.reserved())
                    abortOutboundFrame(lease);
            }
            if (encoded != null || !retryLarge) break;
            capacity = CIOBufferPool.MAX_WIRE_BYTES;
        }

        boolean accepted = false;
        boolean packed = false;
        _stateLock.lock();
        try {
            --_reservedDirect;
            try {
                if (encoded != null) {
                    packed = packAdjacentStagedPacketLocked(encoded, ticket, slot);
                    accepted = packed || stageOutboundFrameLocked(encoded, direct, slot);
                    if (accepted && !packed) {
                        _stagedPacketPack = encoded;
                        _stagedPacketFirstTicket = ticket;
                        _stagedPacketLastTicket = ticket;
                        if (_stagedSends >= Math.max(8, _maxQueuedFrames >>> 2)) {
                            compactReadyStagedPacketsLocked();
                            packed = (byte) SOCKET_CALLBACK_SLOT.getAcquire(
                                    _socketCallbacks, slot) == SOCKET_CANCELLED;
                        }
                    }
                }
            } catch (Throwable failure) {
                encodeFailed = true;
            } finally {
                if (!accepted) {
                    try {
                        if (encoded != null && encoded.reserved())
                            abortOutboundFrame(encoded);
                    } catch (Throwable failure) {
                        encodeFailed = true;
                    } finally {
                        if (slot >= 0) {
                            SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
                            SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_CANCELLED);
                        }
                    }
                }
            }
        } finally {
            _stateLock.unlock();
        }
        if (accepted) {
            if (packed) drainPublishedSocketCallbacks();
            else finishStagedSend(encoded, direct);
        } else {
            if (encodeFailed) rejectSend(REJECT_ENCODING);
            if (slot >= 0) drainSocketCallbacks();
            if (encodeFailed || encoded != null) close();
            if (_closed != 0) kickWrite();
            notifyClosedWhenReleased();
        }
        return accepted;
    }

    private boolean publishProducerLeaseLocked() {
        final CIOBufferEx lease = _producerLease;
        if (lease == null) return false;
        final int slot = (int) _producerTicket & SOCKET_MASK;
        _producerLease = null;
        _socketSendArguments[slot] = lease;
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot,
                0L);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_SEND_ENQUEUE);
        return true;
    }

    private boolean deferForeignActionLocked(int objectId, int actionId) {
        if (_reservedDirect == 0 && _producerLease == null
                && (int) SOCKET_PENDING.getVolatile(this) == 0
                && physicalSendLeasesLocked() < (_maxQueuedFrames >>> 2))
            return false;
        final int pending = (int) SOCKET_PENDING.getAndAdd(this, 1);
        if (pending >= SOCKET_REJECT_AT) {
            SOCKET_PENDING.getAndAdd(this, -1);
            return false;
        }
        final int slot = (int) (long) SOCKET_TICKET.getAndAdd(this, 1L) & SOCKET_MASK;
        if (_producerLease != null) {
            ++_payloadOrderEpoch;
            publishProducerLeaseLocked();
        }
        bytesAdmitted(8);
        final long packed = ((long) objectId << 32) | (actionId & 0xffffffffL);
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, packed);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, SOCKET_PACKED_ACTION);
        return true;
    }

    @Override final void acceptPackedAction(long packed) {
        boolean valid = true;
        boolean resume = false;
        _stateLock.lock();
        try {
            if (_closed != 0) {
                resume = bytesReleased(8, 1);
            } else {
                final int objectId = (int) (packed >>> 32);
                final int actionId = (int) packed;
                CIOBufferEx tail = null;
                if (_queued > 0) {
                    tail = _pending[_tail == 0 ? _pending.length - 1 : _tail - 1];
                } else if (_writing != null) {
                    tail = _writing;
                }
                if (tail != null && !tail._ioPending && !tail._writePrepared
                        && tail.buffer().capacity() == CIOBufferPool.SMALL_SEND_BYTES
                        && tail._wireLength <= CIOBufferPool.SMALL_SEND_BYTES - 8) {
                    final ByteBuffer dest = tail.buffer();
                    dest.limit(dest.capacity());
                    putAction(dest, tail._wireLength, objectId, actionId);
                    tail._wireLength += 8;
                    ++tail._frameCount;
                    tail._packedFrames = true;
                } else {
                    final CIOBufferEx lease = _pool.acquireSend(CIOBufferPool.SMALL_SEND_BYTES);
                    if (lease == null) valid = false;
                    else {
                        putAction(lease.buffer(), 0, objectId, actionId);
                        lease.writer().position(8);
                        lease._frameCount = 1;
                        lease._actionOnly = true;
                        if (!commitStagedOutboundFrameLocked(lease)) {
                            if (lease.reserved()) _pool.release(lease);
                            valid = false;
                        }
                    }
                }
            }
        } finally { _stateLock.unlock(); }
        if (resume && _closed == 0) kickRead();
        if (!valid) { close(); return; }
        if (_closed == 0) kickWrite();
    }

    public boolean tryWriteAction(int objectId, int actionId) {
        if (_closing != 0) return false;
        boolean retriedDeferredSend = false;
        for (;;) {
            boolean drainDeferredSend = false;
            boolean deferredAction = false;
            boolean accepted = false;
            boolean direct = false;
            boolean deferDrain = false;
            boolean idleOwnerClaimed = false;
            boolean idleOwnerFinishDeferred = false;
            CIOBufferEx stagedLease = null;
            _stateLock.lock();
            try {
                if (_closed != 0 || _closing != 0) return false;
                if (!canAdmitBytes(8)) return rejectSend(REJECT_WIRE_BYTES);
                if (appendStagedBurstActionLocked(objectId, actionId)) return true;
                if (appendBurstActionLocked(objectId, actionId)) return true;
                if (deferForeignActionLocked(objectId, actionId)) {
                    deferredAction = true;
                    accepted = true;
                }
                if (!deferredAction && !retriedDeferredSend && DEFER_OWNED_BURST_DRAIN
                        && _writing == null && _queued == 0
                        && _stagedSends == 1 && _reservedDirect == 0
                        && _producerLease == null
                        && (int) SOCKET_PENDING.getVolatile(this) == 1
                        && (int) SOCKET_DRAINING.getVolatile(this) == 0) {
                    final SendBurst burst = _burstOwner;
                    drainDeferredSend = burst != null
                            && burst.thread == Thread.currentThread()
                            && burst.depth != 0 && !burst.flushing;
                }
                if (!deferredAction && !drainDeferredSend) {

                    if (physicalSendFullLocked()) {
                        rejectSend(REJECT_LOCAL_FRAMES);
                    } else {
                        final CIOBufferEx lease = _pool.acquireSend(CIOBufferPool.SMALL_SEND_BYTES);
                        if (lease == null) {
                            rejectSend(REJECT_POOL);
                        } else {
                            try {
                                final Assemble writer = lease.writer();
                                putAction(lease.buffer(), 0, objectId, actionId);
                                writer.position(8);
                                lease._frameCount = 1;
                                lease._actionOnly = true;
                                direct = canInlineActionLocked();
                                final SendBurst currentBurst = SEND_BURST.get();
                                if (!direct && (currentBurst == null
                                        || currentBurst.depth == 0 || currentBurst.flushing)
                                        && _stagedSends == 0
                                        && _reservedDirect == 0 && _producerLease == null
                                        && (int) SOCKET_PENDING.getVolatile(this) == 0
                                        && (long) SOCKET_TICKET.getVolatile(this) == _socketHead
                                        && (int) SOCKET_START_PENDING.getAcquire(this) == 0
                                        && (long) WRITE_EVENT.getVolatile(this) == 0L
                                        && SOCKET_DRAINING.compareAndSet(this, 0, 1)) {
                                    idleOwnerClaimed = true;
                                    _socketOwner = Thread.currentThread();
                                    direct = (int) SOCKET_PENDING.getVolatile(this) == 0
                                            && (long) SOCKET_TICKET.getVolatile(this) == _socketHead
                                            && (int) SOCKET_START_PENDING.getAcquire(this) == 0
                                            && (long) WRITE_EVENT.getVolatile(this) == 0L;
                                }
                                accepted = stageOutboundFrameLocked(lease, direct);
                                idleOwnerFinishDeferred = idleOwnerClaimed;
                                if (accepted) {
                                    stagedLease = lease;
                                    if (!direct) {
                                        deferDrain = canDeferOwnedBurstDrainLocked();
                                        if (deferDrain) _stagedBurstAction = lease;
                                    }
                                }
                            } finally {
                                if (!accepted && lease.reserved()) _pool.release(lease);
                            }
                        }
                    }
                }
            } finally {
                _stateLock.unlock();

                if (idleOwnerClaimed && !idleOwnerFinishDeferred)
                    drainSocketCallbacksAcquired();
            }
            if (deferredAction) {
                drainPublishedSocketCallbacks();
                return true;
            }
            if (drainDeferredSend) {
                drainSocketCallbacks();
                retriedDeferredSend = true;
                continue;
            }
            if (idleOwnerClaimed) {
                try {
                    if (accepted)
                        finishStagedSend(stagedLease, direct, deferDrain);
                } finally {
                    drainSocketCallbacksAcquired();
                }
            } else if (accepted) {
                finishStagedSend(stagedLease, direct, deferDrain);
            }
            return accepted;
        }
    }

    private boolean appendStagedBurstActionLocked(int objectId, int actionId) {
        final CIOBufferEx lease = _stagedBurstAction;
        if (lease == null || !DEFER_OWNED_BURST_DRAIN
                || _stagedSends != 1 || _writing != null || _queued != 0
                || _reservedDirect != 0 || _producerLease != null
                || (int) SOCKET_PENDING.getVolatile(this) != 1)
            return false;
        final SendBurst burst = _burstOwner;
        if (burst == null || burst.thread != Thread.currentThread()
                || burst.depth == 0 || burst.flushing)
            return false;
        final long ticket = (long) SOCKET_TICKET.getVolatile(this);
        final long head = _socketHead;
        if (ticket != head && ticket != head + 1L) return false;
        final int pos = lease.writer().position();
        if (pos > CIOBufferPool.SMALL_SEND_BYTES - 8
                || pos > lease._reservedWireBytes - 8
                || _outstandingWireBytes > BURST_MAX_BYTES - 8
                || !canAdmitBytes(8)) return false;
        putAction(lease.buffer(), pos, objectId, actionId);
        lease.writer().position(pos + 8);
        if (!lease._packedFrames) {
            lease._packedFrames = true;
            lease._frameCount = 2;
        } else {
            ++lease._frameCount;
        }
        bytesAdmitted(8);
        return true;
    }

    private CIOBufferEx writableBurstTailLocked() {
        final SendBurst burst = _burstOwner;
        if (burst == null || burst.thread != Thread.currentThread()
                || burst.depth == 0
                || _queued != 0 || _stagedSends != 0 || _reservedDirect != 0)
            return null;
        if ((int) SOCKET_PENDING.getVolatile(this) != 0
                && !canInlineActionLocked()) return null;
        final CIOBufferEx tail = _writing;
        if (tail == null || tail._ioPending || tail._writePrepared
                || tail.buffer().capacity() != CIOBufferPool.SMALL_SEND_BYTES)
            return null;
        return tail;
    }

    private CIOBufferEx writableQueuedActionTailLocked() {
        if (_queued == 0 || _writing == null || !_writing._ioPending
                || _burstOwner != null || _stagedSends != 0 || _reservedDirect != 0
                || _socketPosting) return null;
        final int pending = (int) SOCKET_PENDING.getVolatile(this);
        if ((pending != 0 && !canInlineActionLocked())
                || (long) SOCKET_TICKET.getVolatile(this) != _socketHead)
            return null;
        final CIOBufferEx tail = _pending[_tail == 0
                ? _pending.length - 1 : _tail - 1];
        return tail != null && !tail._ioPending && !tail._writePrepared
                && tail.buffer().capacity() == CIOBufferPool.SMALL_SEND_BYTES
                ? tail : null;
    }

    private boolean appendBurstActionLocked(int objectId, int actionId) {
        CIOBufferEx tail = writableBurstTailLocked();
        final boolean burstTail = tail != null;
        if (tail == null) tail = writableQueuedActionTailLocked();
        if (tail == null || !canAdmitBytes(8)
                || (burstTail && _outstandingWireBytes > BURST_MAX_BYTES - 8)
                || tail._wireLength > CIOBufferPool.SMALL_SEND_BYTES - 8)
            return false;
        final ByteBuffer bytes = tail.buffer();
        bytes.limit(bytes.capacity());
        putAction(bytes, tail._wireLength, objectId, actionId);
        tail._wireLength += 8;
        ++tail._frameCount;
        tail._packedFrames = true;
        bytesAdmitted(8);
        return true;
    }

    public boolean tryWriteActionBatch(int[] objectIds, int[] actionIds,
            int offset, int count) {
        if (objectIds == null || actionIds == null || offset < 0 || count < 0
                || offset > objectIds.length || count > objectIds.length - offset
                || offset > actionIds.length || count > actionIds.length - offset)
            throw new IllegalArgumentException("invalid action batch range");
        if (_closing != 0) return false;
        int done = 0;
        while (done < count) {
            final int appended = tryWriteActionChunk(objectIds, actionIds,
                    offset + done, count - done);
            if (appended != 0) {
                done += appended;
            } else {
                if (!tryWriteAction(objectIds[offset + done], actionIds[offset + done])) {
                    if (done != 0 && _closed == 0) close();
                    return false;
                }
                ++done;
            }
        }
        return true;
    }

    private int tryWriteActionChunk(int[] objectIds, int[] actionIds,
            int offset, int requested) {
        CIOBufferEx lease = null;
        int frames = 0;
        boolean direct = false;
        boolean accepted = false;
        _stateLock.lock();
        try {
            if (_closed != 0 || _closing != 0) return 0;
            final int appended = appendBurstActionBatchLocked(objectIds, actionIds,
                    offset, requested);
            if (appended != 0) return appended;
            final int wireRoom = Math.min(
                    CIOBufferPool.SMALL_SEND_BYTES,
                    MAX_PENDING_WIRE_BYTES - _outstandingWireBytes - _reservedWireBytes);
            frames = Math.min(requested, wireRoom / 8);
            if (frames <= 0) return 0;
            if (physicalSendFullLocked())
                return 0;
            lease = _pool.acquireSend(CIOBufferPool.SMALL_SEND_BYTES);
            if (lease == null) return 0;
            final ByteBuffer bytes = lease.buffer();
            for (int i = 0, pos = 0; i < frames; ++i, pos += 8)
                putAction(bytes, pos, objectIds[offset + i], actionIds[offset + i]);
            lease.writer().position(frames * 8);
            lease._frameCount = frames;
            lease._packedFrames = frames > 1;
            lease._actionOnly = true;
            direct = canInlineActionLocked();
            accepted = stageOutboundFrameLocked(lease, direct);
        } finally {
            try {
                if (!accepted && lease != null && lease.reserved()) _pool.release(lease);
            } finally {
                _stateLock.unlock();
            }
        }
        if (accepted) finishStagedSend(lease, direct);
        return accepted ? frames : 0;
    }

    private int appendBurstActionBatchLocked(int[] objectIds, int[] actionIds,
            int offset, int count) {
        if (_closed != 0) return 0;
        final CIOBufferEx tail = writableBurstTailLocked();
        if (tail == null) return 0;
        final int freeBytes = Math.min(
                Math.min(BURST_MAX_BYTES - _outstandingWireBytes,
                        CIOBufferPool.SMALL_SEND_BYTES - tail._wireLength),
                MAX_PENDING_WIRE_BYTES - _outstandingWireBytes - _reservedWireBytes);
        final int frames = Math.min(count, freeBytes / 8);
        if (frames <= 0 || !canAdmitBytes(frames * 8)) return 0;

        final ByteBuffer bytes = tail.buffer();
        bytes.limit(bytes.capacity());
        int position = tail._wireLength;
        for (int i = 0; i < frames; ++i) {
            putAction(bytes, position, objectIds[offset + i], actionIds[offset + i]);
            position += 8;
        }
        tail._wireLength = position;
        tail._frameCount += frames;
        tail._packedFrames = true;
        bytesAdmittedBatch(frames * 8, frames);
        return frames;
    }

    private static void putAction(ByteBuffer out, int position, int objectId, int actionId) {
        out.putLong(position,
                8L | ((Opcodes.S_ACTION & 0xffL) << 16)
                        | ((objectId & 0xffff_ffffL) << 24)
                        | ((actionId & 0xffL) << 56));
    }

    @Override final boolean dispatchPlaintext(Disassemble decoded) {
        final int opcode = decoded.readUnsignedByte();
        final long stamp = CProfile.Begin(CProfile.RECEIVE);
        if (stamp == 0L) return DispatchPacket(opcode, decoded);
        final int bytes = decoded.limit() + Integer.BYTES + CIOBufferPool.HEADER_BYTES;
        try {
            return DispatchPacket(opcode, decoded);
        } finally {
            CProfile.End(CProfile.RECEIVE, opcode, stamp, bytes);
        }
    }

    private boolean DispatchPacket(int opcode, Disassemble decoded) {
        if (this.checkPacketRateLimit(System.currentTimeMillis())) return false;
        if (!allowed(opcode, this.getConnectionState(), this.getAccount() != null,
                this.getActiveChar() != null, this.isGameSessionReady())) return inboundHandlerConnected();
        final UserPacketCallbackMap.PacketFunc callback = UserPacketCallbackMap.gPacketTableFromClient[opcode];
        if (callback == UserPacketCallbackMap.DummyUserPacket) {
            CPacketFilter.isFilter(this, opcode);
        } else if (CPacketFilter.isFilter(this, opcode) != CPacketFilter.RESULT_FILTER) {
            if (UserPacketCallbackMap.isDirectOpcode(opcode) || (this.isGameSessionReady() && !isSessionOpcode(opcode))) {
                dispatchDecodedFrame(callback, decoded);
            } else {
                synchronized (this) {
                    if (this.isConnected()) dispatchDecodedFrame(callback, decoded);
                }
            }
        }
        return inboundHandlerConnected();
    }

    private boolean inboundHandlerConnected() {
        return _closed == 0 && _disconnecting == 0
                && (_closing != 0 || this.isConnected());
    }

    private void dispatchDecodedFrame(UserPacketCallbackMap.PacketFunc callback, Disassemble decoded) {
        releaseFusedReadSendOwner();
        if (_readPassBurstActive) {
            callback.execute(decoded, this);
            if (_sendReadPaused) flushSendBurst();
            return;
        }
        SendBurst burst = SEND_BURST.get();
        if (burst == null) {
            burst = new SendBurst();
            SEND_BURST.set(burst);
        }
        ++burst.depth;
        try {
            callback.execute(decoded, this);
            if (burst.depth != 1) burst.flush();
        } finally {
            if (--burst.depth == 0) burst.flush();
        }
    }

    public boolean isCloseComplete() {
        return (_closeNotified != 0);
    }

    @Override final void notifyClosedWhenReleased() {
        if (_closed == 0 || (socketLifecycle & IO_DRAINED) == 0 || !_readReleased
                || _socketDraining != 0 || _socketPending != 0
                || _writeEvent != 0L) return;
        _stateLock.lock(); try {
            if (_writing != null || _queued != 0 || _reservedDirect != 0 || _stagedSends != 0) return;
        } finally { _stateLock.unlock(); }
        if (!CLOSE_NOTIFIED.compareAndSet(this, 0, 1)) return;
        clearCipher();
        try {
            if (_gameSession) onTransportClosed();
        } finally {
            if (_closedCallback != null) {
                try {
                    _closedCallback.onClosed(this);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void closeGracefully(){close(true);}
    @Override public void close(){_gameSessionReady = false; close(false);}
    private void close(boolean graceful) {
        if (!CLOSED.compareAndSet(this, 0, 1)) return;
        finishClose(graceful);
    }

    public void closeIfCurrentCharacter(User pc, int stamp) {
        synchronized (this) {
            if (pc == null || !pc.isItemTransferSession(this, stamp)
                    || !CLOSED.compareAndSet(this, 0, 1)) return;
            _gameSessionReady = false;
        }
        finishClose(false);
    }

    private void finishClose(boolean graceful) {
        try { onTransportClosing(); }
        catch (Throwable failure) {
            try { LOG.log(Level.WARNING, "[CIO CLOSE] session cleanup failed", failure); }
            catch (Throwable ignored) { }
        }
        deadlinesConfigured = false;
        final int reject = _lastSendReject;
        if (reject != 0) {
            try { reportSendRejection(reject); }
            catch (Throwable ignored) { }
        }
        ON_DRAINED.setVolatile(this, null);
        try {
            peer.requestClose(graceful);
        } catch (Throwable failure) {
            try { LOG.log(Level.WARNING, "[CIO CLOSE] transport close failed remote="
                    + _remoteAddress, failure); }
            catch (Throwable ignored) { }
        }
        boolean drainProducer;
        Throwable releaseFailure = null;
        _stateLock.lock(); try {
            _deferredClosePacket = null;
            _stagedPacketPack = null;
            drainProducer = publishProducerLeaseLocked();
            int releasedBytes = 0;
            int releasedFrames = 0;
            while (_queued != 0) {
                final CIOBufferEx lease = _pending[_head];
                _pending[_head] = null;
                if (++_head == _pending.length) _head = 0;
                --_queued;
                releasedBytes += lease.wireLength();
                releasedFrames += lease._frameCount;
                try { _pool.release(lease); }
                catch (Throwable failed) {
                    if (releaseFailure == null) releaseFailure = failed;
                    else if (releaseFailure != failed) releaseFailure.addSuppressed(failed);
                }
            }
            if (releasedFrames != 0) bytesReleased(releasedBytes, releasedFrames);
        } finally { _stateLock.unlock(); }
        if (releaseFailure != null) try {
            LOG.log(Level.WARNING, "[CIO CLOSE] queued lease release failed remote="
                    + _remoteAddress, releaseFailure);
        } catch (Throwable ignored) { }
        if (drainProducer) drainSocketCallbacks();
        _stateLock.lock(); try {
            if (_readActive == 0) releaseReadWhenIdle();
        } finally { _stateLock.unlock(); }
        finishReadIfClosed();
        if (!_stateLock.isHeldByCurrentThread()) kickWrite();
        notifyClosedWhenReleased();
    }

    private void reportSendRejection(int reject) {
        final int wireBytes, leases, queued, staged, encoders, active, logical;
        _stateLock.lock();
        try {
            wireBytes = _outstandingWireBytes + _reservedWireBytes;
            leases = physicalSendLeasesLocked();
            queued = _queued;
            staged = _stagedSends;
            encoders = _reservedDirect;
            active = _writing == null ? 0 : _gatherCount > 0 ? _gatherCount : 1;
            logical = _outstandingFrames;
        } finally { _stateLock.unlock(); }
        final long head = _socketHead;
        final Thread owner = _socketOwner;
        final long headKind = (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, (int) head & SOCKET_MASK);
        LOG.warning("[CIO SEND] closing socket after rejection reason=" + reject
                + " remote=" + _remoteAddress
                + " pendingWireBytes=" + wireBytes
                + " queuedLeases=" + leases
                + " queued=" + queued + " staged=" + staged
                + " encoders=" + encoders + " writing=" + active
                + " logicalFrames=" + logical
                + " serializerPending=" + (int) SOCKET_PENDING.getVolatile(this)
                + " serializerDraining=" + (int) SOCKET_DRAINING.getVolatile(this)
                + " serializerHeadKind=" + headKind
                + " serializerOwner=" + (owner == null ? "none" : owner.getName())
                + " readOwner=" + _readSocketOwnerActive
                + " poolSmallUsed=" + _pool.usedSmallSendSlots() + "/" + _pool.smallSendSlots()
                + " poolLargeUsed=" + _pool.usedLargeSendSlots() + "/" + _pool.largeSendSlots());
    }

    public boolean sendFrozenWire(ByteBuffer frozenFrame) {
        return sendFrozenWire(frozenFrame, false);
    }

    public boolean sendFrozenWireBestEffort(ByteBuffer frozenFrame) {
        return sendFrozenWire(frozenFrame, true);
    }

    private boolean sendFrozenWire(ByteBuffer frozenFrame, boolean optional) {
        if (frozenFrame == null || !isClientConnected()) return false;
        final int length = frozenFrame.remaining();
        final int begin = frozenFrame.position();
        if (length <= CIOBufferPool.HEADER_BYTES || length > CIOBufferPool.MAX_WIRE_BYTES
                || ((frozenFrame.get(begin) & 255)
                    | ((frozenFrame.get(begin + 1) & 255) << 8)) != length) return false;
        final CIOFrame frame = beginDirectFrame(length, 0, optional);
        if (frame == null) {
            if (optional && isClientConnected()) _pool.recordOptionalBroadcastRefusal();
            return false;
        }
        boolean committed = false;
        try {
            final Assemble writer = frame.buffer();
            final ByteBuffer dest = writer.getBuffer();
            dest.put(writer.baseOffset() + writer.position(), frozenFrame,
                    begin + CIOBufferPool.HEADER_BYTES, length - CIOBufferPool.HEADER_BYTES);
            writer.position(length);
            committed = commitDirectFrame(frame);
            if (!committed && optional && isClientConnected()) _pool.recordOptionalBroadcastRefusal();
            return committed;
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Failed to enqueue frozen broadcast frame", failure);
            return false;
        } finally {
            if (!committed) abortDirectFrame(frame);
        }
    }

    public boolean sendFrozenWire(byte[] frameBytes) {
        if(frameBytes==null || frameBytes.length<=CIOBufferPool.HEADER_BYTES
                || frameBytes.length>CIOBufferPool.MAX_WIRE_BYTES
                || ((frameBytes[0]&0xff)|((frameBytes[1]&0xff)<<8))!=frameBytes.length
                || !isClientConnected()) return false;
        final CIOFrame frame=beginDirectFrame(frameBytes.length);
        if(frame==null)return false;
        boolean committed=false;
        try {
            final Assemble writer=frame.buffer();
            final ByteBuffer memory=writer.getBuffer();
            memory.position(writer.baseOffset()+writer.position());
            memory.put(frameBytes,CIOBufferPool.HEADER_BYTES,
                    frameBytes.length-CIOBufferPool.HEADER_BYTES);
            writer.position(frameBytes.length);
            committed=commitDirectFrame(frame);
            return committed;
        } catch(RuntimeException failure) {
            LOG.log(Level.WARNING, "Failed to enqueue frozen wire frame", failure);
            return false;
        } finally {
            if(!committed)abortDirectFrame(frame);
        }
    }

	private volatile int _packetShard = -1;

	private volatile int _shardLogged;
	private static final VarHandle SHARD_LOGGED;
	static {
		try {
			SHARD_LOGGED = MethodHandles.lookup().findVarHandle(
					CUserSocket.class, "_shardLogged", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private int _emptyPacketCount;

	private volatile Account account;
	private volatile User _activeChar;
    private String loginRegistryKey;
    private volatile boolean _gameSessionReady;
	private int chatCount;

    public boolean isLogoutComplete() { return isClientCleanupComplete(); }

	private int _packetCount = 0;
	private long _lastCheckTime = System.currentTimeMillis();

    public boolean onConnected() {
        try {
            if (!isOpen()) return false;
            SetKey(Opcodes.getSeed());
            if (!tryWritePacket(this, new CBytesPacket(Opcodes.S_KEYBYTES))) {
                clearCipher();
                return false;
            }
            return isOpen();
        } catch (Exception e) {
            clearCipher();
            LOG.log(Level.SEVERE,
                    String.format("[GameClient Handshake Err] 초기 핸드셰이크 키 전송 실패 - IP: %s", getIp()), e);
            return false;
        }
    }

	protected void onDisconnection() {
		close();
	}

	public void kick() {
		try {
            logKick();
            SC_Disconnect.send(this);
        }
		finally { close(); }
	}

    private void logKick() {
        LOG.info(String.format(
                "[GameClient Kick] 강제 강퇴 처리 (DISCONNECT 전송) - IP: %s, Account: %s",
                getIp(), getAccountName()));
    }

    public void kickAndLogout(User pc, int stamp) {
        tryKickAndLogout(pc, stamp);
    }

    public boolean tryKickAndLogout(User pc, int stamp) {
        final boolean startClose;
        synchronized (this) {
            if (_activeChar != pc || pc.getNetConnection() != this || pc.getSessionStamp() != stamp) return false;
            pc.fenceForcedItemTransferRetirement();
            FORCED_LOGOUT.compareAndSet(this, null, new ForcedLogout(pc, stamp));
            markLifecycle(FORCED_CHARACTER_CLOSE);
            startClose = beginClientClose();
            if (startClose) _gameSessionReady = false;
        }
        try {
            if (startClose) {
                try {
                    logKick();
                    finishClientClose(SC_Disconnect.closePacket());
                }
                catch (RuntimeException | Error failure) {
                    close();
                    throw failure;
                }
            }
        }
        finally {
            if (isClientCleanupComplete()) finishForcedLogout();
        }
        return true;
    }

    private void onTransportClosed() {
        if (!isCloseComplete())
            throw new IllegalStateException("logout before transport/packet drain");
        _gameSessionReady = false;
		if (!markLifecycle(LOGOUT_STARTED)) {
			LOG.fine(String.format(
					"[GameClient Close Dup] 이미 close 처리 중인 클라이언트 - IP: %s", getIp()));
			return;
		}

        try { PlaySupport2019.onClientDetached(this); }
        catch (RuntimeException failure) { LOG.log(Level.WARNING, "Session detach failed during close", failure); }
        automationSession = null;
		final User pc = _activeChar;

        if (pc == null) {
            cleanupAfterLogout(null);
            return;
        }
        final CUserSocketReleaseTask task = new CUserSocketReleaseTask(pc);
        terminalRelease = task;
        task.requestRelease();
    }

    private boolean matchesForcedLogout(User pc, int stamp) {
        final ForcedLogout request = forcedLogout;
        return request != null && request.pc() == pc && request.stamp() == stamp;
    }

    private void finishForcedLogout() {
        final ForcedLogout request = FORCED_LOGOUT.getAndSet(this, null);
        if (request == null || request.pc().isLogoutStarted()) return;
        submitTerminalRelease(() -> {
            final User pc = request.pc();
            final CUserSocket current = pc.getNetConnection();
            if (pc.getSessionStamp() == request.stamp() && (current == this || current == null))
                logoutPlayer(pc);
        });
    }

    private static void logoutPlayer(User pc) {
        try { pc.logout(); }
        catch (Throwable failure) {
            LOG.log(Level.SEVERE, "[GameClient Close] deferred player logout failed", failure);
        }
    }

    private void submitTerminalRelease(Runnable task) {
        try {
            CSessionLifecycle.release(task);
        } catch (Exception failure) {
            LOG.log(Level.SEVERE, "[GameClient Close] deferred logout admission failed", failure);
            try { Thread.ofVirtual().name("CIO-logout-recovery").start(task); return; }
            catch (Throwable startFailure) {
                LOG.log(Level.SEVERE, "[GameClient Close] emergency logout thread unavailable", startFailure);
            }
            task.run();
        }
    }

	private void cleanupAfterLogout(User pc) {
        try { registry.releaseCleanupIp(this); }
        catch (RuntimeException failure) { LOG.log(Level.WARNING, "Connection limit release failed", failure); }

		try {
			CAccountContainer.getInstance().logout(this);
		} catch (Throwable e) {
			LOG.log(Level.WARNING, "CAccountContainer logout 예외 발생", e);
		}

		try {
			if (_activeChar == pc) {
                final boolean detachPrivateStore = pc != null && pc.isPrivateShop() && pc.getNetConnection() == this;
                try {
                    setActiveChar(null);
                } finally {
                    if (detachPrivateStore && pc.getNetConnection() == this) pc.setNetConnection(null);
                }
			}
		} catch (Throwable ignored) {
		}

		try {
			SC_CRAFT_LIST_ALL_ACK.onDisconnect(this);
            clearCipher();
			setAccount(null);

			disconnect();

			setConnectionState(CConnectionState.DISCONNECTED);
		} catch (Throwable e) {
			LOG.log(Level.WARNING, "disconnect 처리 중 예외 발생", e);
		} finally {
            onClientCleanupComplete();
            finishForcedLogout();
		}
	}

    private volatile boolean privateStoreRetirementPending;
    private volatile LoginDbLoad loginDbLoad;

    public boolean isPrivateStoreRetirementPending() { return privateStoreRetirementPending; }

    public synchronized boolean tryBeginPrivateStoreRetirement() {
        if (privateStoreRetirementPending || loginDbLoad != null) return false;
        privateStoreRetirementPending = true;
        return true;
    }

    public synchronized void endPrivateStoreRetirement() {
        privateStoreRetirementPending = false;
    }

    public static final class LoginDbLoad {
        private final CConnectionState state;
        private final Account account;

        private LoginDbLoad(CConnectionState state, Account account) {
            this.state = state;
            this.account = account;
        }
    }

    public synchronized boolean logoutAccountForRelogin() {
        if (!isConnected() || _activeChar != null || privateStoreRetirementPending) return false;
        loginDbLoad = null;
        setActiveChar(null);
        setAccount(null);
        CAccountContainer.getInstance().logout(this);
        setConnectionState(CConnectionState.CONNECTED);
        return isConnected();
    }

    public boolean isLoginDbLoadPending() { return loginDbLoad != null; }

    public synchronized LoginDbLoad tryBeginLoginDbLoad(CConnectionState state, Account account) {
        if (loginDbLoad != null || privateStoreRetirementPending || !matchesLoginState(state, account)) return null;
        return loginDbLoad = new LoginDbLoad(state, account);
    }

    public boolean isCurrentLoginDbLoad(LoginDbLoad request) {
        return request != null && loginDbLoad == request && matchesLoginState(request.state, request.account);
    }

    public void closeIfCurrentLogin(LoginDbLoad request) {
        synchronized (this) {
            if (!isCurrentLoginDbLoad(request) || !CLOSED.compareAndSet(this, 0, 1)) return;
            _gameSessionReady = false;
        }
        finishClose(false);
    }

    public synchronized boolean finishLoginDbLoad(LoginDbLoad request) {
        if (request == null || loginDbLoad != request) return false;
        loginDbLoad = null;
        return true;
    }

    private boolean matchesLoginState(CConnectionState state, Account account) {
        return isConnected() && getActiveChar() == null && getConnectionState() == state && getAccount() == account;
    }

    private long bossAlarmWatermark = -1L;

    public long bossAlarmWatermark() { return bossAlarmWatermark; }
    public void setBossAlarmWatermark(long value) { bossAlarmWatermark = value; }

    private volatile PlayerShopView playerShopView;

    public PlayerShopView getPlayerShopView() { return playerShopView; }

    public synchronized void publishPlayerShopView(User viewer, PlayerShopView view) {
        if (!view.currentFor(this, viewer)) return;
        playerShopView = view;
        if (view.currentFor(this, viewer)) npcShopView = null;
        else playerShopView = null;
    }

    public synchronized void clearPlayerShopView(PlayerShopView expected) {
        if (playerShopView == expected) playerShopView = null;
    }

    private volatile NpcShopView npcShopView;

    public NpcShopView getNpcShopView() { return npcShopView; }

    public synchronized void publishNpcShopView(User pc, NpcShopView view) {
        if (view != null && view.currentFor(this, pc)) {
            playerShopView = null;
            npcShopView = view;
        }
    }

    public void clearNpcShopView(NpcShopView view) {
        takeNpcShopView(view);
    }

    public synchronized boolean takeNpcShopView(NpcShopView view) {
        if (view == null || npcShopView != view) return false;
        npcShopView = null;
        return true;
    }

    public synchronized void clearNpcShopViewFor(User pc) {
        if (_activeChar == pc) npcShopView = null;
    }

    public void checkNpcShopRange(User pc) {
        final NpcShopView view = npcShopView;
        if (view != null && !view.currentFor(this, pc)) clearNpcShopView(view);
    }

    private long npcDialogueTarget;
    private int npcDialogueVersion;

    private record AuctionOffer(int characterId, int session, int clanId, int npcId,
            long target, int dialogue, int house, long round, long deadline) {}
    private AuctionOffer auctionOffer;

    public synchronized boolean offerAuction(User pc, int npcId, int houseId,
            long roundId, long deadline) {
        if (roundId <= 0 || deadline <= System.currentTimeMillis() || pc.getClanid() <= 0
                || !canReplyToNpcDialogue(pc, npcDialogueTarget, npcDialogueVersion)
                || !(CWorld.getInstance().findObjectBySmartId(npcDialogueTarget)
                    instanceof CAuctionBoard npc)
                || npc.getId() != npcId) return false;
        auctionOffer = new AuctionOffer(pc.getId(), pc.getSessionStamp(), pc.getClanid(),
                npcId, npcDialogueTarget, npcDialogueVersion, houseId, roundId, deadline);
        return true;
    }

    public synchronized long takeAuctionOffer(User pc, int npcId, int houseId) {
        final AuctionOffer offer = auctionOffer;
        if (offer == null || offer.house != houseId || offer.npcId != npcId
                || offer.characterId != pc.getId() || offer.session != pc.getSessionStamp()
                || offer.clanId != pc.getClanid()
                || !canReplyToNpcDialogue(pc, offer.target, offer.dialogue)) return 0L;
        auctionOffer = null;
        return offer.deadline > System.currentTimeMillis() ? offer.round : 0L;
    }

    public synchronized void trackNpcDialogue(long smartId, boolean newTalk) {
        if (newTalk || smartId != npcDialogueTarget) {
            auctionOffer = null;
            npcShopView = null;
            warehouseNpcTarget = 0L;
            ClearWarehouseView();
            npcDialogueTarget = smartId;
            npcDialogueVersion++;
        }
        if (smartId != 0L && warehouseNpcTarget != smartId
                && IsWarehouseActor(_activeChar)
                && CWorld.getInstance().findObjectBySmartId(smartId) instanceof CNPC npc
                && IsWarehouseNpc(npc) && IsInWarehouseRange(_activeChar, npc)) {
            warehouseNpcTarget = smartId;
        }
    }

    private volatile long warehouseNpcTarget;
    private int warehouseViewGeneration;
    private int warehouseViewObjectId;
    private int warehouseViewKind;
    private int warehouseViewClanId;
    private int warehouseViewPassword;
    private int warehouseViewSession;
    private int[] warehouseViewItemIds;
    private record WarehouseLoad(long ticket, Runnable resume) {}
    private volatile WarehouseLoad warehouseLoad;
    private static final AtomicReferenceFieldUpdater<CUserSocket, WarehouseLoad> WAREHOUSE_LOAD =
            AtomicReferenceFieldUpdater.newUpdater(CUserSocket.class, WarehouseLoad.class, "warehouseLoad");
    private ClanWarehouse pledgeWarehouseView;
    private long pledgeWarehouseLease;

    public synchronized int WarehouseViewGeneration() { return warehouseViewGeneration; }

    public synchronized void DeferWarehouseLoad(long ticket, int generation, Runnable resume) {
        if (ticket <= 0L || generation == 0 || generation != warehouseViewGeneration || resume == null) return;
        final WarehouseLoad pending = warehouseLoad;
        if (pending != null && pending.ticket() == ticket) return;
        warehouseLoad = new WarehouseLoad(ticket, resume);
    }

    public boolean HasWarehouseLoad(long ticket) {
        final WarehouseLoad pending = warehouseLoad;
        return pending != null && pending.ticket() == ticket;
    }

    public Runnable TakeWarehouseLoad(long ticket) {
        if (ticket <= 0L) return null;
        for (;;) {
            final WarehouseLoad pending = warehouseLoad;
            if (pending == null || pending.ticket() != ticket) return null;
            if (WAREHOUSE_LOAD.compareAndSet(this, pending, null)) return pending.resume();
        }
    }

    public synchronized void ConsumePendingWarehouseDeposit() {
        if (warehouseLoad != null || warehouseViewKind == -2 || warehouseViewKind == -4 || warehouseViewKind == -8)
            ClearWarehouseView();
    }

    public synchronized void ClearWarehouseView() {
        final ClanWarehouse vault = pledgeWarehouseView;
        final long lease = pledgeWarehouseLease;
        pledgeWarehouseView = null;
        pledgeWarehouseLease = 0L;
        if (++warehouseViewGeneration == 0) ++warehouseViewGeneration;
        warehouseViewObjectId = 0;
        warehouseViewKind = 0;
        warehouseViewClanId = 0;
        warehouseViewPassword = 0;
        warehouseViewSession = 0;
        warehouseViewItemIds = null;
        warehouseLoad = null;
        if (vault != null) vault.ReleaseWarehouseUser(this, lease);
    }

    public synchronized void ClearWarehouseViewFor(User pc) {
        if (pc != null && _activeChar == pc) {
            warehouseNpcTarget = 0L;
            ClearWarehouseView();
        }
    }

    public void CheckWarehouseRange(User pc) {
        if (warehouseNpcTarget == 0L) return;
        synchronized (this) {
            if (_activeChar != pc || warehouseNpcTarget == 0L) return;
            if (!IsWarehouseActor(pc)
                    || !(CWorld.getInstance().findObjectBySmartId(warehouseNpcTarget) instanceof CNPC npc)
                    || !IsWarehouseNpc(npc) || !IsInWarehouseRange(pc, npc)) {
                warehouseNpcTarget = 0L;
                if (warehouseViewKind != 20 && warehouseViewKind != -20) ClearWarehouseView();
            }
        }
    }

    private boolean IsWarehouseActor(User pc) {
        return pc != null && _activeChar == pc && pc.getNetConnection() == this
                && isConnected() && getConnectionState() == CConnectionState.IN_GAME
                && !pc.isLogoutStarted() && !pc.isDead() && !pc.isGhost()
                && !pc.get_teleport() && !pc.isPrivateShop() && !pc.is무인상점()
                && !pc.isAutoClanjoin() && getAccount() != null;
    }

    private static boolean IsWarehouseNpc(CNPC npc) {
        return !npc.isDead() && CObjectDB.IsWarehouseNPC(npc.getNpcTemplate());
    }

    private static boolean IsInWarehouseRange(User pc, CNPC npc) {
        return pc.getMapId() == npc.getMapId()
                && Math.abs((long) pc.getX() - npc.getX()) <= 12
                && Math.abs((long) pc.getY() - npc.getY()) <= 12;
    }

    public boolean IsWarehouseLeaseTargetLive(User pc) {
        final long target = warehouseNpcTarget;
        return target != 0L && IsWarehouseActor(pc)
                && CWorld.getInstance().findObjectBySmartId(target) instanceof CNPC npc
                && IsWarehouseNpc(npc) && IsInWarehouseRange(pc, npc);
    }

    public boolean IsWarehouseNpcInRange(User pc, int objectId) {
        final long target = warehouseNpcTarget;
        if (!IsWarehouseActor(pc) || target == 0L) return false;
        return CWorld.getInstance().findObjectBySmartId(target) instanceof CNPC npc
                && npc.getId() == objectId && IsWarehouseNpc(npc) && IsInWarehouseRange(pc, npc);
    }

    private boolean IsWarehouseViewTarget(User pc, int objectId, int kind) {
        if (kind == 20) return IsWarehouseActor(pc) && objectId == pc.getId();
        return IsWarehouseNpcInRange(pc, objectId);
    }

    private boolean CanOpenWarehouseView(User pc, int objectId, int kind,
            int suppliedPassword, int expectedClanId) {
        if (!IsWarehouseViewTarget(pc, objectId, kind)) return false;
        return switch (kind) {
            case 2 -> true;
            case 4 -> expectedClanId > 0 && pc.getClanid() == expectedClanId && pc.getClan() != null;
            case 8 -> pc.getLevel() >= 5 && pc.isElf();
            case 3 -> pc.getLevel() >= 5 && !getAccount().isGamePasswordChanging()
                    && (getAccount().getGamePassword() == 0
                        || getAccount().getGamePassword() == suppliedPassword);
            case 5 -> pc.getLevel() >= 5 && expectedClanId > 0
                    && pc.getClanid() == expectedClanId && pc.getClan() != null;
            case 9 -> pc.getLevel() >= 5 && pc.isElf();
            case 10, 20 -> true;
            default -> false;
        };
    }

    public synchronized int BeginWarehouseView(User pc, int objectId, int kind,
            int suppliedPassword, int expectedClanId) {
        if (!IsWarehouseActor(pc)) return 0;
        if ((kind != 5 || pledgeWarehouseView == null)
                && warehouseViewKind == -kind && warehouseViewObjectId == objectId
                && ((kind != 4 && kind != 5) || warehouseViewClanId == expectedClanId)
                && CanOpenWarehouseView(pc, objectId, kind, suppliedPassword, expectedClanId))
            return warehouseViewGeneration;
        ClearWarehouseView();
        if (!CanOpenWarehouseView(pc, objectId, kind, suppliedPassword, expectedClanId)) return 0;
        warehouseViewObjectId = objectId;
        warehouseViewClanId = kind == 4 || kind == 5 ? expectedClanId : 0;
        warehouseViewKind = -kind;
        if (kind == 20) warehouseNpcTarget = 0L;
        return warehouseViewGeneration;
    }

    public synchronized boolean IsPendingClanWarehouseLoad(User pc, int objectId,
            int kind, int clanId, int generation) {
        return (kind == 4 || kind == 5) && pledgeWarehouseView == null
                && generation != 0 && generation == warehouseViewGeneration
                && warehouseViewObjectId == objectId && warehouseViewKind == -kind
                && warehouseViewClanId == clanId && CanOpenWarehouseView(pc, objectId, kind, 0, clanId);
    }

    public synchronized boolean IsPendingWarehouseView(User pc, int objectId, int kind, int generation) {
        return generation != 0 && generation == warehouseViewGeneration
                && warehouseViewObjectId == objectId && warehouseViewKind == -kind
                && IsWarehouseViewTarget(pc, objectId, kind)
                && (kind != 5 || OwnsPledgeWarehouse(pc, pledgeWarehouseView));
    }

    public synchronized boolean BindWarehouseView(User pc, int objectId, int kind,
            int suppliedPassword, int expectedClanId, int generation, int[] listedItemIds) {
        if (generation == 0 || generation != warehouseViewGeneration
                || objectId != warehouseViewObjectId || warehouseViewKind != -kind
                || listedItemIds == null || listedItemIds.length == 0
                || !CanOpenWarehouseView(pc, objectId, kind, suppliedPassword, expectedClanId)) return false;
        if (kind == 5 && !OwnsPledgeWarehouse(pc, pledgeWarehouseView)) return false;
        Arrays.sort(listedItemIds);
        warehouseViewItemIds = listedItemIds;
        warehouseViewSession = pc.getSessionStamp();
        warehouseViewClanId = kind == 5 ? expectedClanId : 0;
        warehouseViewPassword = kind == 3 ? getAccount().getGamePassword() : 0;
        warehouseViewKind = kind;
        return true;
    }

    public synchronized boolean IsListedWarehouseItem(int itemId) {
        return itemId > 0 && warehouseViewItemIds != null
                && Arrays.binarySearch(warehouseViewItemIds, itemId) >= 0;
    }

    public synchronized boolean CanUseWarehouse(User pc, int objectId, int kind) {
        if (kind == 2 || kind == 4 || kind == 8) return IsWarehouseNpcInRange(pc, objectId);
        if (warehouseViewKind != kind || warehouseViewObjectId != objectId) return false;
        if (!IsWarehouseViewTarget(pc, objectId, kind)
                || warehouseViewSession != pc.getSessionStamp()) {
            if (_activeChar == pc) {
                warehouseNpcTarget = 0L;
                ClearWarehouseView();
            }
            return false;
        }
        return switch (kind) {
            case 3 -> !getAccount().isGamePasswordChanging()
                    && warehouseViewPassword == getAccount().getGamePassword();
            case 5 -> warehouseViewClanId > 0 && pc.getClanid() == warehouseViewClanId
                    && pc.getClan() != null && OwnsPledgeWarehouse(pc, pledgeWarehouseView);
            case 9 -> pc.isElf() && pc.getLevel() >= 5;
            case 10, 20 -> true;
            default -> false;
        };
    }

    public synchronized boolean CloseWarehouseView(User pc, int objectId, int kind) {
        if (pc == null || _activeChar != pc || kind <= 0 || warehouseViewObjectId != objectId
                || (warehouseViewKind != kind && warehouseViewKind != -kind)) return false;
        ClearWarehouseView();
        return true;
    }

    public synchronized long AcquirePledgeWarehouseView(User pc, ClanWarehouse vault,
            int objectId, int clanId, int generation) {
        if (generation == 0 || generation != warehouseViewGeneration || objectId != warehouseViewObjectId
                || warehouseViewKind != -5 || vault == null || pledgeWarehouseView != null
                || !CanOpenWarehouseView(pc, objectId, 5, 0, clanId)) return 0L;
        final long lease = WarehouseManager.nextSessionLease();
        if (!vault.AcquireWarehouseUser(pc, this, lease)) return 0L;
        pledgeWarehouseView = vault;
        pledgeWarehouseLease = lease;
        return lease;
    }

    public synchronized boolean OwnsPledgeWarehouse(User pc, ClanWarehouse vault) {
        return vault != null && pledgeWarehouseView == vault
                && vault.OwnsWarehouseUser(pc, this, pledgeWarehouseLease);
    }

    public synchronized boolean BindPledgeWarehouseView(User pc, int objectId,
            int clanId, ClanWarehouse vault, long lease, int generation, int[] listedItemIds) {
        return pledgeWarehouseView == vault && pledgeWarehouseLease == lease
                && BindWarehouseView(pc, objectId, 5, 0, clanId, generation, listedItemIds);
    }

    public synchronized void ReleasePledgeWarehouseView(ClanWarehouse vault, long lease) {
        if (vault == null || lease <= 0L) return;
        if (pledgeWarehouseView == vault && pledgeWarehouseLease == lease) ClearWarehouseView();
        else vault.ReleaseWarehouseUser(this, lease);
    }

    public int npcDialogueVersion() { return npcDialogueVersion; }

    public boolean canReplyToNpcDialogue(User pc, long smartId, int version) {
        if (smartId == 0 || npcDialogueTarget != smartId || npcDialogueVersion != version
                || !isConnected() || _activeChar != pc || pc.getNetConnection() != this
                || getConnectionState() != CConnectionState.IN_GAME || pc.isDead()
                || pc.isGhost() || pc.isPrivateShop() || pc.is무인상점() || pc.isAutoClanjoin()) return false;
        return CWorld.getInstance().findObjectBySmartId(smartId) instanceof CNPC npc
                && !npc.isDead() && pc.getMapId() == npc.getMapId()
                && Math.abs((long) pc.getX() - npc.getX()) <= 6
                && Math.abs((long) pc.getY() - npc.getY()) <= 6;
    }

	public void setActiveChar(User pc) {
        onCharacterChanged(pc);
        if (_activeChar != pc || pc == null) {
            _gameSessionReady = false;
            PlaySupport2019.onClientDetached(this);
            automationSession = null;
            clearPssWindowSession();
        }
        synchronized (this) {
            if (pc != null && _activeChar != pc && (socketLifecycle & FORCED_CHARACTER_CLOSE) != 0)
                throw new IllegalStateException("Cannot replace the character during a forced logout");
            if (_activeChar != pc || pc == null) {
                bossAlarmWatermark = -1L;
                playerShopView = null;
                trackNpcDialogue(0L, true);
            }
            _activeChar = pc;
        }
	}

    private volatile ClientAutomationSession automationSession;
    private volatile int pssClaimPending, pssQueryPending;
    private static final AtomicIntegerFieldUpdater<CUserSocket> PSS_CLAIM =
            AtomicIntegerFieldUpdater.newUpdater(CUserSocket.class, "pssClaimPending");
    private static final AtomicIntegerFieldUpdater<CUserSocket> PSS_QUERY =
            AtomicIntegerFieldUpdater.newUpdater(CUserSocket.class, "pssQueryPending");
    private volatile PssConfig.Settings pssCacheSettings;
    private volatile long pssCacheDay;
    private volatile int pssCacheSeconds = -1;

    public boolean tryBeginPssClaim() { return PSS_CLAIM.compareAndSet(this, 0, 1); }
    public void endPssClaim() { pssClaimPending = 0; }
    public boolean isPssClaimPending() { return pssClaimPending != 0; }
    public boolean tryBeginPssQuery() { return PSS_QUERY.compareAndSet(this, 0, 1); }
    public void endPssQuery() { pssQueryPending = 0; }
    public int cachedPssSeconds(PssConfig.Settings settings, long day) {
        return pssCacheSettings == settings && pssCacheDay == day ? pssCacheSeconds : -1;
    }
    public void cachePssSeconds(PssConfig.Settings settings, long day, int seconds) {
        pssCacheSeconds = seconds;
        pssCacheDay = day;
        pssCacheSettings = settings;
    }
    public void invalidatePssCache() { pssCacheSettings = null; }

    private volatile PlaySupportWindow.Session pssWindowSession;

    public PlaySupportWindow.Session peekPssWindowSession() {
        return pssWindowSession;
    }

    public synchronized PlaySupportWindow.Session pssWindowSession() {
        if (pssWindowSession == null)
            pssWindowSession = new PlaySupportWindow.Session(this);
        return pssWindowSession;
    }

    private void clearPssWindowSession() {
        final var current = pssWindowSession;
        pssWindowSession = null;
        if (current != null) current.close();
    }
    private volatile boolean clientPssMapRules;
    private static final AtomicReferenceFieldUpdater<CUserSocket, ClientAutomationSession> AUTOMATION =
            AtomicReferenceFieldUpdater.newUpdater(CUserSocket.class, ClientAutomationSession.class, "automationSession");

    public ClientAutomationSession getAutomationSession() { return automationSession; }
    public boolean requiresPlayerTeleportRules() { return clientPssMapRules; }

    public boolean tryClaimAutomation(ClientAutomationSession requested) {
        if (requested == null) throw new NullPointerException("requested");
        if (!requested.clientDriven()) return AUTOMATION.compareAndSet(this, null, requested);
        if (!isConnected() || !_gameSessionReady || !changePlaySupportAutomation(null, requested)) return false;
        clientPssMapRules = true;
        if (!isConnected() || !_gameSessionReady) {
            changePlaySupportAutomation(requested, null);
            return false;
        }
        return true;
    }

    public boolean releaseAutomation(ClientAutomationSession expected) {
        return expected != null && (expected.clientDriven()
                ? changePlaySupportAutomation(expected, null) : AUTOMATION.compareAndSet(this, expected, null));
    }

    public boolean replaceAutomation(ClientAutomationSession expected, ClientAutomationSession next) {
        return expected != null && next != null && expected.clientDriven()
                && next.clientDriven() && changePlaySupportAutomation(expected, next);
    }

    private boolean changePlaySupportAutomation(ClientAutomationSession expected, ClientAutomationSession next) {
        final User pc = getActiveChar();
        if (pc == null || !_gameSessionReady) return AUTOMATION.compareAndSet(this, expected, next);
        synchronized (pc) {
            if (!AUTOMATION.compareAndSet(this, expected, next)) return false;
            if (_gameSessionReady && isCurrentCharacter(pc))
                CWorld.getInstance().refreshPlaySupportOccupancy(pc, this);
            return true;
        }
    }

    public boolean isGameSessionReady() {
        return _gameSessionReady;
    }

    public boolean isCurrentCharacter(User pc) {
        return pc != null && isConnected() && getActiveChar() == pc
                && pc.getNetConnection() == this;
    }

    public boolean ownsReadyGameSession() {
        if (!_gameSessionReady || getConnectionState() != CConnectionState.IN_GAME
                || getAccount() == null) {
            return false;
        }
        final User pc = getActiveChar();
        return isCurrentCharacter(pc) && !pc.isLogoutStarted();
    }

    public void publishGameSessionReady(User pc) {
        if (pc != null && _activeChar == pc &&
                _connectionState == CConnectionState.IN_GAME && isConnected()) {
            _gameSessionReady = true;
        }
    }

    public void clearGameSessionReady() {
        _gameSessionReady = false;
        playerShopView = null;
        PlaySupport2019.onClientDetached(this);
        automationSession = null;
        clearPssWindowSession();
    }

	public User getActiveChar() {
		return _activeChar;
	}

	public void setAccount(Account account) {
        onAccountChanged(account);
		this.account = account;
	}

	public Account getAccount() {
		return account;
	}

    public String loginRegistryKey() { return loginRegistryKey; }
    public void setLoginRegistryKey(String key) { loginRegistryKey = key; }

	public String getAccountName() {
        final Account current = account;
		return current != null ? current.getName() : null;
	}

	public String getIp() {
		return _remoteAddress;
	}

	public String getHostname() {
		return getIp();
	}

	public boolean isConnected() {
		return _gameSession && isClientConnected() && (socketLifecycle & LOGOUT_STARTED) == 0;
	}

	public boolean isClosed() {
		return !isConnected();
	}

	private void enqueue(CServerPacket data) {
		if (data == null || !isConnected()) return;

		try {
			enqueuePacket(data);
		} catch (Exception e) {
			LOG.log(Level.SEVERE, "Failed to enqueue packet write", e);
		}
	}

	public void sendPacket(byte[] data) {
		enqueue(data);
	}

	public void sendPacket(CServerPacket bp) {
		enqueue(bp);
	}

	private void enqueue(byte[] data) {
		if (data == null || data.length == 0 || !isConnected()) return;

		try {
            enqueuePacket(new CBytesPacket(data));
		} catch (Exception e) {
			LOG.log(Level.SEVERE, "Failed to enqueue packet write", e);
		}
	}

    public void sendPacket(ProtoOutputStream stream, boolean isClear) {
		if (stream == null) return;

		try {
			if (!stream.isCreated()) {
				stream.createProtoBytes();
			}
			enqueue(stream.getProtoBytes());

		} finally {
			if (isClear) {
				stream.dispose();
			}
		}
	}

	public void directSendPacketBytes(Collection<byte[]> col) {
		if (col == null || col.isEmpty()) return;

		for (byte[] data : col) {
			if (data == null) continue;

			try {
				enqueue(data);
			} catch (Exception e) {
				LOG.log(Level.WARNING, "directSendPacketBytes 실패", e);
			}
		}
	}

	protected void writePacket(
			IPacketWriter<CUserSocket> packet) {

		if (packet == null || !isConnected()) {
			return;
		}

		enqueuePacket(packet);
	}

	public void close(
			IPacketWriter<CUserSocket> packet) {

		if (!isConnected()) {
			LOG.warning(
					String.format(
							"[GameClient Close Skip] 이미 종료 중 - IP: %s",
							getHostAddress()));
			return;
		}

		requestClientClose(packet);
	}

	public void disconnect() {
		if (!beginClientDisconnect()) {
			return;
		}

		try {
			onDisconnection();

		} catch (Throwable t) {
			LOG.log(
					Level.SEVERE,
					String.format(
							"[GameClient Disconnect Err] onDisconnection() 중 예외 발생 - IP: %s",
							getHostAddress()),
					t);

		} finally {
			finishClientDisconnect();
		}
	}

	public String getHostAddress() {
		return getRemoteAddress();
	}

	public int incrementEmptyPacketCount() {
		return ++_emptyPacketCount;
	}

	public void resetEmptyPacketCount() {
		_emptyPacketCount = 0;
	}

	public boolean markShardLogged() {
		return SHARD_LOGGED.compareAndSet(this, 0, 1);
	}

	public void initPacketShard(int shardMask) {
		if (_packetShard >= 0) {
			return;
		}

		_packetShard = affinityShard();
	}

	public int getPacketShard() {
		return _packetShard;
	}

	private volatile CConnectionState _connectionState = CConnectionState.CONNECTED;

	public CConnectionState getConnectionState() {
		return _connectionState;
	}

	public void setConnectionState(CConnectionState connectionState) {
        if (connectionState != CConnectionState.IN_GAME) {
            _gameSessionReady = false;
            PlaySupport2019.onClientDetached(this);
            clearPssWindowSession();
        }
		_connectionState = connectionState;
        onSessionStateChanged(connectionState);
	}

	public boolean isLoggedIn() {
		return _connectionState == CConnectionState.IN_GAME || _connectionState == CConnectionState.AUTHENTICATED
				|| _connectionState == CConnectionState.OUT_GAME || _connectionState == CConnectionState.DISCONNECTED;
	}

	public boolean checkPacketRateLimit() {
		return checkPacketRateLimit(System.currentTimeMillis());
	}

	public boolean checkPacketRateLimit(long now) {
		if (now < _lastCheckTime) {
			_lastCheckTime = now;
			_packetCount = 0;
			return false;
		}

		if (now - _lastCheckTime > 1000L) {
			_packetCount = 0;
			_lastCheckTime = now;
		}

		_packetCount++;
		return _packetCount > CIOConfig.PACKET_LIMIT_PER_SEC;
	}

	private String _lastSelectedCharName;
	public String getLastSelectedCharName() {
		return _lastSelectedCharName;
	}
	public void setLastSelectedCharName(String name) {
		_lastSelectedCharName = name;
	}

	public int getChatCount() {
		return chatCount;
	}

	public void setChatCount(int i) {
		chatCount = i;
	}

	private int secondpasswordfailurecount = 0;
	public int getSecondPasswordFailureCount() {
		return secondpasswordfailurecount;
	}
	public int incSecondPasswordFailureCount() {
		return ++secondpasswordfailurecount;
	}
	public void resetSecondPasswordFailureCount() {
		secondpasswordfailurecount = 0;
	}

    private final class CUserSocketReleaseTask implements Runnable {
        private final User pc;
        private final int stamp;
        private volatile boolean waitingForCacheD;
        private volatile Thread logoutThread;
        private boolean scheduled;
        private boolean signaled;
        private boolean complete;

        private CUserSocketReleaseTask(User pc) {
            this.pc = pc;
            stamp = pc.getSessionStamp();
        }

        private void requestRelease() {
            synchronized (this) {
                if (complete) return;
                if (scheduled) {
                    signaled = true;
                    return;
                }
                scheduled = true;
            }
            submitTerminalRelease(this);
        }

        private void ownerApplyFinished() {
            waitingForCacheD = false;
            requestRelease();
        }

        private boolean ownsActor() {
            return _activeChar == pc && pc.getNetConnection() == CUserSocket.this
                    && pc.getSessionStamp() == stamp;
        }

        private boolean awaitItemTransfers() {
            if (waitingForCacheD) return true;
            final CacheD cache = CacheD.getInstance();
            final int ownerId = pc.getId();
            waitingForCacheD = true;
            if (cache.deferLogoutForOwnerApply(ownerId, this::ownerApplyFinished)) return true;
            waitingForCacheD = false;
            return (pc.hasReservedItemTransfer() && !cache.isOwnerPersistenceBlocked(ownerId))
                    || pc.hasItemTransferContinuation();
        }

        private boolean releaseActor() {
            if (pc.isLogoutStarted() && !pc.isLogoutComplete()) return false;
            if (ownsActor() && awaitItemTransfers()) return false;
            try {
                if (ownsActor() && ((!pc.isPrivateShop() && !pc.isAutoClanjoin())
                        || matchesForcedLogout(pc, stamp)
                        || CacheD.getInstance().isOwnerPersistenceBlocked(pc.getId()))) {
                    logoutThread = Thread.currentThread();
                    try { logoutPlayer(pc); }
                    finally { logoutThread = null; }
                }
            } finally {
                try { cleanupAfterLogout(pc); }
                catch (RuntimeException failure) { LOG.log(Level.SEVERE, "Terminal session cleanup failed", failure); }
                finally { terminalRelease = null; }
            }
            return true;
        }

        @Override public void run() {
            boolean released = false;
            try {
                released = releaseActor();
            } finally {
                final boolean repeat;
                synchronized (this) {
                    complete = released;
                    scheduled = false;
                    repeat = !released && signaled;
                    signaled = false;
                }
                if (repeat) requestRelease();
            }
        }
    }
}
