package l1j.server.server.model.item.function;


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

/** ProtectivePotionEffects: original item effect implementation, without changing use order. */
final class ProtectivePotionEffects {
    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(ProtectivePotionEffects.class.getName());
    private ProtectivePotionEffects() {}

	private static int breathDuration(int itemId, int remaining) {
		final int time = PotionEffects.GetAbnormalTime(STATUS_UNDERWATER_BREATH, itemId);
		if (time <= 0 || itemId == 210115) return time;
		// Ordinary doses stack up to one hour. Concentrate is a two-hour refresh.
		return Math.min(3600, Math.max(0, remaining) + time);
	}

	static boolean canUseBreath(User pc, int itemId) {
		final int remaining = pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH);
		final int time = breathDuration(itemId, remaining);
		return time > 0 && (time > remaining || pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER));
	}

	public static void useBlessOfEva(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) { // 디케이포션 상태
			sendMessage(pc, 698); // \f1마력에 의해 아무것도 마실 수가
			// 없습니다.
			return;
		}

		final int time = breathDuration(item_id, pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH));
		if (time <= 0) return;
		cancelAbsoluteBarrier(pc);
		pc.setSkillEffect(STATUS_UNDERWATER_BREATH, time * 1000);
		final int remaining = pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH);
		sendBreathIcon(pc, pc.getId(), pc.getEquipment().evaIconDuration(remaining));
		sendSound(pc, pc.getId(), 190);
		broadcastSound(pc, pc.getId(), 190);
	}

	public static void useBlindPotion(User pc) {
		if (pc.hasSkillEffect(DECAY_POTION)) {
			sendMessage(pc, 698); // \f1마력에 의해 아무것도 마실 수가
			// 없습니다.
			return;
		}

		// 아브소르트바리아의 해제
		cancelAbsoluteBarrier(pc);
		boolean before_floatingEye = pc.isFloatingEye();
		int time = 480;
		if (pc.hasSkillEffect(CURSE_BLIND)) {
			pc.killSkillEffectTimer(CURSE_BLIND);
		} else if (pc.hasSkillEffect(DARKNESS)) {
			pc.killSkillEffectTimer(DARKNESS);
		} else if (pc.hasSkillEffect(LINDBIOR_SPIRIT_EFFECT)) {
			pc.killSkillEffectTimer(LINDBIOR_SPIRIT_EFFECT);
		}	
		if (pc.hasSkillEffect(STATUS_FLOATING_EYE)) {
			sendBlind(pc, 2);
		} else {
			sendBlind(pc, 1);
		}
		pc.setSkillEffect(CURSE_BLIND, time * 1000);
		if (!before_floatingEye && pc.hasSkillEffect(CSkillId.STATUS_FLOATING_EYE)) {
			try {
                pc.showFloatingEyeToInvis();
            } catch (RuntimeException failure) {
                noticeFailure("floating-eye reveal", failure);
            }
		}
	}

    private static void noticeFailure(String packet, RuntimeException failure) {
        LOG.log(java.util.logging.Level.WARNING, "Protection potion " + packet + " delivery failed", failure);
    }
    private static void sendMessage(User pc, int message) {
        try { SC_ServerMessage.send(pc, message); }
        catch (RuntimeException e) { noticeFailure("message", e); }
    }
    private static void sendBreathIcon(User pc, int id, int time) {
        try { SC_SkillIconBlessOfEva.send(pc, id, time); }
        catch (RuntimeException e) { noticeFailure("breath icon", e); }
    }
    private static void sendSound(User pc, int id, int sound) {
        try { SC_SkillSound.send(pc, id, sound); }
        catch (RuntimeException e) { noticeFailure("sound", e); }
    }
    private static void broadcastSound(User pc, int id, int sound) {
        try { SC_SkillSound.broadcast(pc, id, sound); }
        catch (RuntimeException e) { noticeFailure("sound broadcast", e); }
    }
    private static void sendBlind(User pc, int mode) {
        try { SC_CurseBlind.send(pc, mode); }
        catch (RuntimeException e) { noticeFailure("blind", e); }
    }
}
