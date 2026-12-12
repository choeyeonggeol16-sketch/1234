package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.User;
public class SC_NPCTalkReturn {
    public static boolean send(User user,int id,String html,String[] args){user.sendPackets(html+"-"+id+java.util.Arrays.toString(args));return true;}
}
