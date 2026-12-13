// 자동 사냥 설정 창의 표시 상태를 관리한다.
package l1j.server.server.packets.Protocol.MainServer.PlaySupport.window;

import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PssNativeWindow;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class PlaySupportWindow {
    public static final int ITEM_ID = 900000901;
    public static final String ITEM_NAME = "Play Supporter";
    public static final int REGISTER_START = 0x7DF0, REGISTER_COMMIT = 0x7DF1, REGISTER_BYTE = 0x7E00;
    private static final Logger LOG = Logger.getLogger(PlaySupportWindow.class.getName());

    private PlaySupportWindow() { }

    private static User player(CUserSocket client) {
        return client != null && client.ownsReadyGameSession() ? client.getActiveChar() : null;
    }

    public static void registerStart(CUserSocket client, byte[] data, int offset, int length) { }
    public static void registerByte(CUserSocket client, int value, byte[] data, int offset, int length) { }
    public static void registerCommit(CUserSocket client, byte[] data, int offset, int length) { }

    public static boolean handleLinkCommand(User pc, String message) {
        final String prefix = ".psslink";
        if (message == null || !message.regionMatches(true, 0, prefix, 0, prefix.length())
                || message.length() > prefix.length() && !Character.isWhitespace(message.charAt(prefix.length()))) return false;
        if (pc != null && player(pc.getNetConnection()) == pc)
            SC_SystemMessage.send(pc, "PSS는 현재 게임 연결을 사용합니다. 설정서를 사용하세요.");
        return true;
    }

    public static boolean open(User pc) {
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        if (pc == null || player(client) != pc) return false;
        final boolean queued = SC_PssNativeWindow.send(client, pc);
        if (!queued) {
            LOG.warning("[PSS-INBAND] window command rejected player=" + pc.getId());
            if (player(client) == pc)
                SC_SystemMessage.send(pc, "PSS 게임 연결로 설정창 요청을 전송하지 못했습니다.");
        }
        return queued;
    }

    public static boolean tryOpenItem(CUserSocket client, User pc, CItem item) {
        if (item == null || item.getItem() == null || item.getItem().getItemId() != ITEM_ID) return false;
        if (pc == null || player(client) != pc || pc.getNetConnection() != client
                || pc.getInventory().GetByServerID(item.getId()) != item || item.getCount() <= 0) return true;
        open(pc);
        return true;
    }

    public static boolean startIndependent() {
        return true;
    }

    public static void stopIndependent() { }

    public static final class Session implements PssWindowTransport.Owner, AutoCloseable {
        private final CUserSocket client;

        public Session(CUserSocket client) { this.client = client; }

        @Override public boolean valid() { return false; }
        @Override public String remoteIp() { return client.getIp(); }
        @Override public boolean attach(PssWindowTransport.Token token, PssWindowTransport.Peer attached) { return false; }
        @Override public void detach(PssWindowTransport.Peer detached) { }
        @Override public void close() { }
    }
}
