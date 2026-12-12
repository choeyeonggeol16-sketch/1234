package l1j.server.server.model.item.function;


import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;

import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import static l1j.server.server.model.character.skill.CSkillId.CURSE_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.DANCING_BLADES;
import static l1j.server.server.model.character.skill.CSkillId.DARKNESS;
import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.EXP_POTION;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_WAVE;
import static l1j.server.server.model.character.skill.CSkillId.GREATER_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.HASTE;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WALK;
import static l1j.server.server.model.character.skill.CSkillId.HURRICANE;
import static l1j.server.server.model.character.skill.CSkillId.LINDBIOR_SPIRIT_EFFECT;
import static l1j.server.server.model.character.skill.CSkillId.MOVING_ACCELERATION;
import static l1j.server.server.model.character.skill.CSkillId.SAND_STORM;
import static l1j.server.server.model.character.skill.CSkillId.SLOW;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL3;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL4;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL5;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL6;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_ELFBRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FLOATING_EYE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FRUIT;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_UNDERWATER_BREATH;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_WISDOM_POTION;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;


import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;

import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWisdomPotion;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconBlessOfEva;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.model.network.core.sc.packet.SC_CurseBlind;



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

/** ExperiencePotionEffects: original item effect implementation, without changing use order. */
final class ExperiencePotionEffects {
    private ExperiencePotionEffects() {}

	public static void UseExpPotion1(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) { // 디케이포션 상태
			SC_ServerMessage.send(pc, 698, "");
			return;
		}
		cancelAbsoluteBarrier(pc);

		int time = 1800;

		pc.setSkillEffect(CSkillId.EXP_BUFF, time * 1000);
		long s = SC_SkillSound.pack(pc.getId(), 10049);
		SC_SkillSound.sendPacked(pc, s);
		SC_SkillSound.broadcastPacked(pc, s);
		long hasad = pc.getAccount().getBlessOfAin();
		if (hasad < 10000) {
			SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.EXP_BUFF + 1, 5087, true); // 세이프티존
		} else{
			SC_InventoryIcon.icoNew(pc, CSkillId.EXP_BUFF, 5087, time, true); // 사냥터
		}
		SC_ServerMessage.send(pc, 5087);
	}

	public static void UseExpPotion(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) { // 디케이포션 상태
			SC_ServerMessage.send(pc, 698, "");
			// 마력에 의해 아무것도 마실 수가 없습니다.
			return;
		}
		cancelAbsoluteBarrier(pc);

		if (item_id != 210094 && item_id != 30105 && item_id != 3000456)
			return;
		int time = 1800;

		pc.setSkillEffect(CSkillId.EXP_POTION, time * 1000);
		long s = SC_SkillSound.pack(pc.getId(), 11308);
		SC_SkillSound.sendPacked(pc, s);
		SC_SkillSound.broadcastPacked(pc, s);
		if (AreaBasedRule.isRawSafetyTile(pc))
			SC_InventoryIcon.iconNewUnLimit(pc, EXP_POTION + 1, 4973, true); // 세이프티존
		else
			SC_InventoryIcon.icoNew(pc, EXP_POTION, 4973, time, true); // 사냥터
		SC_ServerMessage.send(pc, 1313);
	}
}
