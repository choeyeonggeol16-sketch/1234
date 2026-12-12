package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.L1PcInstance;
import boxcheck.Trace;
public final class SC_SystemMessage {
    public static boolean send(L1PcInstance pc, String msg) { Trace.add("failure:"+msg); return true; }
    public static void broadcast(String msg){ Trace.add("broadcast:"+msg); }
}
