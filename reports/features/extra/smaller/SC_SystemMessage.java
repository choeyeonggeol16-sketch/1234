package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.User;
public class SC_SystemMessage {
    public static boolean send(User user,String text){user.sendPackets(text);return true;}
}
