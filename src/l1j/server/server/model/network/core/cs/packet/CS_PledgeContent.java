// 혈맹 공지와 혈맹원 메모를 수정한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_Pledge;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class CS_PledgeContent {

    private static final int ANNOUNCEMENT = 15;
    private static final int MEMBER_MEMO = 16;

    private CS_PledgeContent() {
    }

    public static void handle(
            CUserSocket client,
            int data,
            String content) {

        if (client == null) {
            return;
        }

        try {

            final User pc =
                    client.getActiveChar();

            if (pc == null) {
                return;
            }

            final int clanId =
                    pc.getClanid();

            if (clanId == 0) {
                return;
            }

            switch (data) {

            case ANNOUNCEMENT: {

                final ClanTable clanTable =
                        ClanTable.getInstance();

                final CPledge clan =
                        clanTable.getTemplate(
                                clanId);

                if (clan == null) {

                    SC_SystemMessage.send(pc, "존재하지 않는 혈맹입니다.");

                    return;
                }

                clan.setAnnouncement(
                        content);

                clanTable.updateClan(
                        clan);

                SC_PacketBox.send(pc,
                                SC_PacketBox.HTML_PLEDGE_REALEASE_ANNOUNCE,
                                content);

                return;
            }

            case MEMBER_MEMO: {

                final CPledge clan =
                        CWorld
                                .getInstance()
                                .getClan(clanId);

                if (clan == null) {

                    SC_SystemMessage.send(pc, "존재하지 않는 혈맹입니다.");

                    return;
                }

                final String name =
                        pc.getName();

                if (clan.GetDbMember(pc.getId()) == null) return;

                pc.setClanMemberNotes(content);
                clan.invalidateRosterDetails();

                SC_Pledge.sendWriteNotes(pc, name, content);

                try {

                    pc.save();

                } catch (Exception e) {

                    e.printStackTrace();
                }

                return;
            }

            default:
                return;
            }

        } catch (Exception e) {

            e.printStackTrace();
        }
    }
}
