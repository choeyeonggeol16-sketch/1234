package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import static test.Trace.emit;
public final class SC_SkillIconGFX {
public static boolean send(User pc,int icon,int time,boolean active){return emit("blue:"+icon+":"+time+":"+active);}
}
