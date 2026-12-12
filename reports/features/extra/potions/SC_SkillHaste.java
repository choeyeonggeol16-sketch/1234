package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import static test.Trace.emit;
public final class SC_SkillHaste {
public static boolean send(CCreature pc,int id,int mode,int time){return emit("haste:"+id+":"+mode+":"+time);}
public static void broadcast(CCreature pc,int id,int mode,int time){emit("hasteBroadcast:"+id+":"+mode+":"+time);}
}
