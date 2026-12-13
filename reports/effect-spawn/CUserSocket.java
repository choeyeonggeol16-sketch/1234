package l1j.server.server.model.network.core.connection;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer.Source;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class CUserSocket {
    public record Effect(int actor, int gfx) {}
    public static final CIOBufferPool pool = new CIOBufferPool(4, 16, 1, 4);
    public static int sources;
    public int stuns;
    public final List<Effect> effects = new ArrayList<>();
    private final User owner;
    public boolean connected = true, current = true, broken;
    public CUserSocket(User owner) { this.owner=owner; }
    public boolean isConnected() { return connected; }
    public boolean isClientConnected() { return connected; }
    public boolean isCurrentCharacter(User actor) { return current && actor == owner && actor.getNetConnection()==this; }
    public Source createPooledWritableConstBuffer(int size) {
        CIOBufferEx lease = pool.acquireSharedSource(size);
        if (lease==null) throw new AssertionError("pool");
        sources++;
        return new Source(pool,lease);
    }
    public void sealPooledWritableConstBuffer(Source src, int length) { src.sealJava(length); }
    private boolean receive(ByteBuffer wire,int size) {
        if (broken) throw new IllegalStateException("injected recipient failure");
        var b=wire.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        if(size==4 && (b.get(2)&255)==Opcodes.S_PARALYSE && b.get(3)==22){stuns++;return true;}
        if(size!=15 || (b.get(2)&255)!=Opcodes.S_EFFECT || b.getShort(9)!=0 || b.getInt(11)!=0)
            throw new AssertionError("unexpected packet length="+size+" op="+(b.get(2)&255));
        effects.add(new Effect(b.getInt(3),b.getShort(7)&65535));
        return true;
    }
    public boolean sendFrozenWire(ByteBuffer wire) { return sendFrozenWireBestEffort(wire); }
    public boolean sendFrozenWireBestEffort(ByteBuffer wire) {
        if(wire.remaining()!=(wire.getShort(0)&65535)) throw new AssertionError("wire size");
        return receive(wire,wire.remaining());
    }
    public CIOFrame beginDirectFrame(int size) { return pool.acquireSend(size).beginDirectFrame(this); }
    public boolean commitDirectFrame(CIOFrame frame) {
        var lease=frame.ioLease(this);
        boolean committed=receive(lease.buffer(),frame.buffer().position());
        frame.finishIO();
        pool.release(lease);
        return committed;
    }
    public void abortDirectFrame(CIOFrame frame) {
        var lease=frame.ioLease(this);
        frame.finishIO();
        pool.release(lease);
    }
}
