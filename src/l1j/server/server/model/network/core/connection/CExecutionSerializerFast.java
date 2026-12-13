// 같은 실행 단위의 작업이 순서대로 처리되도록 조정한다.
package l1j.server.server.model.network.core.connection;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public abstract class CExecutionSerializerFast {
    static final int SOCKET_SLOTS = 512;
    static final int SOCKET_MASK = SOCKET_SLOTS - 1;
    static final int SOCKET_REJECT_AT = SOCKET_SLOTS - 8;
    static final byte SOCKET_SEND_START = 1;
    static final byte SOCKET_WRITE_COMPLETE = 2;
    static final byte SOCKET_SEND_ENQUEUE = 3;
    static final byte SOCKET_CANCELLED = 4;
    static final byte SOCKET_PACKED_ACTION = 5;
    final byte[] _socketCallbacks = new byte[SOCKET_SLOTS];
    final long[] _socketArguments = new long[SOCKET_SLOTS];
    final CIOBufferEx[] _socketSendArguments = new CIOBufferEx[SOCKET_SLOTS];

    volatile long _socketTicket;
    volatile long _socketHead;
    volatile int _socketPending;
    volatile int _socketDraining;
    volatile int _socketStartPending;
    volatile Thread _socketOwner;
    boolean _readSocketOwnerActive;
    volatile boolean _socketPosting;
    long _inlineWriteCompletion;
    volatile long _prefixWriteCompletion;
    boolean _socketExecutingTicket;
    volatile long _writeEvent;

    static final boolean READ_WRITE_OWNER_FUSION = true;
    static final boolean COALESCE_SEND_START = true;
    static final boolean INLINE_WRITE_COMPLETION = true;

    static final VarHandle SOCKET_TICKET, SOCKET_PENDING, SOCKET_DRAINING, SOCKET_START_PENDING, WRITE_EVENT;
    static final VarHandle SOCKET_CALLBACK_SLOT = MethodHandles.arrayElementVarHandle(byte[].class);
    static final VarHandle SOCKET_ARGUMENT_SLOT = MethodHandles.arrayElementVarHandle(long[].class);
    static {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup();
            SOCKET_TICKET = lookup.findVarHandle(CExecutionSerializerFast.class, "_socketTicket", long.class);
            SOCKET_PENDING = lookup.findVarHandle(CExecutionSerializerFast.class, "_socketPending", int.class);
            SOCKET_DRAINING = lookup.findVarHandle(CExecutionSerializerFast.class, "_socketDraining", int.class);
            SOCKET_START_PENDING = lookup.findVarHandle(CExecutionSerializerFast.class, "_socketStartPending", int.class);
            WRITE_EVENT = lookup.findVarHandle(CExecutionSerializerFast.class, "_writeEvent", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public abstract void close();
    abstract boolean serializerClosed();
    abstract void notifyClosedWhenReleased();
    abstract void driveWriteOnce();
    abstract void drainWriteCompletion(long event);
    abstract void acceptStagedSend(CIOBufferEx lease);
    abstract void acceptPackedAction(long packed);
    abstract boolean hasCommittedWriteReady();

    final boolean isSocketSerializerOwner() {
        return _socketOwner == Thread.currentThread() && !_socketPosting;
    }

    final boolean canExecuteOwnerControlDirect() {
        if (!isSocketSerializerOwner()) return false;
        if (!READ_WRITE_OWNER_FUSION || !_readSocketOwnerActive) return true;
        return (int) SOCKET_PENDING.getVolatile(this) == 0
                && (long) SOCKET_TICKET.getVolatile(this) == _socketHead
                && (!COALESCE_SEND_START
                    || (int) SOCKET_START_PENDING.getAcquire(this) == 0);
    }

    final boolean serializeSocketCallback(byte kind, long argument) {
        if (canExecuteOwnerControlDirect()) {
            if (kind == SOCKET_SEND_START) driveWriteOnce();
            else if (kind == SOCKET_WRITE_COMPLETE
                    && WRITE_EVENT.compareAndSet(this, argument, 0L))
                drainWriteCompletion(argument);
            return true;
        }
        for (;;) {
            final int pending = (int) SOCKET_PENDING.getVolatile(this);
            if (pending >= SOCKET_REJECT_AT) return false;
            if (SOCKET_PENDING.compareAndSet(this, pending, pending + 1)) break;
        }
        final long ticket = (long) SOCKET_TICKET.getAndAdd(this, 1L);
        final int slot = (int) ticket & SOCKET_MASK;
        SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, argument);
        SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, kind);
        drainSocketCallbacks();
        return true;
    }

    final void drainPublishedSocketCallbacks() {
        if (_socketOwner == Thread.currentThread()
                && (int) SOCKET_DRAINING.getVolatile(this) != 0) {
            if (!_socketPosting && !_socketExecutingTicket)
                drainSocketCallbacksOwnedReady();
            return;
        }
        drainSocketCallbacks();
    }

    final void drainSocketCallbacks() {
        if (!SOCKET_DRAINING.compareAndSet(this, 0, 1)) return;
        drainSocketCallbacksAcquired();
    }

    final void drainSocketCallbacksOwnedReady() {
            for (;;) {
                if (INLINE_WRITE_COMPLETION && _inlineWriteCompletion != 0L) {
                    final long inline = _inlineWriteCompletion;
                    _inlineWriteCompletion = 0L;
                    try {
                        if (WRITE_EVENT.compareAndSet(this, inline, 0L))
                            drainWriteCompletion(inline);
                    } catch (Throwable failure) { close(); }
                    continue;
                }
                final int pending = (int) SOCKET_PENDING.getVolatile(this);
                final int slot = (int) _socketHead & SOCKET_MASK;
                final long kind = pending == 0 ? 0L
                        : (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, slot);
                if (_prefixWriteCompletion != 0L && !_socketPosting
                        && (pending == 0 || kind == 0L)) {
                    final long prefix = _prefixWriteCompletion;
                    _prefixWriteCompletion = 0L;
                    try {
                        if (WRITE_EVENT.compareAndSet(this, prefix, 0L))
                            drainWriteCompletion(prefix);
                    } catch (Throwable failure) { close(); }
                    continue;
                }
                if (pending == 0 || kind == 0L) break;
                final long argument = (long) SOCKET_ARGUMENT_SLOT.getAcquire(_socketArguments, slot);
                final CIOBufferEx sendLease = kind == SOCKET_SEND_ENQUEUE
                        ? _socketSendArguments[slot] : null;
                _socketSendArguments[slot] = null;
                SOCKET_ARGUMENT_SLOT.setRelease(_socketArguments, slot, 0L);
                SOCKET_CALLBACK_SLOT.setRelease(_socketCallbacks, slot, (byte) 0);
                ++_socketHead;
                final boolean outerExecutingTicket = _socketExecutingTicket;
                if (INLINE_WRITE_COMPLETION) _socketExecutingTicket = true;
                try {
                    if (kind == SOCKET_WRITE_COMPLETE) {
                        if (WRITE_EVENT.compareAndSet(this, argument, 0L))
                            drainWriteCompletion(argument);
                    } else if (kind == SOCKET_SEND_START) {
                        driveWriteOnce();
                    } else if (kind == SOCKET_SEND_ENQUEUE && sendLease != null) {

                        acceptStagedSend(sendLease);
                    } else if (kind == SOCKET_PACKED_ACTION) {
                        acceptPackedAction(argument);
                    } else if (kind != SOCKET_CANCELLED) {
                        close();
                    }
                } catch (Throwable failure) {
                    close();
                } finally {
                    if (INLINE_WRITE_COMPLETION) _socketExecutingTicket = outerExecutingTicket;
                    SOCKET_PENDING.getAndAdd(this, -1);
                }
            }
    }

    final void drainSocketCallbacksAcquired() {
        for (;;) {
            _socketOwner = Thread.currentThread();
            drainSocketCallbacksOwnedReady();

            if (COALESCE_SEND_START
                    && (int) SOCKET_START_PENDING.getAcquire(this) != 0
                    && ((int) SOCKET_PENDING.getVolatile(this) == 0
                        || hasCommittedWriteReady())
                    && (int) SOCKET_START_PENDING.getAndSet(this, 0) != 0) {
                try { driveWriteOnce(); }
                catch (Throwable failure) { close(); }
            }

            if (serializerClosed() && (int) SOCKET_PENDING.getVolatile(this) == 0) {
                final long stranded = (long) WRITE_EVENT.getAndSet(this, 0L);
                if (stranded != 0L) {
                    try { drainWriteCompletion(stranded); }
                    catch (Throwable ignored) { close(); }
                }
                try { driveWriteOnce(); }
                catch (Throwable ignored) { close(); }
            }

            if (INLINE_WRITE_COMPLETION && _inlineWriteCompletion != 0L)
                continue;

            final int nextSlot = (int) _socketHead & SOCKET_MASK;
            _socketOwner = null;
            SOCKET_DRAINING.setVolatile(this, 0);

            final int pending = (int) SOCKET_PENDING.getVolatile(this);
            final boolean startReady = COALESCE_SEND_START
                    && (int) SOCKET_START_PENDING.getAcquire(this) != 0
                    && (pending == 0 || hasCommittedWriteReady());
            final boolean callbackReady = pending != 0
                    && (byte) SOCKET_CALLBACK_SLOT.getAcquire(_socketCallbacks, nextSlot) != 0L;
            final boolean prefixReady = _prefixWriteCompletion != 0L && !_socketPosting;
            if ((!startReady && !callbackReady && !prefixReady)
                    || !SOCKET_DRAINING.compareAndSet(this, 0, 1)) break;
        }
        notifyClosedWhenReleased();
    }
}
