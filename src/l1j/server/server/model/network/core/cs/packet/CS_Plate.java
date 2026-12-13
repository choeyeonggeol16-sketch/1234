// 표지판을 선택하면 연결된 동작을 실행한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CAuctionBoard;
import l1j.server.server.model.Instance.CBoard;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;

public final class CS_Plate {

    private static final int NEW_BOARD_NPC_ID =
            7310127;

    private CS_Plate() {
    }

    public static void handle(
            CUserSocket client,
            int objectId) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null) {
            return;
        }

        final CWorldObject object =
                CWorld
                        .getInstance()
                        .findObject(objectId);

        if (!(object instanceof CBoard)
                && !(object instanceof CAuctionBoard)) {

            return;
        }

        if (object instanceof CNPC) {

            final CNPC npc =
                    (CNPC) object;

            if (npc.getNpcTemplate().get_npcId()
                    == NEW_BOARD_NPC_ID) {

                final CNpcTalkData talking =
                        NPCTalkDataTable
                                .getInstance()
                                .getTemplate(
                                        NEW_BOARD_NPC_ID);

                SC_NPCTalkReturn.send(pc, talking, objectId, 1);

                return;
            }
        }

        object.onAction(pc);
    }
}
