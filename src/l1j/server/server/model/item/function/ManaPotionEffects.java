package l1j.server.server.model.item.function;



import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_WISDOM_POTION;

import l1j.server.server.model.Instance.User;




import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWisdomPotion;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;



import static l1j.server.server.model.item.function.EnchantmentItems.*;
import static l1j.server.server.model.item.function.TransformationItems.*;
import static l1j.server.server.model.item.function.SpellBookItems.*;
import static l1j.server.server.model.item.function.TowerTeleportAmulets.*;
import static l1j.server.server.model.item.function.FurniturePlacementItems.*;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.*;
import static l1j.server.server.model.item.function.WandInspectionItems.*;
import static l1j.server.server.model.item.function.CombatSkillItemEffects.*;
import static l1j.server.server.model.item.function.DogFightEnhancementItems.*;
import static l1j.server.server.model.item.function.NpcWandAndSpawnItems.*;
import static l1j.server.server.model.item.function.WarriorSkillBookItems.*;
import static l1j.server.server.model.item.function.PcRoomPassTransactions.*;
import static l1j.server.server.model.item.function.CashBuffTransactions.*;
import static l1j.server.server.model.item.function.EquipmentItemActions.*;
import static l1j.server.server.model.item.function.ChargedRewardBoxItems.*;
import static l1j.server.server.model.item.function.DurabilityRepairItems.*;
import static l1j.server.server.model.item.function.ItemReceiptOperations.*;
import static l1j.server.server.model.item.function.EnchantedBagTransactions.*;
import static l1j.server.server.model.item.function.LawfulPotionTransactions.*;
import static l1j.server.server.model.item.function.InventorySlotExpansionItems.*;
import static l1j.server.server.model.item.function.ReceiptCraftingItems.*;
import static l1j.server.server.model.item.function.RevivalScrollCraftingItems.*;
import static l1j.server.server.model.item.function.TowerCharmCraftingItems.*;
import static l1j.server.server.model.item.function.ImmuneBladeSkillItems.*;
import static l1j.server.server.model.item.function.BossSummonWandItems.*;
import static l1j.server.server.model.item.function.PetVoucherTransactions.*;
import static l1j.server.server.model.item.function.ElixirStatTransactions.*;
import static l1j.server.server.model.item.function.CombatAbilityItems.*;
import static l1j.server.server.model.item.function.DollEffectItems.*;

import static l1j.server.server.model.item.function.CreatureItemActions.*;

/** ManaPotionEffects: original item effect implementation, without changing use order. */
final class ManaPotionEffects {
    private static final PotionNotifications NOTICE = new PotionNotifications(ManaPotionEffects.class, "Mana");
    private ManaPotionEffects() {}

	public static void useBluePotion(User pc, int itemId) {
		if (pc.hasSkillEffect(DECAY_POTION)) {// 디케이 포션
			NOTICE.sendMessage(pc, 698);
			return;
		}
		int time = 0;
		switch (itemId) {
		case 30083:
		case 40015:
		case 40736:
			time = 600;
			break;
		case 140015:
			time = 700;
			break;
		case 41142:
			time = 300;
			break;
		case 210114:
			time = 1800;
			break;
		default:
			return; // An unknown item must not create a permanent (zero-time) buff.
		}
		cancelAbsoluteBarrier(pc); // 앱솔루트 해제
		// The two blue-potion variants are mutually exclusive.
		// Remove the previous timer before publishing the replacement icon.
		if (pc.hasSkillEffect(STATUS_BLUE_POTION)) pc.removeSkillEffect(STATUS_BLUE_POTION);
		if (pc.hasSkillEffect(STATUS_BLUE_POTION2)) pc.removeSkillEffect(STATUS_BLUE_POTION2);
		sendBlueIcon(pc, 34, time, true);
		NOTICE.sendSound(pc, pc.getId(), 190);
		NOTICE.broadcastSound(pc, pc.getId(), 190);
		if (itemId == 41142) {
			pc.setSkillEffect(STATUS_BLUE_POTION2, time * 1000);
		} else {
			pc.setSkillEffect(STATUS_BLUE_POTION, time * 1000);
		}
		NOTICE.sendMessage(pc, 1007);// MP 회복 속도가 빨라집니다.
	}

	public static void useWisdomPotion(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) { // 디케이포션 상태
			NOTICE.sendMessage(pc, 698); // \f1마력에 의해 아무것도 마실 수가
			// 없습니다.
			return;
		}
		final int time = PotionEffects.GetAbnormalTime(STATUS_WISDOM_POTION, item_id);
		if (time <= 0) return;

		// Only a recognized potion may cancel an existing barrier.
		cancelAbsoluteBarrier(pc);
		// Idempotent refresh; do not mutate the item's base stats directly.
		pc.applySkillModifierFromOwner(STATUS_WISDOM_POTION, 0);
		pc.setSkillEffect(STATUS_WISDOM_POTION, time * 1000);
		sendWisdomIcon(pc, pc.getSkillEffectTimeSec(STATUS_WISDOM_POTION));
		NOTICE.sendSound(pc, pc.getId(), 750);
		NOTICE.broadcastSound(pc, pc.getId(), 750);

	}

    private static void sendBlueIcon(User pc, int icon, int time, boolean flag) {
        try { SC_SkillIconGFX.send(pc, icon, time, flag); }
        catch (RuntimeException e) { NOTICE.noticeFailure("blue icon", e); }
    }
    private static void sendWisdomIcon(User pc, int time) {
        try { SC_SkillIconWisdomPotion.send(pc, time); }
        catch (RuntimeException e) { NOTICE.noticeFailure("wisdom icon", e); }
    }
}
