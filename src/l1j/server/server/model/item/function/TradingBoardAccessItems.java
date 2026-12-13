// 거래 게시판 이용 수칙을 안내하고 접근을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.world.community.CCommunity;

final class TradingBoardAccessItems {
    private TradingBoardAccessItems() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 3000195: {
		    SC_SkillSound.send(pc, pc.getId(), 21178);

		    final CNPC boardNpc =
		            CWorld.getInstance()
		                    .findNpcByNpcId(4200015);

		    if (boardNpc != null) {
		        CCommunity.RequestBBSOpenRemote(pc, boardNpc);
		    }

		    break;
		}

		case 474750: {
		    SC_SkillSound.send(pc, pc.getId(), 21178);

		    SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "거래 전, 공지사항의 '거래 게시판 이용 수칙'을 반드시 정독해주시기 바랍니다.");

		    final CNPC boardNpc =
		            CWorld.getInstance()
		                    .findNpcByNpcId(4200022);

		    if (boardNpc != null) {
		        CCommunity.RequestBBSOpenRemote(pc, boardNpc);
		    }

		    break;
		}

		case 474751: {
		    final CNPC boardNpc =
		            CWorld.getInstance()
		                    .findNpcByNpcId(4200015);

		    if (boardNpc != null) {
		        CCommunity.RequestBBSOpenRemote(pc, boardNpc);
		    }

		    break;
		}

        }
    }
}
