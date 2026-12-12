package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.L1PcInstance;
import boxcheck.Trace;
public final class SC_ServerMessage {
    public static boolean send(L1PcInstance pc, int id, String msg) {
        Trace.acquired("personal:"+id+":"+msg);
        return true;
    }
}
