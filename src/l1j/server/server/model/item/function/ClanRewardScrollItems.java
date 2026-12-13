// 혈맹 가입 여부를 확인하고 주문서로 혈맹 포인트를 지급한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;

final class ClanRewardScrollItems {
    private ClanRewardScrollItems() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 145001:

			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);

			break;

		case 145002:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145003:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145004:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145005:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145006:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145007:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145008:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145009:
			ClanBuffScrollTransactions.useClanBuff(pc, itemInstance);
			break;

		case 145010: {
			final CPledge pointsClan = pc.getClan();
			if (pointsClan == null || pc.getClanid() == 0) {
				pc.sendPackets("혈맹에 가입되어 있지않아 사용할 수 없습니다.");
				return;
			}
			final int pointRange = Config.혈맹포인트최대 - Config.혈맹포인트최소;
			if (pointRange <= 0) {
				pc.sendPackets("혈맹포인트 상자 설정 오류입니다.");
				return;
			}
			final int points = GameRandom.nextInt(pointRange) + Config.혈맹포인트최소;
			if (points <= 0) return;
			try (CInventoryTransaction tx =
					CInventoryTransaction.begin(pc,
						CacheD.accountOrderKey("item-use:", pc.getId()))) {
				if (!tx.debit(itemInstance, 1)) return;
				ClanTable.stageWarPointDelta(tx, pointsClan, points);
				tx.onFailure(() -> pc.sendPackets("혈맹포인트 상자 사용을 저장하지 못했습니다. 아이템을 확인해 주세요."));
                tx.commit(() -> {
                    try {
                        pointsClan.addWarPointCommitted(points);
                        try (var shared = new CAsyncSendConstBuffer(
                                SC_PacketBox.nativeGreenWriter("\\fH" + pc.getName()
                                        + "\\f2님이 혈맹포인트상자에서 \\fH[" + points + "]\\f2 포인트를 획득하였습니다."),
                                Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                            try (var systemShared = new CAsyncSendConstBuffer(
                                    SC_SystemMessage.nativeWriter("\\fH" + pc.getName()
                                            + "\\f2님이 혈맹포인트상자에서 \\fH[" + points + "]\\f2 포인트를 획득하였습니다."),
                                    Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                                for (User member : pointsClan.getOnlineClanMember()) {
                                    try {
                                        CSharedBroadcast.sendRecipient(shared, member);
                                        CSharedBroadcast.sendRecipient(systemShared, member);
                                    } catch (RuntimeException outputFailure) {
                                        Logger.getLogger(ClanRewardScrollItems.class.getName())
                                                .log(Level.WARNING,
                                                        "Committed clan point notice failed: " + pc.getId(), outputFailure);
                                    }
                                }
                            }
                        } catch (RuntimeException outputFailure) {
                            Logger.getLogger(ClanRewardScrollItems.class.getName())
                                    .log(Level.WARNING,
                                            "Committed clan point broadcast failed: " + pc.getId(), outputFailure);
                        }
                    } finally {
                        ItemActionCompletion.finishCommittedConsumable(pc, itemInstance);
                    }
                });
			} catch (RuntimeException failure) {
				pc.sendPackets("혈맹포인트 상자 사용에 실패했습니다. 아이템을 확인해 주세요.");
			}
			break;
		}

        }
    }
}
