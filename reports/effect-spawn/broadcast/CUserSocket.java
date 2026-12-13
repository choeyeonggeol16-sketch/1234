package l1j.server.server.model.network.core.connection;

import java.nio.ByteBuffer;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer.Source;

/**
 * QA classpath only. Stops at the FIFO boundary, with the real pooled source,
 * framing, eligibility checks and reference counting in front of this sink.
 */
public final class CUserSocket {
    public interface Sink {
        void accept(User owner, ByteBuffer frame, boolean optional);
    }

    public static final CIOBufferPool pool = new CIOBufferPool(8, 16, 1, 4);
    private final User owner;
    private final Sink sink;
    public boolean connected = true;
    public boolean current = true;

    public CUserSocket(User owner, Sink sink) {
        this.owner = owner;
        this.sink = sink;
    }

    public boolean isConnected() { return connected; }
    public boolean isClientConnected() { return connected; }
    public boolean isCurrentCharacter(User pc) {
        return connected && current && pc == owner && owner.getNetConnection() == this;
    }

    public Source createPooledWritableConstBuffer(int capacity) {
        CIOBufferEx lease = pool.acquireSharedSource(capacity);
        if (lease == null) throw new AssertionError("test pool exhausted");
        try {
            return new Source(pool, lease);
        } catch (RuntimeException | Error failure) {
            pool.release(lease);
            throw failure;
        }
    }

    public void sealPooledWritableConstBuffer(Source source, int length) {
        source.sealJava(length);
    }

    public boolean sendFrozenWire(ByteBuffer frame) {
        sink.accept(owner, frame, false);
        return true;
    }

    public boolean sendFrozenWireBestEffort(ByteBuffer frame) {
        sink.accept(owner, frame, true);
        return true;
    }
}
