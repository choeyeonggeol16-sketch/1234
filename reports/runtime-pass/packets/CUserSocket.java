package l1j.server.server.model.network.core.connection;

import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

/** No network. Capture the packet just before publication, using real pooled SEND frames. */
public final class CUserSocket {
    private final CIOBufferPool pool = new CIOBufferPool(1, 4, 1, 2);
    public byte[] body;
    public int aborts, commits, begins, capacity;
    public boolean connected = true, reserve = true, commit = true;
    public Runnable onReserve;

    public boolean isConnected() { return connected; }
    public boolean isClientConnected() { return connected; }
    public CIOFrame beginDirectFrame(int required) {
        ++begins;
        capacity = required;
        if (!reserve) return null;
        if (onReserve != null) onReserve.run();
        return pool.acquireSend(required).beginDirectFrame(this);
    }

    public boolean commitDirectFrame(CIOFrame frame) {
        if (!commit) return false;
        var lease = frame.ioLease(this);
        body = new byte[frame.buffer().position() - CIOBufferPool.HEADER_BYTES];
        lease.buffer().get(CIOBufferPool.HEADER_BYTES, body);
        ++commits;
        frame.finishIO();
        pool.release(lease);
        return true;
    }

    public void abortDirectFrame(CIOFrame frame) {
        var lease = frame.ioLease(this);
        ++aborts;
        frame.finishIO();
        pool.release(lease);
    }

    public void empty() {
        if (pool.usedSendSlots() != 0) throw new AssertionError("pooled lease retained");
    }
}
