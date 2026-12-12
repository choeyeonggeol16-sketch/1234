package l1j.server.server.model.item.function;

import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.shared.GameRandom;



import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import static l1j.server.server.model.character.skill.CSkillId.SHAPE_CHANGE;

import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;

import l1j.server.server.model.rank.loader.RankUserLoader;


import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.CSkillData;




import static l1j.server.server.model.item.function.EnchantmentItems.*;
import static l1j.server.server.model.item.function.PotionEffects.*;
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

import static l1j.server.server.model.item.function.TransformationItems.usePolyScroll;
/** Original polyAction item use implementation. */
final class TargetPolymorphEffects {
    private TargetPolymorphEffects() {}
    // Fixed maple-wand transformation pool; the RNG call sequence is unchanged.
    private static final int[] POLYMORPH_IDS = { 29, 979, 1037, 1039, 3860, 3861, 3862, 3863, 3864, 3865, 3904, 3906, 95, 146, 2374, 2376,
				2377, 2378, 3866, 3867, 3868, 3869, 3870, 3871, 3872, 3873, 3874, 3875, 3876, 3882, 3883, 3884, 3885,
				11358, 11396, 11397, 12225, 12226, 11399, 11398, 12227 };

	public static void polyAction(User attacker, CCreature cha, int itemId, String s) {
		boolean isSameClan = false;
		if (cha instanceof User) {
			User pc = (User) cha;
			if (pc.getClanid() != 0 && attacker.getClanid() == pc.getClanid()) {
				isSameClan = true;
			}

			if (attacker.getId() != pc.getId() && pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
				// 대상이 변신 지배 반지로 변신했을경우
				SC_SkillSound.send(pc, pc.getId(), 15846);
				SC_SkillSound.broadcast(pc, pc.getId(), 15846);
				SC_ServerMessage.send(attacker, 280);
				return;
			}
		}
		if (cha instanceof CMonster) {
			return;
		}
		if (attacker.getId() != cha.getId() && !isSameClan) {
			int probability = 3 * (attacker.getLevel() - cha.getLevel()) - cha.GetMDefendBySkill();
			int rnd = GameRandom.nextInt(100) + 1;
			if (rnd > probability) {
				SC_ServerMessage.send(attacker, 280);
				return;
			}
		}
		int pid = GameRandom.nextInt(POLYMORPH_IDS.length);
		int polyId = POLYMORPH_IDS[pid];

		if (cha instanceof User) {
			User pc = (User) cha;
			if (pc.getInventory().IsEquippedByClassID(20281) || pc.isPolyRingMaster()) {
				if (usePolyScroll(pc, itemId, s)) {
				} else {
					SC_ServerMessage.send(pc, 181);
				}
			} else {
				CSkillData skillTemp = CSkillDB.getInstance().getTemplate(SHAPE_CHANGE);
                boolean applied = pc.Transform(polyId, skillTemp.getBuffDuration(), TransformType.ITEM_MAGIC, false);
                if (applied && attacker.getId() != pc.getId()) {
					SC_ServerMessage.send(pc, 241, attacker.getName()); // 누구가
					// 당신을
					// 변신시켰습니다.
				}
			}
		} else if (cha instanceof CMonster) {
			CMonster mob = (CMonster) cha;
			if (mob.getLevel() < 50) {
				int npcId = mob.getNpcTemplate().get_npcId();
				if (npcId != 45338 && npcId != 45370 && npcId != 45456 && npcId != 45464 && npcId != 45473
						&& npcId != 45488 && npcId != 45497 && npcId != 45516 && npcId != 45529 && npcId != 45458) {
					CSkillData skillTemp = CSkillDB.getInstance().getTemplate(SHAPE_CHANGE);
					mob.Transform(polyId, skillTemp.getBuffDuration(), TransformType.ITEM_MAGIC, false);
				}
			}
		}
	}
}
