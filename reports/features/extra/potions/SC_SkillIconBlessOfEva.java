package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import static test.Trace.emit;
public final class SC_SkillIconBlessOfEva {
public static boolean send(CCreature pc,int id,int time){return emit("breath:"+id+":"+time);}
}
