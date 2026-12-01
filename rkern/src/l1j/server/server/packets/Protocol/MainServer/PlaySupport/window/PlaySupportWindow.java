package l1j.server.server.packets.Protocol.MainServer.PlaySupport.window;

import java.util.logging.Logger;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PssNativeWindow;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Restore the 2019 PSS settings window over the authenticated game session. */
public final class PlaySupportWindow {
    public static final int ITEM_ID = 900000901;
    public static final String ITEM_NAME = "Play Supporter";
    public static final int REGISTER_START = 0x7DF0, REGISTER_COMMIT = 0x7DF1, REGISTER_BYTE = 0x7E00;
    private static final Logger LOG = Logger.getLogger(PlaySupportWindow.class.getName());

    private PlaySupportWindow() { }

    private static L1PcInstance player(CUserSocket client) {
        return client != null && client.ownsReadyGameSession() ? client.getActiveChar() : null;
    }

    // Retain the old inbound signatures so legacy helper packets are consumed
    // without allocating a companion session, token, listener or worker.
    public static void registerStart(CUserSocket client, byte[] data, int offset, int length) { }
    public static void registerByte(CUserSocket client, int value, byte[] data, int offset, int length) { }
    public static void registerCommit(CUserSocket client, byte[] data, int offset, int length) { }

    public static boolean handleLinkCommand(L1PcInstance pc, String message) {
        final String prefix = ".psslink";
        if (message == null || !message.regionMatches(true, 0, prefix, 0, prefix.length())
                || message.length() > prefix.length() && !Character.isWhitespace(message.charAt(prefix.length()))) return false;
        if (pc != null && player(pc.getNetConnection()) == pc)
            SC_SystemMessage.send(pc, "PSS는 현재 게임 연결을 사용합니다. 설정서를 사용하세요.");
        return true;
    }

    public static boolean open(L1PcInstance pc) {
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        if (pc == null || player(client) != pc) return false;
        final boolean queued = SC_PssNativeWindow.send(client, pc);
        if (queued) {
            LOG.info("[PSS-INBAND] window command queued player=" + pc.getId());
        } else {
            LOG.warning("[PSS-INBAND] window command rejected player=" + pc.getId());
            if (player(client) == pc)
                SC_SystemMessage.send(pc, "PSS 게임 연결로 설정창 요청을 전송하지 못했습니다.");
        }
        return queued;
    }

    /** The settings item is read-only: never consume it or start automation. */
    public static boolean tryOpenItem(CUserSocket client, L1PcInstance pc, L1ItemInstance item) {
        if (item == null || item.getItem() == null || item.getItem().getItemId() != ITEM_ID) return false;
        if (pc == null || player(client) != pc || pc.getNetConnection() != client
                || pc.getInventory().GetByServerID(item.getId()) != item || item.getCount() <= 0) return true;
        open(pc);
        return true;
    }

    /** Compatibility with current server lifecycle: no auxiliary port is bound. */
    public static boolean startIndependent() {
        LOG.info("[PSS-INBAND] settings window uses the existing game connection");
        return true;
    }

    public static void stopIndependent() { }

    /** Legacy socket accessor compatibility; no sidecar state is ever admitted. */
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
