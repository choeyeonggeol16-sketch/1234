package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.character.transform.CTransformDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public enum SkillUsabilityPolicy {

	INSTANCE;

	public boolean checkUsabilityByType(CSkillUse su, int type) {
		if (su != null && su.hdUser() instanceof User pc) {
			final int skillId = su.hdSkillId();
			if (CSkillId.isRetiredPlayerActiveSkill(skillId)) return false;
			if ((skillId == CSkillId.EMPIRE || skillId == CSkillId.BLOW_ATTACK)
					&& !pc.getEquipment().hasAppliedArmor(7)) {
				if (type == CSkillUse.TYPE_NORMAL || type == CSkillUse.TYPE_SPELLSC) {
					SC_SystemMessage.send(pc, "방패를 착용해야 사용할 수 있습니다.");
				}
				return false;
			}
		}
		if (type == CSkillUse.TYPE_NORMAL) {
			return canCastNormal(su);
		}
		if (type == CSkillUse.TYPE_SPELLSC) {
			return canCastSpellScroll(su);
		}
		// TYPE_NPCBUFF, LOGIN, GMBUFF 등
		return true; 
	}

	// =========================================================
	// 주문서
	// =========================================================

	public boolean canCastSpellScroll(CSkillUse su) {
		if (su == null || su.hdPlayer() == null) return false;

		final User pc = su.hdPlayer();

		if (!CCreatureSkillMod.CanSpell(pc)) return false;
		if (SkillUseHelper.isInvisibilityBlockingSpell(pc, su.hdSkillId())) {
			return false;
		}

		return true;
	}

	// =========================================================
	// 일반 스킬
	// =========================================================

	public boolean canCastNormal(CSkillUse su) {
		if (su == null || su.hdUser() == null) return false;

		// =====================================================
		// PC
		// =====================================================
		if (su.hdUser() instanceof User) {
			final User pc = su.hdPlayer();
			final int skillId = su.hdSkillId();

            if (pc.getSkillReuseDelay().isActive(skillId)
                    || SkillUseHelper.isInvisibilityBlockingSpell(pc, skillId)) return false;

			final int skillClass = CSkillId.restoredActiveSkillClass(skillId);
			if (skillClass >= 0 && pc.getType() != skillClass) return false;

			// 행동 불가
			if (!CCreatureSkillMod.CanSpell(pc)) return false;

			// 변신 상태 스킬 사용 가능 여부
			final CTransform poly = CTransformDB.getInstance().find(pc.getCurrentSpriteId());
			if (poly != null && !poly.canUseSkill()) {
				SC_ServerMessage.send(pc, 285);
				return false;
			}

			// 무게 제한
			if (!pc.is_top_ranker() && pc.getInventory().getWeight100() > 82) {
				SC_ServerMessage.send(pc, 316);
				return false;
			}

			// 공성장 제한
			if (AreaBasedRule.blocksSkillInCastleArea(pc, skillId)) {
				SC_SystemMessage.send(pc, "공성장에서 사용 할 수 없습니다.");
				return false;
			}

			// 세이프존 제한
			if (AreaBasedRule.blocksSkillOnSafetyTile(pc, skillId)) {
				SC_SystemMessage.send(pc, "이 마법은 마을에서는 사용할 수 없습니다.");
				return false;
			}

			if (!checkServerSpecificRestrictions(su, pc)) {
				return false;
			}

			// 속성 마법
			if (!checkAttrAgrees(su)) {
				return false;
			}

			if (skillId == CSkillId.ELEMENTAL_PROTECTION && pc.getElfAttr() == 0) {
				SC_ServerMessage.send(pc, 280);
				return false;
			}

			// 침묵
			if (skillId != CSkillId.TRUE_TARGET && CCreatureSkillMod.HasSpellSilence(pc)
					&& !SkillUseHelper.canUseWhileSilenced(skillId)) {
				SC_ServerMessage.send(pc, 285);
				return false;
			}

			// 무기 제한
			final CItem weapon = pc.getWeapon();
			if (skillId == CSkillId.INFERNO && !SkillUseHelper.weaponTypeIs(weapon, 1)) {
				SC_ServerMessage.send(pc, 1413);
				return false;
			}

			if ((skillId == CSkillId.COUNTER_BARRIER || skillId == CSkillId.SHOCK_STUN)
					&& !SkillUseHelper.weaponTypeIs(weapon, 3)) {
				SC_ServerMessage.send(pc, 1008);
				return false;
			}

			if (skillId == CSkillId.DANCING_BLADES || skillId == CSkillId.SAND_STORM) {
				if (weapon == null || (!SkillUseHelper.weaponTypeIs(weapon, 1) && !SkillUseHelper.weaponTypeIs(weapon, 2))) {
					SC_SystemMessage.send(pc, "무기(검)을 착용시 사용가능합니다.");
					return false;
				}
			}

			// 컨퓨전
			if (CCreatureSkillMod.HasConfusion(pc)) {
				SC_ServerMessage.send(pc, 285);
				return false;
			}

			// 기본 스킬 재료
			if (!pc.isGm() && !SkillConsumeService.INSTANCE.checkItemConsume(su)) {
				SC_ServerMessage.send(pc, 299);
				return false;
			}

			// =====================================================
			// NPC
			// =====================================================
		} else if (su.hdUser() instanceof CNPC) {
			if (su.hdSkillId() != CSkillId.TRUE_TARGET) {
				final CCreature u = su.hdUser();

				if (CCreatureSkillMod.HasConfusion(u)) {
					u.removeSkillEffect(CSkillId.CONFUSION);
					return false;
				}
				if (CCreatureSkillMod.HasSilence(u)) {
					u.removeSkillEffect(CSkillId.SILENCE);
					return false;
				}
			}
		}

		// -----------------------------------------------------
		// 최종 HP / MP 체크
		// -----------------------------------------------------
		return SkillConsumeService.INSTANCE.checkHpMpConsume(su);
	}

	// =========================================================
	// 서버 전용 사용 제한
	// =========================================================

	private boolean checkServerSpecificRestrictions(CSkillUse su, User pc) {
		final int skillId = su.hdSkillId();

		// -----------------------------------------------------
		// 특정 맵 스킬 금지
		// -----------------------------------------------------


		// -----------------------------------------------------
		// 메디테이션 : 비욘드
		// -----------------------------------------------------
		if (skillId == CSkillId.MEDITATION && pc.hasSkillEffect(CSkillId.비욘드) && !pc.getAutoHunt()) {
			SC_SystemMessage.send(pc, "\\fY메디테이션:비욘드를 습득하였으므로 사용할 수 없습니다.");
			SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f3메디테이션:비욘드를 습득하였으므로 사용할 수 없습니다.");
			return false;
		}

		// -----------------------------------------------------
		// 비전 텔레포트 쿨타임
		// -----------------------------------------------------
		if (skillId != 0 && pc.hasSkillEffect(CSkillId.비전텔레포트)) {
			int sec = pc.getSkillEffectTimeSec(CSkillId.비전텔레포트);
			SC_SystemMessage.send(pc, String.format("\\fY비전텔레포트 쿨타임으로 인해 %d초 후에 사용가능합니다.", sec));
			return false;
		}

		// -----------------------------------------------------
		// 데몰리션 쿨타임
		// -----------------------------------------------------
		if (skillId != 0 && pc.hasSkillEffect(CSkillId.데몰리션대기)) {
			int sec = pc.getSkillEffectTimeSec(CSkillId.데몰리션대기);
			SC_SystemMessage.send(pc, String.format("\\fY데몰리션 쿨타임으로 인해 %d초 후에 사용가능합니다.", sec));
			return false;
		}

		// -----------------------------------------------------
		// 홀리워크 : 에볼루션 (마력의 돌 2개)
		// -----------------------------------------------------
		if (skillId == CSkillId.HOLY_WALK && pc.hasSkillEffect(CSkillId.에볼루션)) {
			if (!pc.getInventory().HaveItemByClassId(40318, 2)) {
				SC_SystemMessage.send(pc, "홀리워크:에볼루션 효과를 받기 위해서는 마력의 돌 2개가 필요합니다.");
				return false;
			}
		}

		// -----------------------------------------------------
		// 무빙 악셀레이션 : 맥시멈 (흑요석 2개)
		// -----------------------------------------------------
		if (skillId == CSkillId.MOVING_ACCELERATION && pc.hasSkillEffect(CSkillId.맥시멈)) {
			if (!pc.getInventory().HaveItemByClassId(40321, 2)) {
				SC_SystemMessage.send(pc, "무빙 악셀레이션:맥시멈 효과를 받기 위해서는 흑요석 2개가 필요합니다.");
				return false;
			}
		}

		// -----------------------------------------------------
		// 루시퍼 직업 제한
		// -----------------------------------------------------
		if (skillId == CSkillId.LUCIFER && pc.getType() != 4) {
			return false;
		}

		return true;
	}

	// =========================================================
	// 속성 검사
	// =========================================================
	public boolean checkAttrAgrees(CSkillUse su) {
		if (su == null || su.exSkill() == null) return false;

		if (su.hdUser() instanceof CNPC) return true;

		final User pc = su.hdPlayer();
		if (pc == null) return false;

		final int magicAttr = su.exSkill().getAttr();
		if (magicAttr == 0) return true;

		final int lvl = su.exSkill().getSkillLevel();
		if (lvl >= 17 && lvl <= 22) {
			if (!pc.isGm() && magicAttr != pc.getElfAttr()) {
				return false;
			}
		}

		return true;
	}
}
