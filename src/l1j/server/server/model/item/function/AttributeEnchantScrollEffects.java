package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.EquipmentItemActions.is_legend_weapon;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
/** AttributeEnchantScrollEffects: original item effect implementation, without changing use order. */
final class AttributeEnchantScrollEffects {
    private AttributeEnchantScrollEffects() {}
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;

	static void AttrEnchant(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance weapon,
			CEnchantOptionDB options) {
		if (!isOwnedScrollTarget(pc, scroll, weapon) || scroll.isEquipped()
				|| weapon.isEquipped() || weapon.getItem().getType2() != 1) return;
		final int scrollId = scroll.getItemId();
		final int base;
		switch (scrollId) {
		case 210067: base = 0; break;  // fire
		case 210066: base = 5; break;  // water
		case 210064: base = 10; break; // wind
		case 210065: base = 15; break; // earth
		default: return;
		}
		final int attr = weapon.getAttrEnchantLevel();
		if (attr < 0 || attr > 20 || (attr != 0 && (attr <= base || attr > base + 5))) {
			SC_ServerMessage.send(pc, 1294);
			return;
		}
		final int grade = attr == 0 ? 0 : attr - base;
		if (grade >= 5) {
			pc.sendPackets("더 이상 강화할 수 없습니다.");
			return;
		}
		if ((grade == 3 && weapon.getEnchantLevel() < 9
				|| grade == 4 && weapon.getEnchantLevel() < 10)
				&& !is_legend_weapon(weapon.getItemId())) {
			SC_ServerMessage.send(pc, 79);
			return;
		}
		final int outcome = options.roll(CEnchantOptionDB.Kind.ATTRIBUTE, scrollId, weapon.getItemId(),
				weapon.getItem().get_safeenchant(), grade);
		if (outcome != 1 && outcome != CEnchantOptionDB.KEEP) {
			SC_ServerMessage.send(pc, 79);
			return;
		}
		final boolean success = outcome == 1;
		final int next = base + grade + 1;
		final String weaponName = weapon.getLogName();
		try (var tx = ItemReceiptOperations.beginEnchantReceipt(pc, scroll, weapon)) {
			if (!tx.debit(scroll, 1)) return;
			if (success) tx.change(weapon, image -> image.setAttrEnchantLevel(next));
			tx.onFailure(() -> SC_SystemMessage.send(pc, "속성 강화 주문서 저장에 실패했습니다."));
			CDB.RequestUseItem(pc, tx, () -> {
                ItemActionCompletion.finishCommittedConsumable(pc, scroll);
                try { SC_ServerMessage.send(pc, success ? 1410 : 1411, weaponName); }
                catch (RuntimeException noticeFailure) {
                    ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                            "Committed attribute-enchant result notice failed", noticeFailure);
                }
			});
		} catch (RuntimeException failure) {
			ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
					"Attribute enchant prepare failed: " + pc.getId() + " / " + scrollId, failure);
			SC_SystemMessage.send(pc, "속성 강화 주문서를 처리하지 못했습니다.");
		}
	}
}
