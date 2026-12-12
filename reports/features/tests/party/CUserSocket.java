package l1j.server.server.model.network.core.connection;
import l1j.server.server.model.Instance.L1PcInstance;
public final class CUserSocket {
    public boolean connected = true;
    private final L1PcInstance player;
    public CUserSocket(L1PcInstance player) { this.player=player; }
    public boolean isCurrentCharacter(L1PcInstance pc) {return pc==player && connected && pc.getNetConnection()==this;}
    public boolean isConnected() {return connected;}
    public L1PcInstance getActiveChar() {return player;}
}
