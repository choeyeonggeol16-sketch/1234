package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.L1PcInstance;
import boxcheck.Trace;
public final class SC_PacketBox {
    public static void broadcastGreen(String msg){ Trace.add("green:"+msg); }
}
