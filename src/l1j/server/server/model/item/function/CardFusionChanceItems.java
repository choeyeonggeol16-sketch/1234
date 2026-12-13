// 변신 카드 합성 확률을 높이는 물약의 중복 사용을 제한한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class CardFusionChanceItems {
    private static final Logger LOG = Logger.getLogger(CardFusionChanceItems.class.getName());
    private CardFusionChanceItems() {}

    private static void notifyApplied(User pc, String message) {
        try {
            SC_SystemMessage.send(pc, message);
        } catch (RuntimeException packetFailure) {
            LOG.log(Level.WARNING, "Card fusion potion committed; system message failed: " + pc.getId(),
                    packetFailure);
        }
        try {
            SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, message);
        } catch (RuntimeException packetFailure) {
            LOG.log(Level.WARNING, "Card fusion potion committed; packet box failed: " + pc.getId(),
                    packetFailure);
        }
    }

    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 5200101:{
			if(pc.영웅합성확률증가) {
				SC_SystemMessage.send(pc, "이미 확률포션이 적용중입니다.");
				return;
			}

			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.영웅합성확률증가 = true;
				notifyApplied(pc, "영웅카드 합성확률이 증가합니다!");
			});
		}
		break;

		case 5200102:{
			if(pc.전설합성확률증가) {
				SC_SystemMessage.send(pc, "이미 확률포션이 적용중입니다.");
				return;
			}

			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.전설합성확률증가 = true;
				notifyApplied(pc, "전설카드 합성확률이 증가합니다!");
			});
		}
		break;

		case 5200103:{
			if(pc.신화합성확률증가) {
				SC_SystemMessage.send(pc, "이미 확률포션이 적용중입니다.");
				return;
			}

			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.신화합성확률증가 = true;
				notifyApplied(pc, "신화카드 합성확률이 증가합니다!");
			});
		}
		break;

        }
    }
}
