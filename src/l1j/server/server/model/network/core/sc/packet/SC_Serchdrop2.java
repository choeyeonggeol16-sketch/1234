// 검색한 몬스터가 떨어뜨리는 아이템 목록을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Account;
import l1j.server.server.Opcodes;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.templates.CNPCClassConst.DropDefinition;

public final class SC_Serchdrop2 {

	private static final Logger _log = Logger.getLogger(SC_Serchdrop2.class.getName());

    private SC_Serchdrop2() {}

    private static String loadDescription(int npcid) {
        final CNPCClassConst npc = CObjectDB.GetNPC(npcid);
        final String npcName = npc != null && npc.get_name() != null ? npc.get_name() : "알 수 없음";
        final DropDefinition definition = npc == null
                ? CObjectDB.GetNPCDropDefinition(npcid) : npc.GetDropDefinition();
        final StringBuilder sb = new StringBuilder(256);
        sb.append("\r검색할 몹 : ").append(npcName).append("\n\n\r****** 드랍하는아이템 ******\n\n\r");
        for (int i = 0; i < 15; i++) {
            if (i < definition.GetDisplayItemCount()) {
                final CItemConstInfo item = CObjectDB.GetItem(definition.GetDisplayItemClassId(i));
                sb.append(item != null && item.getName() != null ? item.getName() : "알수없는아이템");
            }
            sb.append(" |\n ");
        }
        return sb.toString();
    }

    public static boolean send(User receiver, int npcid) {
        if (receiver == null) return false;
        final CUserSocket client = receiver.getNetConnection();
        if (client == null || !client.isConnected() || !client.isClientConnected()) return false;
        final Account account = client.getAccount();
        if (account == null || client.getActiveChar() != receiver) return false;
        final int stamp = receiver.getSessionStamp();
        try {
            final String description = loadDescription(npcid);
            if (!client.isConnected() || !client.isClientConnected()
                    || client.getAccount() != account || client.getActiveChar() != receiver
                    || receiver.getNetConnection() != client || receiver.getSessionStamp() != stamp)
                return false;
            return sendPrepared(client, client, description);
        } catch (RuntimeException e) {
            _log.log(Level.WARNING, "SC_Serchdrop2 template lookup failed", e);
            return false;
        }
    }

    private static int bytesOf(String s) {
        return (s == null ? 0 : s.getBytes(Charset.forName("MS949")).length) + 1;
    }

    private static boolean sendPrepared(CUserSocket client, CUserSocket conn, String description) {
        final long size = 2L + 1L + 4L + bytesOf("메티스")
                + bytesOf("드랍리스트") + bytesOf("") + bytesOf(description);
        if (size > Integer.MAX_VALUE) return false;
        final CIOFrame frame = conn.beginDirectFrame((int) size);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BOARD_READ);
            buffer.writeD(0);
            buffer.writeS("메티스");
            buffer.writeS("드랍리스트");
            buffer.writeS("");
            buffer.writeS(description);
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }
    }
}
