package l1j.server.server.model.network.core.connection;
import java.nio.*;
import java.util.*;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
public final class CUserSocket {
    public boolean connected=true, live=true, reserve=true, accept=true, throwCommit;
    public int checks,customerChecks,begins,commits,aborts;
    public byte[] wire;
    public boolean isConnected(){checks++;return connected;}
    public boolean isClientConnected(){customerChecks++;return live;}
    public CIOFrame beginDirectFrame(int length) {
        begins++;
        if(!reserve)return null;
        var frame=new CIOFrame();
        wire=new byte[length];
        var buf=new Assemble();
        buf.armExternal(ByteBuffer.wrap(wire).order(ByteOrder.LITTLE_ENDIAN),0,length);
        buf.beginDirect();
        buf.position(2);
        try {
            var f=CIOFrame.class.getDeclaredField("buffer");
            f.setAccessible(true);f.set(frame,buf);
        } catch (ReflectiveOperationException e){throw new AssertionError(e);}
        return frame;
    }
    public boolean commitDirectFrame(CIOFrame frame) {
        if(frame.buffer().position()!=wire.length)throw new AssertionError("frame size "+frame.buffer().position()+" vs "+wire.length);
        commits++;
        if(throwCommit)throw new IllegalStateException("test");
        return accept;
    }
    public void abortDirectFrame(CIOFrame frame){aborts++;}
}
