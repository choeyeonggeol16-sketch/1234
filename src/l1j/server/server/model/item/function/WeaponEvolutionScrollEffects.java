// 봉인과 강화 단계를 확인하고 진화 주문서로 무기를 진화시킨다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableTwoInput;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class WeaponEvolutionScrollEffects {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private WeaponEvolutionScrollEffects() {}

    static void 집행진화주문서(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
		if (scroll == null || target == null || scroll == target
				|| pc.getInventory().GetByServerID(scroll.getId()) != scroll
				|| pc.getInventory().GetByServerID(target.getId()) != target) return;
		if (target.getBless() >= 128) {
			pc.sendPackets("봉인된 아이템에는 사용할 수 없습니다.");
			return;
		}
		if (target.isEquipped()) {
			SC_ServerMessage.send(pc, 4302);
			return;
		}
		final int minimumLevel = options.setting("qqq");
		if (target.getEnchantLevel() < minimumLevel) {
			pc.sendPackets("+" + minimumLevel + "이하 인첸트는 진화 불가 합니다.");
			return;
		}

		final int rewardId;
		switch (target.getItemId()) {
		case 61: rewardId = 14061; break;
		case 12: rewardId = 14012; break;
		case 134: rewardId = 14134; break;
		case 86: rewardId = 14086; break;
		case 202011: rewardId = 2202011; break;
		case 202012: rewardId = 2202012; break;
		case 202013: rewardId = 2202013; break;
		case 202014: rewardId = 2202014; break;
		default: rewardId = 0; break;
		}
		final String name = target.getLogName();
		if (rewardId != 0) {
			UseDurableTwoInput(pc, scroll, target, rewardId, () -> {
                ItemActionCompletion.finishCommittedConsumable(pc, scroll);
                try {
                    pc.sendPackets(name + "\\aL이 진화에 성공 하였습니다.");
                } catch (RuntimeException notificationFailure) {
                    ITEM_USE2_LOG.log(Level.WARNING,
                            "Weapon evolution success notification failed after commit", notificationFailure);
                }
                try {
                    SC_SkillSound.send(pc, pc.getId(), 8857);
                } catch (RuntimeException notificationFailure) {
                    ITEM_USE2_LOG.log(Level.WARNING,
                            "Weapon evolution success sound failed after commit", notificationFailure);
                }
            });
			return;
		}

		try (CInventoryTransaction tx =
				CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
						CacheD.accountOrderKey("item-use:", pc.getId()))) {
			if (!tx.debit(scroll, 1)) return;
			tx.onFailure(() -> SC_SystemMessage.send(pc, "진화 주문서 소모를 저장하지 못했습니다."));
			CDB.RequestUseItem(pc, tx, () -> {
                ItemActionCompletion.finishCommittedConsumable(pc, scroll);
                try {
                    pc.sendPackets(name + "\\fH을 진화에 실패 하였습니다.");
                } catch (RuntimeException notificationFailure) {
                    ITEM_USE2_LOG.log(Level.WARNING,
                            "Weapon evolution failure notification failed after commit", notificationFailure);
                }
            });
		} catch (RuntimeException failure) {
			ITEM_USE2_LOG.log(Level.WARNING,
					"Item evolution failure prepare failed: " + pc.getId(), failure);
			SC_SystemMessage.send(pc, "진화 주문서를 처리하지 못했습니다.");
		}
	}
}
