package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import static test.Trace.emit;
public final class SC_Paralysis {
public static boolean send(User pc,int mode,boolean active){return emit("unlock:"+mode+":"+active);}
}
