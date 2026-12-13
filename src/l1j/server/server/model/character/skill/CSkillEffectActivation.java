package l1j.server.server.model.character.skill;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.character.transform.CTransformCombatData;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.datatables.CObjectDB;
import java.util.Iterator;
import java.util.Random;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.character.action.CActiveMultiHit;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.model.character.transform.CTransformDB;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.effect.paralysis.CurseParalysis;
import l1j.server.server.model.world.effect.CEffectSpawn;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CSkillFunc;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.core.DurationResolver;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.character.skill.helper.WeakExposeHelper;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.item.function.TeleportUseService;
import l1j.server.server.model.character.teleport.CCharacterTeleport;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI2;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeName;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_CurseBlind;
import l1j.server.server.model.network.core.sc.packet.SC_Dexup;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Invis;
import l1j.server.server.model.network.core.sc.packet.SC_IvenBuffIcon;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_Poison;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconAura;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconShield;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWindShackle;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;
import l1j.server.server.model.network.core.sc.packet.SC_Strup;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_TrueTargetNew;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.character.effect.poison.ParalysisPoison;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eDurationShowType;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.templates.CSkillData;
import l1j.server.server.utils.CSpawnUtil;
import l1j.server.server.utils.eKind;
/**
 *   CSkillEffectActivation
 */
public final class CSkillEffectActivation {

    /** Uses the existing recipient controller FIFO for all Prime state changes. */
    static void startPrimeFromOwner(User target, int skillId, int duration,
            int tierId, int casterId, boolean partyMember) {
        if ((skillId != CSkillId.프라임 && skillId != CSkillId.프라임1)
                || (tierId != CSkillId.프라임85 && tierId != CSkillId.프라임90
                    && tierId != CSkillId.프라임95) || duration <= 0) return;
        final boolean casterSelf = target.getId() == casterId;
        if (!casterSelf) {
            final CWorldObject obj = CWorld.getInstance().findObject(casterId);
            if (!(obj instanceof User caster) || caster.getClanid() == 0
                    || target.getClanid() != caster.getClanid()
                    || caster.getMapId() != target.getMapId()
                    || Math.abs(caster.getX() - target.getX()) > 20
                    || Math.abs(caster.getY() - target.getY()) > 20) return;
        }
        if (skillId != CSkillId.프라임 && target.hasSkillEffect(CSkillId.프라임))
            target.skillEffectRemoveFromOwner(CSkillId.프라임, true);
        if (skillId != CSkillId.프라임1 && target.hasSkillEffect(CSkillId.프라임1))
            target.skillEffectRemoveFromOwner(CSkillId.프라임1, true);
        if (target.hasSkillEffect(CSkillId.프라임85))
            target.skillEffectRemoveFromOwner(CSkillId.프라임85, false);
        if (target.hasSkillEffect(CSkillId.프라임90))
            target.skillEffectRemoveFromOwner(CSkillId.프라임90, false);
        if (target.hasSkillEffect(CSkillId.프라임95))
            target.skillEffectRemoveFromOwner(CSkillId.프라임95, false);
        final boolean refreshing = target.hasSkillEffect(skillId);
        // The captured source is independent of equipment, other active skills
        // and the byte-capped combat stats. One replacement, one owner commit.
        target.applySkillModifierFromOwner(skillId, 0);
        target.skillEffectSetFromOwner(tierId, duration * 1000);
        refreshSkillEffectSecFromOwner(target, skillId, duration);
        if (refreshing) SC_InventoryIcon.icoReset(target, CSkillId.프라임, 5383, duration, true);
        else SC_InventoryIcon.icoNew(target, CSkillId.프라임, 5383, duration, true);
        // The caster's original action continues its remaining packet sequence
        // after this inline owner entry. Other recipients send from their owner.
        if (!casterSelf) {
            SC_HpUpdate.send(target, target.getCurrentHp(), target.getMaxHp());
            SC_OwnCharAttrDef.send(target);
            SC_OwnCharStatus.send(target);
            SC_SPMR.send(target);
            SC_SkillSound.send(target, target.getId(), 12301);
            SC_SkillSound.broadcast(target, target.getId(), 12301);
        }
    }


	private CSkillEffectActivation() {}


	public static final int HD_NOT_HANDLED = 0;
	public static final int HD_HANDLED     = 1;
	public static final int HD_CONTINUE    = 2;
	public static final int HD_RETURN      = 3;
	public static final int HD_HANDLED_WITHOUT_TIMER = 4;

	// ===== 중요: fallback/handled 분리 =====
	enum HandlerResult {
		NOT_HANDLED, // 이 핸들러는 조건 불만족 -> 기존 switch로 처리
		HANDLED,     // 이 핸들러가 처리 완료 -> 기존 switch 스킵
		HANDLED_WITHOUT_TIMER,
		CONTINUE,    // 멀티타겟이면 다음 타겟으로
		RETURN       // runSkill 자체 종료
	}

	@FunctionalInterface
	interface SkillHandler extends CSkillEffect {
		HandlerResult handle(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter);

		@Override default HandlerResult instant(CSkillUse su, CCreature cha,
				int undeadType, Iterator<?> iter) {
			return handle(su, cha, undeadType, iter);
		}
	}

	static void registerEffects() {
		final SkillHandler cursePoison = new CSkillEffect.DamagePoison(3000, 5, false, 7000);
		CSkillInfo.registerCast(CSkillId.ICE_LANCE, CSkillEffectActivation::castFreeze, false);
		CSkillInfo.registerCast(CSkillId.EARTH_BIND, CSkillEffectActivation::castFreeze, false);
		CSkillInfo.registerCast(CSkillId.MOB_BERSERKERS, CSkillEffectActivation::castMonsterBerserkers, false);

		CSkillInfo.registerInstant(CSkillId.TRUE_TARGET, CSkillEffectActivation::onTrueTarget);
		registerStun(CSkillId.SHOCK_STUN, 81162, CSkillEffectActivation::officialStun, true);
		registerStun(CSkillId.EMPIRE, 50000066, CSkillEffectActivation::officialStun, true);
		registerStun(CSkillId.BONE_BREAK, 200020, (cast, target) -> SkillUseHelper.pickMillis(SkillUseHelper.BONE_BREAK_DUR), true);
		CSkillInfo.registerInstant(CSkillId.CANCELLATION, CSkillEffectActivation::onCancellation);
		CSkillInfo.registerInstant(CSkillId.RESURRECTION, CSkillEffect_i_resurrection::Instant);
		CSkillInfo.registerInstant(CSkillId.GREATER_RESURRECTION, CSkillEffect_i_resurrection::Instant);


		// multi-hit
		CSkillInfo.registerInstant(CSkillId.TRIPLE_ARROW, CSkillEffectActivation::onTripleArrow);
		CSkillInfo.registerInstant(CSkillId.FOU_SLAYER, CSkillEffectActivation::onFouSlayer);

		// buffs (이관)












		CSkillInfo.registerInstant(CSkillId.TAMING_MONSTER, CSkillEffectActivation::onTamingMonster);
		CSkillInfo.registerInstant(CSkillId.CREATE_ZOMBIE, CSkillEffectActivation::onCreateZombie);
		CSkillInfo.registerInstant(CSkillId.WEAK_ELEMENTAL, CSkillEffectActivation::onWeakElemental);
		CSkillInfo.registerInstant(CSkillId.RETURN_TO_NATURE, CSkillEffectActivation::onReturnToNature);


		CSkillInfo.registerInstant(CSkillId.LESSER_ELEMENTAL, CSkillEffectActivation::onElementalSummon);
		CSkillInfo.registerInstant(CSkillId.GREATER_ELEMENTAL, CSkillEffectActivation::onElementalSummon);

		CSkillInfo.registerInstant(CSkillId.TELEPORT, CSkillEffectActivation::onTeleport);
		CSkillInfo.registerInstant(CSkillId.MASS_TELEPORT, CSkillEffectActivation::onTeleport);
		CSkillInfo.registerInstant(CSkillId.TELEPORT_TO_MATHER, CSkillEffectActivation::onTeleportToMather);

		CSkillInfo.registerInstant(CSkillId.BRING_STONE, CSkillEffectActivation::onBringStone);
		CSkillInfo.registerInstant(CSkillId.SUMMON_MONSTER, CSkillEffectActivation::onSummonMonster);


		CSkillInfo.registerCast(CSkillId.GREATER_HASTE, CSkillEffectActivation::castMovementSpeed, false);




		CSkillInfo.registerInstant(CSkillId.REMOVE_CURSE, CSkillEffectActivation::onRemoveCurse);
		CSkillInfo.registerInstant(CSkillId.CALL_OF_NATURE, CSkillEffect_i_resurrection::Instant);

		CSkillInfo.registerCast(CSkillId.SLOW, CSkillEffectActivation::castMovementSpeed, false);
		CSkillInfo.registerCast(CSkillId.MOB_SLOW_1, CSkillEffectActivation::castMovementSpeed, false);
		CSkillInfo.registerCast(CSkillId.MOB_SLOW_18, CSkillEffectActivation::castMovementSpeed, false);



		CSkillInfo.registerCast(CSkillId.HASTE, CSkillEffectActivation::castMovementSpeed, false);


		// 은신몹 싱크 해제 계열
		CSkillInfo.registerInstant(CSkillId.DETECTION, CSkillEffectActivation::onDetectionLike);
		CSkillInfo.registerInstant(CSkillId.IZE_BREAK, CSkillEffectActivation::onDetectionLike);
		CSkillInfo.registerInstant(CSkillId.EYE_OF_DRAGON, CSkillEffectActivation::onDetectionLike);

		// PC면 마법데미지 / NPC면 sink면 드러내기 아니면 0
		CSkillInfo.registerInstant(CSkillId.COUNTER_DETECTION, CSkillEffectActivation::onCounterDetection);


		CSkillInfo.registerInstant(CSkillId.MIND_BREAK, CSkillEffectActivation::onMindBreak);





		CSkillInfo.registerInstant(CSkillId.TURN_UNDEAD, CSkillEffectActivation::onTurnUndead);

		CSkillInfo.registerInstant(CSkillId.MANA_DRAIN, CSkillEffectActivation::onManaDrain);

		CSkillInfo.registerInstant(CSkillId.WEAPON_BREAK, CSkillEffectActivation::onWeaponBreak);



		CSkillInfo.registerInstant(CSkillId.CURSE_POISON, cursePoison);

		CSkillInfo.registerInstant(CSkillId.CURSE_PARALYZE, CSkillEffect.Paralysis.CURSE);
		CSkillInfo.registerInstant(CSkillId.CURSE_PARALYZE2, CSkillEffect.Paralysis.CURSE);
		CSkillInfo.registerInstant(CSkillId.MOB_CURSEPARALYZ1, CSkillEffect.Paralysis.CURSE);
		CSkillInfo.registerInstant(CSkillId.MOB_CURSEPARALYZ_18, CSkillEffect.Paralysis.CURSE);
		CSkillInfo.registerInstant(CSkillId.MOB_CURSEPARALYZ_19, CSkillEffect.Paralysis.CURSE);




		CSkillInfo.registerInstant(CSkillId.MOB_BASILL, CSkillEffect.Paralysis.PETRIFY);
		CSkillInfo.registerInstant(CSkillId.MOB_COCA, CSkillEffect.Paralysis.PETRIFY);

		registerStun(CSkillId.MOB_RANGESTUN_18, 81162, CSkillEffectActivation::monsterStun, false);
		registerStun(CSkillId.MOB_RANGESTUN_19, 81162, CSkillEffectActivation::monsterStun, false);
		registerStun(CSkillId.MOB_SHOCKSTUN_30, 81162, CSkillEffectActivation::monsterStun, false);

		// 힐계열: WATER_LIFE 타이머 제거 + 아이콘 삭제
		CSkillInfo.registerInstant(CSkillId.HEAL, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.EXTRA_HEAL, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.GREATER_HEAL, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.FULL_HEAL, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.HEAL_ALL, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.NATURES_TOUCH, CSkillEffectActivation::onHealFamily);
		CSkillInfo.registerInstant(CSkillId.NATURES_BLESSING, CSkillEffectActivation::onHealFamily);

		// HP drain is settled with the accepted damage receipt, not a handler override.
		CSkillInfo.registerInstant(CSkillId.CHILL_TOUCH, CSkillEffectActivation::onVampiricTouchLike);
		CSkillInfo.registerInstant(CSkillId.VAMPIRIC_TOUCH, CSkillEffectActivation::onVampiricTouchLike);


		CSkillInfo.registerInstant(CSkillId.CURE_POISON, CSkillEffectActivation::onCurePoison);












		CSkillInfo.registerInstant(10026, CSkillEffectActivation::onDgUiAndKill);
		CSkillInfo.registerInstant(10027, CSkillEffectActivation::onDgUiAndKill);
		CSkillInfo.registerInstant(10028, CSkillEffectActivation::onDgUiAndKill);
		CSkillInfo.registerInstant(10029, CSkillEffectActivation::onDgUiAndKill);

		CSkillInfo.registerInstant(10057, CSkillEffectActivation::onTeleportFront5);

		CSkillInfo.registerInstant(CSkillId.BODY_TO_MIND, new CSkillEffect.RestoreMana(2));
		CSkillInfo.registerInstant(CSkillId.BLOODY_SOUL, new CSkillEffect.RestoreMana(15));
		CSkillInfo.registerInstant(CSkillId.AREA_OF_SILENCE, CSkillEffectActivation::onAreaOfSilenceSound);
		CSkillInfo.registerInstant(CSkillId.BOSS_COUNTER_BARRIER, CSkillEffectActivation::onBossCounterBarrierEffect);

		registerStun(CSkillId.OMAN_STUN, 81162, CSkillEffectActivation::omanStun, false);
		registerStun(CSkillId.Maeno_STUN, 81162, CSkillEffectActivation::omanStun, false);

		// 몹버서커

		// =====_BUFF =====





		// 마안

		// 드래곤블러드(버프)


		// ===== N_BUFF =====


		// 기르타스
		CSkillInfo.registerInstant(CSkillId.TROGIR_MILPITAS1, cursePoison);
		CSkillInfo.registerInstant(CSkillId.TROGIR_MILPITAS2, CSkillEffectActivation::castMilpitasSummon);
		registerBossDamage(CSkillId.TROGIR_MILPITAS3, 11002, false);
		registerBossDamage(CSkillId.TROGIR_MILPITAS4, 11003, false);
		registerBossDamage(CSkillId.TROGIR_MILPITAS5, 11004, false);
		registerBossDamage(CSkillId.TROGIR_MILPITAS6, 11008, false);

		// 원본 공통 보조 / 이벤트 버프
		CSkillInfo.registerInstant(CSkillId.CONCENTRATION, CSkillEffectActivation::onConcentration);

		// 원본에서 본문이 비어 있던 case도 handled로 보존
		CSkillInfo.registerInstant(CSkillId.잠재력소울, CSkillEffectActivation::ignoreNonPlayerBuff);
		CSkillInfo.registerInstant(CSkillId.할파스의신의PVP, CSkillEffectActivation::ignoreNonPlayerBuff);
		CSkillInfo.registerInstant(CSkillId.할파스의신의, CSkillEffectActivation::ignoreNonPlayerBuff);

		// 피닉스 / 드레이크
		registerBossDamage(CSkillId.Phoenix_Skill1, 16258, true);
		registerBossDamage(CSkillId.Phoenix_Skill2, 16299, true);
		registerBossDamage(CSkillId.DRAKE_Skill1, 16333, true);
		registerBossDamage(CSkillId.DRAKE_Skill2, 16335, true);
		CSkillInfo.registerInstant(CSkillId.DRAKE_MASSTELEPORT, CSkillEffectActivation::onDrakeMassTeleport);
		CSkillInfo.registerInstant(CSkillId.EFRETE_SUMMON_MONSTER, CSkillEffectActivation::onEfreetSummon);
		CSkillInfo.registerInstant(CSkillId.PHOENIX_SUMMON_MONSTER, CSkillEffectActivation::onPhoenixSummon);
		CSkillInfo.registerInstant(CSkillId.PHOENIX_CANCELLATION, CSkillEffectActivation::onDragonCancellation);

		// 샌드웜
		registerSandWormCue(CSkillId.Sand_worms, 10145);
		registerSandWormCue(CSkillId.Sand_worms1, 10195);
		registerSandWormCue(CSkillId.Sand_worms2, 10194);
		registerSandWormCue(CSkillId.Sand_worms3, 10191);

		// 오만
		CSkillInfo.registerInstant(CSkillId.OMAN_CANCELLATION, CSkillEffectActivation::onOmanCancellation);

		// 안타라스
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_1, 900011, true, CSkillEffectActivation::cancelBossTargetEffects, CSkillEffectActivation::antarasParalysisRoll);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_2, 900011, true, CSkillEffectActivation::antarasDamagePoison);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_3, 900011, true);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_4, 900011, true);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_5, 900011, true, CSkillEffectActivation::antarasDamagePoison);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_6, 900011, false, CSkillEffectActivation::antarasStun);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_7, 900011, false, CSkillEffectActivation::antarasStun);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_8, 900011, false, CSkillEffectActivation::antarasStun);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_9, 900011, true, CSkillEffectActivation::antarasDamagePoison, CSkillEffectActivation::antarasWeaponBreak);
		registerNpcBossEffects(CSkillId.ANTA_MESSAGE_10, 900011, true, CSkillEffectActivation::antarasParalysisRoll, CSkillEffectActivation::antarasWeaponBreak);
		registerNpcBossEffects(CSkillId.ANTA_CANCELLATION, 900011, true, CSkillEffectActivation::cancelBossTargetEffects);
		registerNpcBossEffects(CSkillId.ANTA_WEAPON_BREAK, 900011, true, CSkillEffectActivation::antarasWeaponBreak);
		registerNpcBossEffects(CSkillId.ANTA_SHOCKSTUN, 900011, false, CSkillEffectActivation::antarasStun);

		// 파푸리온
		registerNpcBossEffects(CSkillId.PAP_PREDICATE1, 900038, true, CSkillEffectActivation::summonPapMinions);
		registerNpcBossEffects(CSkillId.PAP_PREDICATE3, 900038, true, timedBossDebuff(7781, CSkillId.PAP_DEATH_PORTION));
		registerNpcBossEffects(CSkillId.PAP_PREDICATE5, 900038, true, timedBossDebuff(7782, CSkillId.PAP_REDUCE_HELL));
		registerNpcBossEffects(CSkillId.PAP_PREDICATE6, 900038, true, timedBossDebuff(7780, CSkillId.PAP_DEATH_HELL));
		registerNpcBossEffects(CSkillId.PAP_PREDICATE7, 900038, true, CSkillEffectActivation::cancelBossTargetEffects);
		registerNpcBossEffects(CSkillId.PAP_PREDICATE8, 900038, true, CSkillEffectActivation::papWeaponBreak);
		registerNpcBossEffects(CSkillId.PAP_PREDICATE9, 900038, true);
		registerNpcBossEffects(CSkillId.PAP_PREDICATE11, 900038, true, CSkillEffectActivation::cancelBossTargetEffects, timedBossDebuff(7780, CSkillId.PAP_DEATH_HELL));
		registerNpcBossEffects(CSkillId.PAP_PREDICATE12, 900038, true, CSkillEffectActivation::cancelBossTargetEffects, timedBossDebuff(7780, CSkillId.PAP_DEATH_HELL));

		// 린드비오르
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_SUMMON_MONSTER_CLOUD, CSkillEffectActivation::onRindviorSummonCloud);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_PREDICATE, CSkillEffectActivation::onRindviorPredicate);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_SUMMON_MONSTER, CSkillEffectActivation::onRindviorSummon);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_BOW, CSkillEffectActivation::onRindviorBow);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_PREDICATE_CANCELLATION, CSkillEffectActivation::onRindviorPredicateCancellation);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_CANCELLATION, CSkillEffectActivation::onDragonCancellation);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_WEAPON, CSkillEffectActivation::onRindviorWeapon);
		CSkillInfo.registerInstant(CSkillId.RINDVIOR_WEAPON_2, CSkillEffectActivation::onRindviorWeapon);

		// 흑장로
		CSkillInfo.registerInstant(CSkillId.BLACKELDER_DEATH_HELL, CSkillEffectActivation::onBlackElderDeathHell);
		CSkillInfo.registerInstant(CSkillId.BLACKELDER_DEATH_POTION, timedBossDebuff(7781, CSkillId.PAP_DEATH_PORTION));

		// 에르자베 / 제니스
		CSkillInfo.registerCast(CSkillId.DESERT_SKILL1, CSkillEffectActivation::castDesertParalysis, false);
		CSkillInfo.registerCast(CSkillId.DESERT_SKILL2, CSkillEffectActivation::castDesertParalysis, false);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL3, CSkillEffectActivation::castDesertManaDrain);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL4, CSkillEffectActivation::castDesertPoison);
		CSkillInfo.registerInstant(CSkillId.ZENITH_Poison, CSkillEffectActivation::castDesertPoison);
		CSkillInfo.registerCast(CSkillId.DESERT_SKILL5, CSkillEffectActivation::castDesertDebuffs, false);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL6, CSkillEffectActivation::castDesertBlindness);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL7, CSkillEffectActivation::castDesertSleep);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL8, CSkillEffectActivation::castDesertSound);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL9, CSkillEffectActivation::castDesertSummon);
		CSkillInfo.registerInstant(CSkillId.DESERT_SKILL10, CSkillEffectActivation::castDesertSummon);
		

	}

	static HandlerResult ignoreNonPlayerBuff(
			CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		return HandlerResult.HANDLED;
	}

	public static int dispatch(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final int id = su.hdSkillId();
		final CSkillInfo effect = CSkillInfo.get(id);
		if (effect == null) return HD_NOT_HANDLED;

		final HandlerResult r = effect.activateSkillEffects(su, cha, undeadType, iter);
		switch (r) {
		case RETURN:
			return HD_RETURN;
		case CONTINUE:
			return HD_CONTINUE;
		case HANDLED:
			return HD_HANDLED;
		case HANDLED_WITHOUT_TIMER:
			return HD_HANDLED_WITHOUT_TIMER;
		case NOT_HANDLED:
		default:
			return HD_NOT_HANDLED;
		}
	}

	/** Polymorph's player mutation is owned by the target, not a remote caster. */
	static void PumpStartTransformSkill(User pc, int skillId, int duration,
			int polyId, int casterId, boolean partyMember) {
		if (pc.isDead()) return;
		User caster = null;
		if (casterId != 0 && casterId != pc.getId()) {
			final CWorldObject source = CWorld.getInstance().findObject(casterId);
			if (!(source instanceof User other)) return;
			caster = other;
			if (pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
				sendSkillSoundBroadcast(pc, 15846);
				SC_ServerMessage.send(caster, 280);
				return;
			}
		}
		if (pc.getInventory().IsEquippedByClassID(20281)) {
			SC_MessageYN.send(pc, 180);
			return;
		}
		boolean applied = pc.Transform(polyId, duration, TransformType.ITEM_MAGIC, false);
		if (applied && caster != null) SC_ServerMessage.send(pc, 241, caster.getName());
	}

	// =========================
	//  handler implementations
	// =========================
	static HandlerResult onShapeChange(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.NOT_HANDLED;

		final User caster = su.hdPlayer();

		if (cha instanceof User && caster != null) {
			final User pc = (User) cha;
			// 폴리링 마스터 보호 (타인 시전 차단)
			if (pc.getId() != caster.getId() && pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
				sendSkillSoundBroadcast(pc, 15846);
				SC_ServerMessage.send(caster, 280);
				if (iter != null) iter.remove(); // 대상만 제거
				return HandlerResult.CONTINUE;
			}
		}

		if (cha instanceof CMonster) {
			final CMonster mon = (CMonster) cha;
			// 멀티타겟에서 전체 취소되는 문제 방지: 대상만 스킵
			if (!mon.getNpcTemplate().isShapeChange()) {
				return HandlerResult.CONTINUE;
			}
		}

		final int polyId = SkillUseHelper.pickRandomPolyId();

		if (cha instanceof User pc) {
			final CSkillData skillTemp = CSkillDB.getInstance().getTemplate(CSkillId.SHAPE_CHANGE);
			return submitContextBuff(pc, CSkillId.SHAPE_CHANGE, skillTemp.getBuffDuration(),
					polyId, caster != null ? caster.getId() : 0, null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		} else if (cha instanceof CMonster) {
			final CMonster mon = (CMonster) cha;
			final CSkillData skillTemp = CSkillDB.getInstance().getTemplate(CSkillId.SHAPE_CHANGE);
			return mon.Transform(polyId, skillTemp.getBuffDuration(), TransformType.ITEM_MAGIC, false)
                    ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		}

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onTrueTarget(
	        CSkillUse su,
	        CCreature cha,
	        int undeadType,
	        Iterator<?> iter) {

	    final CCreature user = su.hdUser();
	    final CCreature target =
	            (cha != null ? cha : su.hdTarget());

	    if (!(user instanceof User)) {
	        return HandlerResult.NOT_HANDLED;
	    }

	    if (target == null) {
	        return HandlerResult.NOT_HANDLED;
	    }

	    final User pri =
	            (User) user;

	    final int targetId =
	            target.getId();

	    // =====================================================
	    // 시전자 본인 표시
	    // =====================================================
	    try(var targetShared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
SC_TrueTargetNew.nativeWriter(targetId,true),Integer.MIN_VALUE,Integer.MAX_VALUE)) {
l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(targetShared,pri);

	    // =====================================================
	    // 공격 계산용 트루타겟 단계
	    // =====================================================
	    if (target instanceof User) {

	        final User targetPc =
	                (User) target;

	        final int step =
	                pri.getLevel() / 15;

	        if (step > 0) {
	            targetPc.setTrueTarget(step);
	        }
	    }

	    // =====================================================
	    // 같은 혈맹원에게 트루타겟 표시
	    // =====================================================
        try (var neighbors = CWorld.getInstance().GetRecognizeUsers((CWorldObject) target)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                if (pri.getClanid() == pc.getClanid()) {

                    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(targetShared,pc);
                }
            }
        }
}

	    // =====================================================
	    // 실제 트루타겟 상태 관리
	    // =====================================================
	    TrueTargetManager.apply(
	            pri,
	            target,
	            16 * 1000);
	    return HandlerResult.HANDLED;
	}

	// ===== dup 제거: 이펙트 스폰 + 스턴/마비 적용 공통 =====
	private static void spawnEffectAtTarget(final CCreature target, final int effectId, final int durationMs) {
		if (target == null) return;
		CEffectSpawn.getInstance().spawnEffect(effectId, durationMs, target.getX(), target.getY(), target.getMapId());
	}

	private static boolean admitNpcControl(CSkillUse cast, CNPC npc, int durationMs) {
		final int resolved = DurationResolver.INSTANCE.resolveDurationMs(cast);
		final int duration = resolved > 0 ? resolved : durationMs;
		return duration > 0 && npc.trySetSkillEffect(cast.hdSkillId(), duration);
	}

	private static HandlerResult applyStunLikeEffect(CSkillUse cast, CCreature target, int durationMs, int effectId) {
		if (target instanceof CNPC npc && !admitNpcControl(cast, npc, durationMs))
			return HandlerResult.CONTINUE;
		spawnEffectAtTarget(target, effectId, durationMs);
		if (target instanceof User pc) SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, true);
		return HandlerResult.HANDLED;
	}

	@FunctionalInterface
	private interface StunDuration {
		int calculate(CSkillUse cast, CCreature target);
	}

	private static void registerStun(int skillId, int gfx, StunDuration duration, boolean playerSkill) {
		CSkillInfo.registerCast(skillId, (cast, target, undeadType, targets) -> {
			if (target == null) return playerSkill ? HandlerResult.NOT_HANDLED : HandlerResult.HANDLED;
			final int millis = duration.calculate(cast, target);
			if (millis <= 0 && (skillId == CSkillId.SHOCK_STUN || skillId == CSkillId.EMPIRE))
				return HandlerResult.NOT_HANDLED;
			cast.hdSetShockStunDuration(millis);
			return applyStunLikeEffect(cast, target, millis, gfx);
		}, false);
	}

	private static int officialStun(CSkillUse cast, CCreature target) {
		return SkillUseHelper.pickMillis(SkillUseHelper.STUN_OFFICIAL);
	}

	private static int omanStun(CSkillUse cast, CCreature target) {
		return 2500 + 500 * cast.hdRandom().nextInt(3);
	}

	private static int monsterStun(CSkillUse cast, CCreature target) {
		final int delta = cast.hdUser().getLevel() - target.getLevel();
		return Math.clamp(2250 + delta * 80 + cast.hdRandom().nextInt(1600) - 800, 1000, 5000);
	}

    static HandlerResult castNpcStun(CSkillUse cast, CCreature target,
            int undeadType, Iterator<?> targets) {
        if (!(cast.hdUser() instanceof CNPC) || target == null || target.isDead())
            return HandlerResult.HANDLED_WITHOUT_TIMER;
        final int skillId = cast.hdSkillId();
        final int duration = Math.clamp(cast.exSkill().getBuffDuration() * 1000L, 0, Integer.MAX_VALUE);
        if (duration == 0) return HandlerResult.HANDLED_WITHOUT_TIMER;
        if (target instanceof User pc) {
            return submitContextBuff(pc, skillId, duration, 0, 0, null)
                    ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
        }
        if (target instanceof CNPC npc && npc.trySetSkillEffect(skillId, duration)) {
            spawnEffectAtTarget(npc, 81162, duration);
        }
        return HandlerResult.HANDLED_WITHOUT_TIMER;
    }

    static void startNpcStunFromOwner(User pc, int skillId, int duration, int option, int gfx,
            boolean partyMember) {
        if (pc.isDead() || pc.getCurrentHp() <= 0 || pc.isLogoutStarted()) return;
        pc.skillEffectSetFromOwner(skillId, duration);
        spawnEffectAtTarget(pc, 81162, duration);
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, true);
    }

	private static HandlerResult onCancellation(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.NOT_HANDLED;

		try {
			// =========================
			// NPC: 특수 처리
			// =========================
			if (cha instanceof CNPC) {
				CNPC npc = (CNPC) cha;
				int npcId = npc.getNpcTemplate().get_npcId();

				if (npcId == 71092) {
					if (!npc.equalsCurrentSprite(1314)) {
						npc.setCurrentSprite(1314);
						npc.sendShape(1314);
					}
					return HandlerResult.RETURN;
				}

				if (npcId == 45640) {
					if (npc.equalsCurrentSprite(2755)) {
						npc.setCurrentHp(npc.getMaxHp());
						npc.setCurrentSprite(2332);
						npc.sendShape(2332);
						npc.setName("$2103");
						npc.setNameId("$2103");
						SC_ChangeName.broadcastFast(npc, npc.getId(), "$2103");
					} else {
						npc.setCurrentHp(npc.getMaxHp());
						npc.setCurrentSprite(2755);
						npc.sendShape(2755);
						npc.setName("$2488");
						npc.setNameId("$2488");
						SC_ChangeName.broadcastFast(npc, npc.getId(), "$2488");
					}
				}

				if (npcId == 81209) {
					if (!npc.equalsCurrentSprite(4310)) {
						npc.setCurrentSprite(4310);
						npc.sendShape(4310);
					}
					return HandlerResult.RETURN;
				}
			}

			// =========================
			// NPC: 이동/브레이브/상태 리셋
			// =========================
			if (!(cha instanceof User)) {
				CNPC npc = (CNPC) cha;
				npc.setMoveSpeed(0);
				npc.setBraveSpeed(0);
				SC_SkillHaste.broadcastFast(npc, cha.getId(), 0, 0);
				SC_SkillBrave.broadcastFast(npc, cha.getId(), 0, 0);
				npc.setWeaponBreaked(false);
				npc.setParalyzed(false);
			}

			// =========================
			// PC: 디텍션 처리
			// =========================
			if (cha instanceof User) {
				su.hdDetection((User) cha, false);
			}

            // Preserve the cast's continuation decision even when another thread
            // is draining the recipient. The pooled cast itself stays here.
            final boolean haste = cha instanceof User pc && pc.getHasteItemEquipped() > 0;
            CIOThreadCallback.getInstance().submitCharacterDispel(cha, haste ? KEEP_FREEZE : 0);
            if (haste) return HandlerResult.CONTINUE;

			// 핑크네임
			if (cha instanceof User) {
				User pc = (User) cha;
				CCreature user = su.hdUser();
				User.OnVioletAction(pc, user);
			}

			return HandlerResult.HANDLED;

		} catch (Exception e) {
			e.printStackTrace();
			return HandlerResult.NOT_HANDLED;
		}
	}

	static HandlerResult castElementalFallDown(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(su.hdUser() instanceof User) || su.hdPlayer() == null) return HandlerResult.NOT_HANDLED;
		final User caster = su.hdPlayer();
		if (!(target instanceof User || target instanceof CMonster)) return HandlerResult.NOT_HANDLED;
		final int attribute = caster.getElfAttr();
		final int durationMs = DurationResolver.INSTANCE.resolveDurationMs(su);

		if (attribute == 0) SC_ServerMessage.send(caster, 79);
		final boolean accepted = target instanceof User pc
				? submitContextBuff(pc, CSkillId.ELEMENTAL_FALL_DOWN, durationMs, attribute, su.hdGetBuffIconDuration(), null)
				: CIOThreadCallback.getInstance().submitNpcElementalFallDown((CMonster) target, durationMs, attribute);
		return accepted ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startElementalFallDown(User pc, int id, int durationMs, int attribute, int iconDuration, boolean partyMember) {
		applyElementalFallDownFromOwner(pc, id, durationMs, attribute);
		SC_InventoryIcon.icoNew(pc, id, 1009, iconDuration, true);
		sendSkillSoundBroadcast(pc, 4399);
	}

	public static void startNpcElementalFallDownFromOwner(CNPC npc, int durationMs, int attribute) {
		applyElementalFallDownFromOwner(npc, CSkillId.ELEMENTAL_FALL_DOWN, durationMs, attribute);
		sendSkillSoundBroadcast(npc, 4399);
	}

	private static void applyElementalFallDownFromOwner(CCreature target, int id, int durationMs, int attribute) {
		target.skillEffectRemoveFromOwner(id, true);
		if (durationMs <= 0) return;
		target.skillEffectSetFromOwner(id, durationMs);
		if (attribute != 0 && target.hasSkillEffect(id)) target.applySkillModifierFromOwner(id, attribute);
	}

	// =====================================================
	// Triple Arrow
	// =====================================================
	private static HandlerResult onTripleArrow(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		final User player = su.hdPlayer();
		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (player == null || target == null) return HandlerResult.NOT_HANDLED;

		final int wt = weaponType1(player);
		if (wt != 20) return HandlerResult.NOT_HANDLED;
		if (player.getCurrentSpriteId() == 3784) return HandlerResult.NOT_HANDLED;

		CActiveMultiHit.startTripleArrow(player, target);

		return HandlerResult.HANDLED;
	}

	// =====================================================
	// Fou Slayer
	// =====================================================
	private static HandlerResult onFouSlayer(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final User player = su.hdPlayer();
		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (player == null || target == null) return HandlerResult.NOT_HANDLED;

		final int wt = weaponType1(player);
		if (!isOneOf(wt, 4, 11, 24, 50, 83)) return HandlerResult.NOT_HANDLED;

		final int token = player.newMultiHitToken();
		final int charges = fouPeekCharges(player);
		WeakExposeHelper.consumeAllNowOnFouCast(player);

		int effect = 6509;
		if (player.isPassive(PassiveID.FOU_SLAYER_BRAVE.toInt())) {
			effect = 17231;
		}
		sendSkillSoundBroadcast(target, effect);

		CActiveMultiHit.startFouSlayer(player, target, token, charges);

		return HandlerResult.HANDLED;
	}

	// =====================================================
	// stage(1~4) -> charges(1~4)
	// =====================================================
	private static int fouPeekCharges(User pc) {
		if (pc == null) return 0;

		if (pc.hasSkillEffect(CSkillId.CHAINSWORD4)) return 4;
		if (pc.hasSkillEffect(CSkillId.CHAINSWORD3)) return 3;
		if (pc.hasSkillEffect(CSkillId.CHAINSWORD2)) return 2;
		if (pc.hasSkillEffect(CSkillId.CHAINSWORD1)) return 1;
		return 0;
	}


	static void startAdvanceSpirit(User pc, int skillId, int duration) {
		applyAdvanceSpirit(pc, skillId, duration, false);
	}

	public static void startSupportAdvanceFromOwner(User pc, int duration) {
		applyAdvanceSpirit(pc, CSkillId.ADVANCE_SPIRIT, duration, true);
	}

	private static void applyAdvanceSpirit(User pc, int skillId, int duration, boolean support) {
		// Refresh the timer and replace the modifier without lowering the current HP/MP cap in between.
		if (support) refreshSkillEffectSecFromOwner(pc, skillId, duration);
		final int hp = pc.getBaseMaxHp() / 5;
		final int mp = pc.getBaseMaxMp() / 5;
		final int handled = pc.ApplyInfectedSkillModifier(skillId, ((long) mp << 32) | Integer.toUnsignedLong(hp));

		if (!support) pc.SendPartyStatusUpdate(handled);
		pc.SendUserHPInfo(handled);
		if (support) pc.SendPartyStatusUpdate(handled);
		pc.SendUserMPInfo(handled);

		if (!support) {
			refreshSkillEffectSecFromOwner(pc, skillId, duration);
			sendRestatBuffNoti(pc, skillId, duration, 1607, 10, 982, 982, 2180, true);
		}
	}

	static void startScaledHp(User pc, int skillId, int duration) {
		final var effect = skillId == CSkillId.PRIDE ? CSkillEffect.MaxHp.PRIDE : CSkillEffect.MaxHp.GIGANTIC;
		final int handled = pc.ApplyInfectedSkillModifier(skillId, effect.capture(pc));
		pc.SendPartyStatusUpdate(handled);
		pc.SendUserHPInfo(handled);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, effect.icon, 10,
				effect.startMessage, effect.startMessage, effect.stopMessage, true);
	}

	static void startGuardBreak(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		sendSkillSoundOnce(pc, 9801);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, 3187, 10, 5109, 5111, 5110, false);
		SC_OwnCharAttrDef.send(pc);
	}

	static HandlerResult castGuardBreakOnNpc(CSkillUse su, CCreature target,
			int undeadType, Iterator<?> targets) {
		if (target instanceof CMonster || target instanceof CSummon
				 || target instanceof CPet) {
			sendSkillSoundBroadcast(target, 9801);
			return HandlerResult.HANDLED;
		}
		return HandlerResult.NOT_HANDLED;
	}


	// =========================
	// N_BUFF handlers
	// =========================

	static void startInventoryResistanceBuff(User pc, int skillId, int duration) {
		final long bonus = switch (skillId) {
			case CSkillId.N_BUFF_PVP_DMG -> (1L << 32) | 1;
			case CSkillId.N_BUFF_STUN -> 2L << ((eKind.ABILITY.value() - 1) << 3);
			case CSkillId.N_BUFF_HOLD -> 2L << ((eKind.SPIRIT.value() - 1) << 3);
			default -> throw new IllegalArgumentException("Unknown inventory resistance buff " + skillId);
		};
		resetEffect(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, bonus);
		applySkillEffectSec(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	static void startInventoryHealthBuff(User pc, int skillId, int duration) {
		final int handled = pc.ApplyInfectedSkillModifier(skillId, (50L << 32) | 50);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	static void startInventoryDamageBuff(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, (1L << 32) | 1);
		applySkillEffectSec(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	static void startInventoryArmorBuff(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, 1);
		applySkillEffectSec(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	static void startWeaponBuff(User pc, int skillId, int iconDuration) {
		final int duration = Math.max(1, iconDuration);
		// Holy Weapon clears itself before checking the higher-priority effects.
		if (skillId == CSkillId.HOLY_WEAPON) resetEffect(pc, skillId);
		if (skillId != CSkillId.SHADOW_FANG && pc.hasSkillEffect(CSkillId.SHADOW_FANG)) return;
		if ((skillId == CSkillId.HOLY_WEAPON || skillId == CSkillId.ENCHANT_WEAPON)
				&& pc.hasSkillEffect(CSkillId.BLESS_WEAPON)) return;
		if (skillId == CSkillId.HOLY_WEAPON && pc.hasSkillEffect(CSkillId.ENCHANT_WEAPON)) return;

		switch (skillId) {
		case CSkillId.BLESS_WEAPON -> {
			resetEffect(pc, skillId);
			resetEffect(pc, CSkillId.HOLY_WEAPON);
			resetEffect(pc, CSkillId.ENCHANT_WEAPON);
		}
		case CSkillId.ENCHANT_WEAPON -> {
			resetEffect(pc, skillId);
			resetEffect(pc, CSkillId.HOLY_WEAPON);
		}
		case CSkillId.SHADOW_FANG -> {
			resetEffect(pc, skillId);
			resetEffect(pc, CSkillId.BLESS_WEAPON);
			resetEffect(pc, CSkillId.HOLY_WEAPON);
			resetEffect(pc, CSkillId.ENCHANT_WEAPON);
		}
		default -> { }
		}

		final boolean timerFirst = skillId == CSkillId.BLESS_WEAPON || skillId == CSkillId.ENCHANT_WEAPON;
		if (timerFirst) applySkillEffectSec(pc, skillId, duration);
		pc.applySkillModifierFromOwner(skillId, 0);
		switch (skillId) {
		case CSkillId.BLESS_WEAPON -> sendRestatBuffNoti(pc, skillId, duration, 728, 10, 857, 857, 2167, true);
		case CSkillId.HOLY_WEAPON -> sendRestatBuffNoti(pc, skillId, duration, 777, 10, 685, 0, 718, true);
		case CSkillId.ENCHANT_WEAPON -> sendRestatBuffNoti(pc, skillId, duration, 5265, 10, 3064, 0, 2239, true);
		case CSkillId.SHADOW_FANG -> sendRestatBuffNoti(pc, skillId, duration, 1128, 10, 1339, 0, 2234, true);
		default -> throw new IllegalArgumentException("Unknown weapon buff " + skillId);
		}
		if (!timerFirst) applySkillEffectSec(pc, skillId, duration);
	}

	static void startSpellPowerBuff(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		final boolean inventory = skillId == CSkillId.N_BUFF_SP;
		pc.applySkillModifierFromOwner(skillId, inventory ? 1 : 4);
		SC_SPMR.send(pc);
		applySkillEffectSec(pc, skillId, duration);
		if (inventory) sendIvenBuffIcon(pc, skillId, duration);
		else sendRestatBuffNoti(pc, skillId, duration, 3115, 10, 1343, 1369, 1369, true);
	}

	static void startInventoryStatBuff(User pc, int skillId, int duration) {
		final int bonus = switch (skillId) {
			case CSkillId.N_BUFF_STR -> 1;
			case CSkillId.N_BUFF_DEX -> 1 << 8;
			case CSkillId.N_BUFF_INT -> 1 << 16;
			case CSkillId.N_BUFF_WIS -> 1 << 24;
			case CSkillId.N_BUFF_WATER -> 5;
			case CSkillId.N_BUFF_WIND -> 5 << 8;
			case CSkillId.N_BUFF_EARTH -> 5 << 16;
			case CSkillId.N_BUFF_FIRE -> 5 << 24;
			case CSkillId.N_BUFF_ALL_RESIST -> 0x05050505;
			default -> throw new IllegalArgumentException("Unknown inventory buff " + skillId);
		};
		resetEffect(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, bonus);
		if (skillId >= CSkillId.N_BUFF_WATER && skillId <= CSkillId.N_BUFF_ALL_RESIST)
			SC_OwnCharAttrDef.send(pc);
		applySkillEffectSec(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	static void startScalesEvasion(User pc, int skillId, int duration) {
		resetScalesEffectIfPresent(pc, skillId);
		final boolean water = skillId == CSkillId.SCALES_WATER_DRAGON;
		pc.applySkillModifierFromOwner(skillId, water ? 10 : 7);
		if (water) SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
		applySkillEffectSec(pc, skillId, duration);
		if (water) {
			sendRestatBuffNoti(pc, skillId, duration, 3184, 10, 2271, 0, 2424, true);
		} else {
			sendRestatBuffNoti(pc, skillId, duration, 8887, 10, 5270, 5270, 5271, true);
		}
	}

	static void startScalesEarthDragon(User pc, int skillId, int duration) {
		resetScalesEffectIfPresent(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, (5L << 32) | Integer.toUnsignedLong(-3));
		SC_OwnCharAttrDef.send(pc);
		SC_SPMR.send(pc);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, 3182, 10, 2267, 0, 2420, true);
	}

	static void startScalesFireDragon(User pc, int skillId, int duration) {
		resetScalesEffectIfPresent(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, 5);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, 3078, 10, 2274, 0, 2427, true);
	}

	static void startIllusionDiamondGolem(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		pc.applySkillModifierFromOwner(skillId, -10);
		SC_OwnCharAttrDef.send(pc);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, 3113, 10, 1373, 1373, 2214, true);
	}

	static void startCasterTimer(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		applySkillEffectSec(pc, skillId, duration);
		if (skillId == CSkillId.CYCLONE) {
			sendRestatBuffNoti(pc, skillId, duration, 9190, 9192, 10, 5446, 5446, 5450, true);
		} else {
			sendRestatBuffNoti(pc, skillId, duration, 4503, 10, 5268, 5268, 5269, true);
		}
	}


	private static final int PARTY_BUFF_RANGE = 18;

	private static int skillBuffDurationSecFromTemplate(int skillId, int fallbackSec) {
		final CSkillData template = CSkillDB.getInstance().getTemplate(skillId);
		return template != null && template.getBuffDuration() > 0 ? template.getBuffDuration() : fallbackSec;
	}

	private static boolean submitContextBuff(User pc, int id, int duration, int option, int gfx, CParty party) {
		final var controller = pc.getCreatureController();
		return controller != null && controller.addExecutableCastBuff(pc, id, duration, option, gfx, party);
	}

	static HandlerResult castArmorBreak(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(su.hdUser() instanceof User caster)) return HandlerResult.NOT_HANDLED;
		if (!(target instanceof User victim) || victim == caster) return HandlerResult.HANDLED_WITHOUT_TIMER;
		final long source = CWorld.getInstance().smartIdOf(caster);
		if (source == 0L || !submitContextBuff(victim, CSkillId.ARMOR_BRAKE, 10_000,
				(int) source, (int) (source >>> 32), null)) {
			throw new java.util.concurrent.RejectedExecutionException("Armor Break target admission failed");
		}
		return HandlerResult.HANDLED_WITHOUT_TIMER;
	}

	static void startArmorBreakFromOwner(User victim, int skillId, int durationMs,
			int sourceObjectId, int sourceGeneration, boolean partyMember) {
		final long source = (long) sourceGeneration << 32 | Integer.toUnsignedLong(sourceObjectId);
		if (!(CWorld.getInstance().findObjectBySmartId(source) instanceof User caster)
				|| caster.isLogoutStarted() || victim.isDead() || victim.isLogoutStarted()
				|| caster.getMap() != victim.getMap()) return;
		victim.applyArmorBreakFromOwner(durationMs, source);
	}

	private static boolean submitPartyBuff(User caster, int id, int duration, int option, int gfx) {
		if (!submitContextBuff(caster, id, duration, option, gfx, null)) return false;
		final CParty party = caster.getParty();
		if (party == null) return true;
		for (User member : party.getList()) {
			if (member != null && member != caster && member.getMapId() == caster.getMapId()
					&& caster.getTileLineDistance(member) <= PARTY_BUFF_RANGE) {
				submitContextBuff(member, id, duration, option, gfx, party);
			}
		}
		return true;
	}

	static HandlerResult castCubeBuff(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final User caster = su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;
		final int skillId = su.hdSkillId();
		final int iconDuration = durationSecForBuff(su, skillId);
		final int duration = skillBuffDurationSecFromTemplate(skillId, iconDuration);
		return submitPartyBuff(caster, skillId, duration, iconDuration, su.hdSkillCastGfx())
				? HandlerResult.HANDLED : HandlerResult.CONTINUE;
	}

	static void startCubeBuff(User pc, int skillId, int duration, int iconDuration, int gfx,
			boolean partyMember, int icon, int tooltip) {
		final boolean blocked = (skillId == CSkillId.CUBE_RICH && pc.hasSkillEffect(CSkillId.IllUSION_LICH))
				|| (skillId == CSkillId.CUBE_GOLEM && pc.hasSkillEffect(CSkillId.IllUSION_DIAMONDGOLEM));
		if (blocked) return;
		resetEffect(pc, skillId);
		if (skillId == CSkillId.CUBE_OGRE) resetEffect(pc, CSkillId.IllUSION_OGRE);
		if (skillId == CSkillId.CUBE_AVATAR) {
			resetEffect(pc, CSkillId.IllUSION_AVATAR);
		} else {
			pc.applySkillModifierFromOwner(skillId, 0);
			if (skillId == CSkillId.CUBE_RICH) SC_SPMR.send(pc);
			if (skillId == CSkillId.CUBE_GOLEM) SC_OwnCharAttrDef.send(pc);
		}
		if (partyMember) pc._CubeEffect = true;
		pc.send_effect(gfx);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, iconDuration, icon, 10, tooltip, tooltip, 0, true);
	}

	static HandlerResult castDeathHeal(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final CCreature recipient = target != null ? target : su.hdTarget();
		if (!(recipient instanceof User pc)) return HandlerResult.HANDLED;
		final int id = su.hdSkillId();
		final boolean npcCast = id == CSkillId.DEATH_HEAL_Mob || su.hdUser() instanceof CNPC;
		if (npcCast && (pc.hasSkillEffect(CSkillId.DEATH_HEAL)
				|| pc.hasSkillEffect(CSkillId.DEATH_HEAL_Mob))) {
			return HandlerResult.HANDLED_WITHOUT_TIMER;
		}
		final Random random = su.hdRandom();
		final int seconds = random != null ? random.nextInt(10) + 1 : GameRandom.next(1, 10);
		final int originalTimerMs = target == pc ? DurationResolver.INSTANCE.resolveDurationMs(su) : 0;
		// This contextual handler does not use the gfx argument. Carry the NPC
		// origin through the existing owner FIFO, including NPCs using skill 73.
		return submitContextBuff(pc, id, originalTimerMs, seconds, npcCast ? 1 : 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startDeathHeal(User pc, int id, int originalTimerMs, int seconds, int npcCast, boolean partyMember) {
		final int effect = CSkillId.DEATH_HEAL;
		// Several NPCs may have passed the cast check before this owner applied
		// the first effect. Never refresh an active Death Heal with those jobs.
		if ((npcCast != 0 || id == CSkillId.DEATH_HEAL_Mob)
				&& (pc.hasSkillEffect(effect) || pc.hasSkillEffect(CSkillId.DEATH_HEAL_Mob))) {
			return;
		}
		if (pc.hasSkillEffect(effect)) {
			SC_InventoryIcon.icoReset(pc, effect, seconds, false);
			pc.skillEffectRemoveFromOwner(effect, true);
		} else {
			SC_InventoryIcon.icoNew(pc, effect, seconds, false);
		}
		pc.skillEffectSetFromOwner(effect, seconds * 1000);
		SC_SkillSound.send(pc, pc.getId(), 14501);
		SC_SkillSound.broadcastFast(pc, pc.getId(), 14501);
		if (originalTimerMs > 0) pc.skillEffectSetFromOwner(id, originalTimerMs);
	}


	private static HandlerResult onCurePoison(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (target == null) return HandlerResult.NOT_HANDLED;

		target.curePoison();
		return HandlerResult.HANDLED;
	}

	static void startSeonghyeolBuff(User pc, int skillId, int duration) {
		final boolean refreshing = pc.hasSkillEffect(skillId);
		final int handled = pc.ApplyInfectedSkillModifier(skillId, 0);
		if (refreshing) SC_InventoryIcon.icoReset(pc, skillId, 3944, 3600, true);
		else SC_InventoryIcon.icoNew(pc, skillId, 3944, 3600, true);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		SC_OwnCharAttrDef.send(pc);
		SC_SPMR.send(pc);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}

	private static HandlerResult onDetectionLike(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof CNPC)) return HandlerResult.HANDLED;

		final User caster = su.hdPlayer();
		if (caster == null) 
			return HandlerResult.HANDLED;

		final CNPC npc = (CNPC) cha;
		if (npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_SINK) {
			npc.appearOnGround(caster);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onCounterDetection(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final User caster = su.hdPlayer();
		if (caster != null && cha instanceof User && caster.getId() != cha.getId()) {
			su.hdSetCalculatedDamage(CSkillFunc.calcMagicAttackDamage(su, cha, CSkillId.COUNTER_DETECTION));
		} else {
			if (caster != null && cha instanceof CMonster npc
					&& npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_SINK) {
				npc.appearOnGround(caster);
			}
			su.hdSetDamage(0);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onMindBreak(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (target == null) return HandlerResult.NOT_HANDLED;
		if (AreaBasedRule.isSafetyZone(target)) {
			return HandlerResult.HANDLED;
		}
		if (target.getCurrentMp() < 5) {
			return HandlerResult.HANDLED;
		}
		target.setCurrentMp(target.getCurrentMp() - 5);

		su.hdSetDamage(15); 
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onHealFamily(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha instanceof User) {
			final User pc = (User) cha;
			pc.killSkillEffectTimer(CSkillId.WATER_LIFE);
			SC_PacketBox.send(pc, SC_PacketBox.DEL_ICON);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onVampiricTouchLike(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		// Keep the existing instant-handler classification. The target's damage
		// commit now credits HP, including PvP stacking and rejected hits.
		return HandlerResult.HANDLED;
	}

	private static HandlerResult castMonsterBerserkers(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof CNPC npc)) return HandlerResult.HANDLED;
		final int duration = DurationResolver.INSTANCE.resolveDurationMs(cast);
		if (duration <= 0) return HandlerResult.HANDLED_WITHOUT_TIMER;
		return CIOThreadCallback.getInstance().submitNpcBerserkers(npc, duration)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	public static void startNpcBerserkersFromOwner(CNPC npc, int id, int durationMs) {
		npc.setMoveSpeed(1);
		npc.setBraveSpeed(1);
		npc.skillEffectSetFromOwner(id, durationMs);
	}







	private static HandlerResult onElementalSummon(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.NOT_HANDLED;
		final User pc = (User) cha;

		final int attr = pc.getElfAttr();
		if (attr == 0) {
			return HandlerResult.HANDLED;
		}

		if (!canRecallElemental(pc)) {
			SC_ServerMessage.send(pc, 79);
			return HandlerResult.HANDLED;
		}

		int summonCount = countSummons(pc);

		if (summonCount == 1) {
			deleteAllSummons(pc);
			// An unfinished loot transfer keeps the old summon alive.
			summonCount = countSummons(pc);
		}

		if (summonCount != 0) {
			SC_ServerMessage.send(pc, 319);
			return HandlerResult.HANDLED;
		}

		final int skillId = su.hdSkillId();
		final boolean mythPoly = isOneOfSprite(pc.getCurrentSpriteId(), MYTH_SPRITES);

		final int[] candidates = pickElementalCandidates(skillId, mythPoly);
		final int summonId = pickSummonIdByAttr(su.hdRandom(), candidates, attr);

		if (summonId == 0) {
			return HandlerResult.HANDLED;
		}

		final CNPCClassConst npcTemp = CObjectDB.GetNPC(summonId);
		if (npcTemp == null) {
			return HandlerResult.HANDLED;
		}

		new CSummon(npcTemp, pc);
		return HandlerResult.HANDLED;
	}
	
	private static HandlerResult onTeleport(
			CSkillUse su,
			CCreature cha,
			int undeadType,
			Iterator<?> iter) {

		if (!(cha instanceof User)) {
			return HandlerResult.NOT_HANDLED;
		}

		final User pc = (User) cha;

		final int skillId = su.hdSkillId();
		TeleportUseService.handleSkillTeleport(
				pc,
				skillId,
				su.hdBookmarkX(),
				su.hdBookmarkY(),
				su.hdBookmarkMapId()
				);

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onTeleportToMather(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.NOT_HANDLED;
		final User pc = (User) cha;

		if (AreaBasedRule.canEscapeOrGm(pc)) {
			pc.TeleportToLocation(33051, 32337, 4, 5, 169, true, true);
		} else {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			SC_ServerMessage.send(pc, 647);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onBringStone(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.NOT_HANDLED;
		final User pc = (User) cha;

		final int itemObjId = su.hdItemObjId();
		if (itemObjId <= 0) return HandlerResult.HANDLED;

		final CItem item = pc.getInventory().GetByServerID(itemObjId);
		if (item == null || item.getItem() == null) return HandlerResult.HANDLED;

		final int chance = su.hdRandom().nextInt(100) + 1;

		final int dark  = (int) (10 + (pc.getLevel() * 0.8) + (pc.GetTotalStatWis() - 6) * 1.2);
		final int brave = (int) (dark / 2.1);
		final int wise  = (int) (brave / 2.0);
		final int kayser= (int) (wise / 1.9);

		final int itemId = item.getItem().getItemId();

		if (itemId == 40320) {
			pc.getInventory().DeleteItemAmount(item, 1);
			if (dark >= chance) {
				pc.getInventory().CreateOrAddItem(40321, 1);
				SC_ServerMessage.send(pc, 403, "$2475");
			} else {
				SC_ServerMessage.send(pc, 280);
			}
			return HandlerResult.HANDLED;
		}

		if (itemId == 40321) {
			pc.getInventory().DeleteItemAmount(item, 1);
			if (brave >= chance) {
				pc.getInventory().CreateOrAddItem(40322, 1);
				SC_ServerMessage.send(pc, 403, "$2476");
			} else {
				SC_ServerMessage.send(pc, 280);
			}
			return HandlerResult.HANDLED;
		}

		if (itemId == 40322) {
			pc.getInventory().DeleteItemAmount(item, 1);
			if (wise >= chance) {
				pc.getInventory().CreateOrAddItem(40323, 1);
				SC_ServerMessage.send(pc, 403, "$2477");
			} else {
				SC_ServerMessage.send(pc, 280);
			}
			return HandlerResult.HANDLED;
		}

		if (itemId == 40323) {
			pc.getInventory().DeleteItemAmount(item, 1);
			if (kayser >= chance) {
				pc.getInventory().CreateOrAddItem(40324, 1);
				SC_ServerMessage.send(pc, 403, "$2478");
			} else {
				SC_ServerMessage.send(pc, 280);
			}
			return HandlerResult.HANDLED;
		}
		return HandlerResult.HANDLED;
	}


	private static final int MASS_IMMUNE = Integer.MIN_VALUE;

	static HandlerResult castImmuneToHarm(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.NOT_HANDLED;
		final int useType = su.hdSkillUseType();
		final User caster = (useType == CSkillUse.TYPE_NORMAL || useType == CSkillUse.TYPE_SPELLSC)
				&& su.hdUser() instanceof User source ? source : null;
		final int level = caster == null ? 0 : caster.getLevel();
		final int casterId = caster == null ? 0 : caster.getId();
		final int id = CSkillId.IMMUNE_TO_HARM;
		return submitContextBuff(pc, id, durationSecForBuff(su, id), level, casterId, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	public static boolean submitMassImmuneToHarm(User caster, User target, CParty party) {
		return submitContextBuff(target, CSkillId.IMMUNE_TO_HARM, 32,
				caster.getLevel() | MASS_IMMUNE, caster.getId(), party);
	}

	static void startImmuneToHarm(User pc, int skillId, int duration, int casterOptions, int casterId, boolean partyMember) {
		final boolean mass = (casterOptions & MASS_IMMUNE) != 0;
		pc.skillEffectRemoveFromOwner(skillId, true);

		final boolean saint = mass && pc.hasSkillEffect(CSkillId.세인트);
		if (saint) {
			pc.세인트(true);
			SC_SkillSound.send(pc, pc.getId(), 231);
			SC_SkillSound.broadcast(pc, pc.getId(), 231);
		}
		if (!mass) sendSkillSoundOnce(pc, 15959);
		pc.setLastImmuneLevel(casterOptions & Integer.MAX_VALUE, casterId, mass);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, saint ? 2788 : 1562, 10, 966, 314, 315, true);
		if (mass) {
			SC_SkillSound.send(pc, pc.getId(), 21103);
			SC_SkillSound.broadcast(pc, pc.getId(), 21103);
		}
	}

	private static HandlerResult onSummonMonster(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.NOT_HANDLED;
		final User pc = (User) cha;

		// 원본: 이미 SM 상태면 319
		if (pc.isSM()) {
			SC_ServerMessage.send(pc, 319);
			return HandlerResult.HANDLED;
		}

		final boolean canRecall =
				((pc.getMap().isRecallPets() && !pc.isInWarArea()
						&& pc.getMapId() != 781 && pc.getMapId() != 782)
						|| pc.isGm());

		if (!canRecall) {
			SC_ServerMessage.send(pc, 79);
			return HandlerResult.HANDLED;
		}

		if (pc.getInventory().IsEquippedByClassID(20284)) {
			// 원본: summonMonster(pc, _bookmark_x);
			su.hdSummonMonster(pc, su.hdBookmarkX());
		} else {
			final CNPCClassConst npcTemp = CObjectDB.GetNPC(7320137);
			if (npcTemp != null) {
				final CSummon summon = new CSummon(npcTemp, pc);
				summon.setPetcost(0);
			}
		}

		pc.setSM(true);
		return HandlerResult.HANDLED;
	}

	// ===== tame/zombie helpers =====
	private static int calcPetCost(final User pc) {
		if (pc == null) return 0;
		int petcost = 0;
		try {
			for (Object o : pc.getPetList().values()) {
				if (o instanceof CNPC) {
					petcost += ((CNPC) o).getPetcost();
				}
			}
		} catch (Throwable t) {
			// ignore
		}
		return petcost;
	}

	private static int calcRemainingCharisma(final User pc) {
		if (pc == null) return 0;

		int cha = 0;
		try {
			cha = pc.GetTotalStatCha();
			if (pc.isElf()) cha += 12;
			else if (pc.isWizard()) cha += 6;
		} catch (Throwable t) {
			// ignore
		}
		cha -= calcPetCost(pc);
		return cha;
	}

	private static HandlerResult tryCreateSummonByCharisma(
			final User caster,
			final CNPC targetNpc,
			final boolean isZombie
			) {
		if (caster == null || targetNpc == null) return HandlerResult.NOT_HANDLED;

		final int charisma = calcRemainingCharisma(caster);
		if (charisma >= 6) {
			new CSummon(targetNpc, caster, isZombie);
			return HandlerResult.HANDLED;
		} else {
			SC_ServerMessage.send(caster, 319);
			return HandlerResult.HANDLED;
		}
	}

	// ===== TAMING_MONSTER =====
	private static HandlerResult onTamingMonster(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		// 원본: (_calcType==PC_NPC||NPC_NPC) 안에서 monster tamable 일 때만
		final User caster = su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;

		if (!(cha instanceof CMonster)) return HandlerResult.NOT_HANDLED;

		final CMonster mon = (CMonster) cha;
		if (!mon.getNpcTemplate().isTamable()) return HandlerResult.NOT_HANDLED;

		return tryCreateSummonByCharisma(caster, mon, false);
	}

	// ===== CREATE_ZOMBIE =====
	private static HandlerResult onCreateZombie(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final User caster = su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;

		if (!(cha instanceof CMonster)) return HandlerResult.NOT_HANDLED;

		// 원본은 tamable 체크 없이 _targetNpc로 소환(좀비)했는데,
		// 여기선 대상이 monster면 그대로 진행
		final CMonster mon = (CMonster) cha;
		return tryCreateSummonByCharisma(caster, mon, true);
	}

	// ===== WEAK_ELEMENTAL =====
	private static HandlerResult onWeakElemental(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof CMonster)) return HandlerResult.NOT_HANDLED;

		final CNPCClassConst npcTemp = ((CMonster) cha).getNpcTemplate();
		if (npcTemp == null) return HandlerResult.HANDLED;

		final int weakAttr = npcTemp.get_weakAttr();

		// 원본 사운드 그대로
		if ((weakAttr & 1) == 1) SC_SkillSound.broadcastFast(cha, cha.getId(), 2169);
		if ((weakAttr & 2) == 2) SC_SkillSound.broadcastFast(cha, cha.getId(), 2167);
		if ((weakAttr & 4) == 4) SC_SkillSound.broadcastFast(cha, cha.getId(), 2166);
		if ((weakAttr & 8) == 8) SC_SkillSound.broadcastFast(cha, cha.getId(), 2168);

		return HandlerResult.HANDLED;
	}

    public static void startComaRewardFromOwner(User pc, int skillId, int seconds) {
        final boolean large = skillId == CSkillId.COMA_B;
        pc.skillEffectRemoveFromOwner(large ? CSkillId.COMA_A : CSkillId.COMA_B, true);
        if (pc.hasSkillEffect(skillId)) {
            pc.skillEffectSetFromOwner(skillId, seconds * 1000);
        } else {
            CSkillInfo.pumpStartFromOwner(pc, skillId, seconds);
            SC_OwnCharStatus.send(pc);
        }
        final int sound = large ? 7383 : 7382;
        SC_SkillSound.send(pc, pc.getId(), sound);
        SC_SkillSound.broadcast(pc, pc.getId(), sound);
    }

	static void startComa(User pc, int skillId, int duration) {
		pc.applySkillModifierFromOwner(skillId, 0);
		if (skillId == CSkillId.COMA_B) sendSpMr(pc);
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startMiso(User pc, int skillId, int duration) {
		final int icon = switch (skillId) {
			case CSkillId.miso1 -> 4995;
			case CSkillId.miso2 -> 4996;
			case CSkillId.miso3 -> 4997;
			default -> throw new IllegalArgumentException("Unknown Miso buff " + skillId);
		};
		if (pc.hasSkillEffect(skillId)) {
			SC_InventoryIcon.icoReset(pc, skillId, icon, 1800L, true);
		} else {
			if (skillId != CSkillId.miso1) {
				pc.applySkillModifierFromOwner(skillId, 0);
				SC_SPMR.send(pc);
				SC_OwnCharAttrDef.send(pc);
			}
			SC_InventoryIcon.icoNew(pc, skillId, icon, 1800L, true);
		}
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startClanStance(User pc, int skillId, int duration) {
		final var clan = pc.getClan();
		if (clan == null) return;

		final int stance = skillId - CSkillId.CLAN_BUFF1;
		final var blessing = clan.getBlessing();
		if (stance + 1 != blessing.number() || blessing.time() <= 0) return;
		final int buffTime = blessing.time();
		if (stance <= 1) pc.applySkillModifierFromOwner(skillId, 0);
		refreshSkillEffectSecFromOwner(pc, skillId, buffTime);
		if (skillId == CSkillId.CLAN_BUFF2) sendAttrDef(pc);
		SC_ActionUI2.send(pc, 2724 + stance, buffTime, 7, 7233 + 2 * stance, 4650 + stance);
		SC_ServerMessage.send(pc, 4618, clanStanceName(skillId));
		SC_SkillSound.send(pc, pc.getId(), 14482);
	}

	static String clanStanceName(int skillId) {
		return switch (skillId) {
			case CSkillId.CLAN_BUFF1 -> "$22503";
			case CSkillId.CLAN_BUFF2 -> "$22504";
			case CSkillId.CLAN_BUFF3 -> "$22505";
			case CSkillId.CLAN_BUFF4 -> "$22506";
			default -> throw new IllegalArgumentException("Unknown clan stance " + skillId);
		};
	}

	// ===== RETURN_TO_NATURE =====
	private static HandlerResult onReturnToNature(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha instanceof CSummon) {
			final CSummon summon = (CSummon) cha;
			SC_SkillSound.broadcastFast(summon, summon.getId(), 2245);
			summon.returnToNature();
			return HandlerResult.HANDLED;
		}

		final CCreature user = su.hdUser();
		if (user instanceof User) {
			SC_ServerMessage.send(((User) user), 79);
			return HandlerResult.HANDLED;
		}
		return HandlerResult.HANDLED;
	}

	/** Dedicated control effects run only on the recipient's existing controller FIFO. */
	static void startPowerRipFromOwner(User pc, int id, int durationMs,
			int option, int gfx, boolean partyMember) {
		if (durationMs <= 0 || pc.isDead()) return;
		pc.skillEffectSetFromOwner(CSkillId.POWERRIP, durationMs);
		spawnEffectAtTarget(pc, 9415, durationMs);
		SC_Paralysis.send(pc, SC_Paralysis.TYPE_RIP, true);
	}

	static void startDesperadoFromOwner(User pc, int id, int durationMs,
			int attackerLevel, int gfx, boolean partyMember) {
		if (durationMs <= 0 || pc.isDead()) return;
		if (pc.hasSkillEffect(CSkillId.DESPERADO))
			pc.skillEffectRemoveFromOwner(CSkillId.DESPERADO, true);
		pc.Desperadolevel = attackerLevel;
		pc.skillEffectSetFromOwner(CSkillId.DESPERADO, durationMs);
		spawnEffectAtTarget(pc, gfx, durationMs);
		SC_Paralysis.send(pc, SC_Paralysis.TYPE_PERADO, true);
	}

	static void startThunderGrabFromOwner(User pc, int id, int durationMs,
			int option, int gfx, boolean partyMember) {
		if (durationMs <= 0 || pc.isDead()) return;
		pc.skillEffectSetFromOwner(CSkillId.STATUS_FREEZE, durationMs);
		spawnEffectAtTarget(pc, 81182, durationMs);
		sendSkillSoundOnce(pc, 4184);
		SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
	}

	// ===== POWERRIP =====
	static HandlerResult onPowerRip(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (target == null) return HandlerResult.NOT_HANDLED;

		final int dur = SkillUseHelper.pickMillis(SkillUseHelper.GRIP_OFFICIAL);

		if (target instanceof User pc) {
			return submitContextBuff(pc, CSkillId.POWERRIP, dur, 0, 0, null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;

		} else if (target instanceof CMonster
				|| target instanceof CSummon
				
				|| target instanceof CPet) {

			final CNPC npc = (CNPC) target;
			if (!npc.trySetSkillEffect(CSkillId.POWERRIP, dur)) {
				throw new java.util.concurrent.RejectedExecutionException("NPC POWERRIP admission exhausted");
			}
			spawnEffectAtTarget(target, 9415, dur);
			return HandlerResult.HANDLED;
		}

		return HandlerResult.NOT_HANDLED;
	}

	// ===== 인벤 아이콘 + 버프 리프레시(UI 정책 그대로 유지) =====
	private static void refreshInventoryBuffIcon(final User pc, final int skillId, final int durSec) {
		if (pc == null) return;

		if (pc.hasSkillEffect(skillId)) {
			pc.removeSkillEffect(skillId); // 종료(원복) 먼저 태움
			SC_InventoryIcon.icoReset(pc, skillId, durSec, true);
		} else {
			SC_InventoryIcon.icoNew(pc, skillId, durSec, true);
		}
	}

	private static int clampImpactUpByLevel(final int lvl) {
		// 5, lvl>=80이면 5+(lvl-79) 를 5~10으로 clamp
		// => lvl 80=6 ... lvl84=10, 이후 10 고정
		int up = 5;
		if (lvl >= 80) up = 5 + (lvl - 79);
		if (up < 5) up = 5;
		if (up > 10) up = 10;
		return up;
	}

	// =========================
	// IMPACT (파티 시야 18셀 버프)
	// =========================
	static HandlerResult castImpact(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final User caster = su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;
		final int id = CSkillId.IMPACT;
		return submitPartyBuff(caster, id, durationSecForBuff(su, id), clampImpactUpByLevel(caster.getLevel()), 0)
				? HandlerResult.HANDLED : HandlerResult.CONTINUE;
	}

	static void startImpact(User pc, int skillId, int duration, int bonus, int gfx, boolean partyMember) {
		refreshInventoryBuffIcon(pc, skillId, duration);
		pc.applySkillModifierFromOwner(skillId, bonus);
		applySkillEffectSec(pc, skillId, duration);
	}

	static HandlerResult castSleep(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED_WITHOUT_TIMER;
		final int id = su.hdSkillId();
		final int durationMs = DurationResolver.INSTANCE.resolveDurationMs(su);
		if (durationMs <= 0) return HandlerResult.HANDLED_WITHOUT_TIMER;

		if (target instanceof User pc) {
			return submitContextBuff(pc, id, durationMs, 0, 0, null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		}
		if (target instanceof CNPC npc && !npc.trySetSkillEffect(id, durationMs))
			return HandlerResult.HANDLED_WITHOUT_TIMER;
		if (id == CSkillId.FOG_OF_SLEEPING) broadcastSleepSound(target);
		return HandlerResult.HANDLED;
	}

	static void startSleep(User pc, int id, int durationMs, int option, int gfx, boolean partyMember) {
		if (option != 0) {
			if (pc.isDead() || pc.hasSkillEffect(id)) return;
			pc.skillEffectSetFromOwner(id, durationMs);
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_SLEEP, true);
			sendSkillSoundBroadcast(pc, 760);
			return;
		}
		final boolean fog = id == CSkillId.FOG_OF_SLEEPING;
		if (fog) {
			SC_SkillSound.send(pc, pc.getId(), 9218);
			SC_SkillSound.send(pc, pc.getId(), 760);
		}
		SC_Paralysis.send(pc, SC_Paralysis.TYPE_SLEEP, true);
		if (fog) broadcastSleepSound(pc);
		pc.skillEffectSetFromOwner(id, durationMs);
	}

	private static void broadcastSleepSound(CCreature target) {
		SC_SkillSound.broadcastFast(target, target.getId(), 9218);
		SC_SkillSound.broadcastFast(target, target.getId(), 760);
	}

	static HandlerResult castWindShackle(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.HANDLED;
		final int id = su.hdSkillId();
		if (isDragonWindShackle(id) && pc.isDead()) return HandlerResult.CONTINUE;
		return submitContextBuff(pc, id, DurationResolver.INSTANCE.resolveDurationMs(su), su.hdGetBuffIconDuration(), 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	private static boolean isDragonWindShackle(int id) {
		return id == CSkillId.RINDVIOR_WIND_SHACKLE || id == CSkillId.RINDVIOR_WIND_SHACKLE_1
				|| id == CSkillId.DRAKE_WIND_SHACKLE;
	}

	static void startWindShackle(User pc, int id, int durationMs, int iconDuration, int gfx, boolean partyMember) {
		if (isDragonWindShackle(id)) {
			if (pc.isDead()) return;
			pc.skillEffectSetFromOwner(CSkillId.WIND_SHACKLE, 12_000);
			if (pc.getCurrentWeapon() != 88) SC_SkillIconWindShackle.send(pc, pc.getId(), iconDuration);
			sendSkillSoundBroadcast(pc, 1799);
			if (durationMs > 0) pc.skillEffectSetFromOwner(id, durationMs);
		} else {
			SC_SkillIconWindShackle.send(pc, pc.getId(), iconDuration);
			pc.skillEffectSetFromOwner(id, (int) Math.clamp(iconDuration * 1000L, 0, Integer.MAX_VALUE));
			if (durationMs > 0) pc.skillEffectSetFromOwner(id, durationMs);
		}
	}

	private static HandlerResult onTurnUndead(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.HANDLED;

		if (undeadType == 1 || undeadType == 3) {
			su.hdSetDamage(cha.getCurrentHp());

			CCreature target = su.hdTarget();
			if (target instanceof CMonster) {
				CMonster m = (CMonster) target;
				CCreature user = su.hdUser();
				if (user instanceof User) {
					m.setHate(user, 1);
				}
			}
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onManaDrain(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.HANDLED;

		int chance = su.hdRandom().nextInt(5) + 10;

		CCreature user = su.hdUser();
		User pc = su.hdPlayer();
		int drainMana = chance + (user.GetTotalStatInt() / 2);

		if (cha.getCurrentMp() < drainMana) {
			drainMana = cha.getCurrentMp();
		}

		if (user instanceof User) {
			SC_SkillSound.send(pc, pc.getId(), 2171);
			SC_SkillSound.broadcastFast(pc, pc.getId(), 2171);
		} else {
			SC_SkillSound.broadcastFast(user, user.getId(), 2171);
		}

		su.hdSetDrainMana(drainMana);
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onWeaponBreak(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.HANDLED;

		final int calcType = su.hdCalcType();
		if (calcType == su.hdCalcTypePcPc() || calcType == su.hdCalcTypeNpcPc()) {
			if (cha instanceof User) {
				User pc = (User) cha;
				CItem weapon = pc.getWeapon();
				if (weapon != null) {
					CCreature user = su.hdUser();
					int weaponDamage = su.hdRandom().nextInt(user.GetTotalStatInt() / 3) + 1;
					if (pc.getInventory().receiveDamage(weapon, weaponDamage) != null)
						SC_ServerMessage.send(pc, 268, weapon.getLogName());
				}
			}
		} else {
			if (cha instanceof CNPC) {
				((CNPC) cha).setWeaponBreaked(true);
			}
		}
		return HandlerResult.HANDLED;
	}

	static HandlerResult castStatusFreeze(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.HANDLED;
		return submitContextBuff(pc, su.hdSkillId(), DurationResolver.INSTANCE.resolveDurationMs(su), 0, 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startStatusFreeze(User pc, int id, int durationMs, int option, int gfx, boolean partyMember) {
		SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
		if (durationMs > 0) pc.skillEffectSetFromOwner(id, durationMs);
	}

	// =========================
	// GRACE_AVATAR (자기 + 파티 시야 18셀)
	// =========================
	static HandlerResult castGraceAvatar(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final User caster = target instanceof User pc ? pc : su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;
		return submitPartyBuff(caster, CSkillId.GRACE_AVATAR, 15, 0, 0)
				? HandlerResult.HANDLED : HandlerResult.CONTINUE;
	}

	static void startGraceAvatar(User pc, int skillId, int duration, int option, int gfx, boolean partyMember) {
		sendRestatBuffNoti(pc, skillId, duration, 7427, 10, 4734, 4734, 4741, true);
		pc.applySkillModifierFromOwner(skillId, 0);
		applySkillEffectSec(pc, skillId, duration);
		if (partyMember) SC_ServerMessage.send(pc, 4734);
		else sendSkillSoundOnce(pc, 14495);
	}

	static void startResistMagic(User pc, int skillId, int duration) {
		if (duration <= 0) return;
		// The same captured modifier is idempotent. A duration replacement must
		// not issue an expiration message, icon removal or intermediate stats.
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		SC_SPMR.send(pc);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}

	static void startGodBuff(User pc, int skillId, int duration) {
		pc.applySkillModifierFromOwner(skillId, 3);
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startArmorBuff(User pc, int skillId, int iconDuration) {
		final int bonus = switch (skillId) {
			case CSkillId.IRON_SKIN -> -10;
			case CSkillId.FIRE_SHIELD -> -4;
			case CSkillId.BLESSED_ARMOR -> -3;
			default -> throw new IllegalArgumentException("Unknown armor buff " + skillId);
		};
		if (skillId == CSkillId.BLESSED_ARMOR) {
			final int millis = (int) Math.clamp(iconDuration * 1000L, 0, Integer.MAX_VALUE);
			pc.skillEffectRefreshFromOwner(skillId, millis);
			pc.applySkillModifierFromOwner(skillId, bonus);
			sendRestatBuffNoti(pc, skillId, iconDuration, 5316, 5316, 10, 3060, 3060, 2240, true);
			SC_OwnCharStatus.send(pc);
			return;
		}

		pc.applySkillModifierFromOwner(skillId, bonus);
		SC_SkillIconShield.send(pc, -bonus, iconDuration);
		applySkillEffectSec(pc, skillId, iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId));
	}

	static void startPhysicalEnchant(User pc, int skillId, int iconDuration) {
		final boolean dexterity = skillId == CSkillId.PHYSICAL_ENCHANT_DEX;
		// Support grants and ordinary casts share the owner-side exclusion rule.
		SkillUseHelper.deleteRepeatedSkills(pc, skillId);
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		final int duration = iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId);
		if (dexterity) SC_Dexup.send(pc, pc, 5, duration);
		else SC_Strup.send(pc, pc, 5, duration);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}



	/** REDUCE_WEIGHT / DECREASE_WEIGHT 공용 */
	static void startFixedCombatBuff(User pc, int skillId, int duration) {
		pc.applySkillModifierFromOwner(skillId, 0);
		switch (skillId) {
		case CSkillId.BURNING_WEAPON -> SC_SkillIconAura.send(pc, 162, duration);
		case CSkillId.STORM_EYE -> SC_SkillIconAura.send(pc, 155, duration);
		case CSkillId.STORM_SHOT -> SC_SkillIconAura.send(pc, 165, duration);
		case CSkillId.EARTH_GUARDIAN -> SC_SkillIconShield.send(pc, 7, duration);
		default -> { }
		}
		applySkillEffectSec(pc, skillId, duration > 0 ? duration : durationSecForBuff(null, skillId));
	}





	static void startBraveSpeed(User pc, int skillId, int duration) {
		final boolean bloodLust = skillId == CSkillId.BLOOD_LUST;
		pc.setBraveSpeed(bloodLust ? 1 : 4);
		sendBraveMode(pc, bloodLust ? 6 : 4, duration);
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startBraveVisual(User pc, int skillId, int iconDuration) {
		final int mode = switch (skillId) {
			case CSkillId.HURRICANE -> 9;
			default -> 1;
		};
		final int duration = iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId);
		// Client icon and speed-mode duration must match the installed timer.
		sendBraveMode(pc, mode, duration);
		if (skillId == CSkillId.DANCING_BLADES) SC_SkillIconAura.send(pc, 154, duration);
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startFocusWave(User pc, int skillId, int iconDuration) {
		if (!pc.isElf()) return;
		final int duration = iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
		pc.startFocusWaveFromOwner();
		sendBraveMode(pc, 10, duration);
	}

	private static void sendBraveMode(User pc, int mode, int duration) {
		SC_SkillBrave.send(pc, pc.getId(), mode, duration);
		SC_SkillBrave.broadcastFast(pc, pc.getId(), mode, 0);
	}

	static HandlerResult castBlind(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.HANDLED;
		final int durationMs = DurationResolver.INSTANCE.resolveDurationMs(su);
		return submitContextBuff(pc, su.hdSkillId(), durationMs, su.hdStatusFloatingEye(), 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startBlind(User pc, int id, int durationMs, int floatingEyeId, int gfx, boolean partyMember) {
		if (durationMs <= 0) return;
		final boolean wasDetected = pc.canDetectInvisible();
		pc.skillEffectSetFromOwner(id, durationMs);
		// The detection predicate reads the installed effect. Publish the mode first.
		final boolean detected = pc.canDetectInvisible();
		SC_CurseBlind.send(pc, detected ? SC_CurseBlind.BLIND_CHARACTER_ONLY : SC_CurseBlind.BLIND_ON);
		if (!wasDetected && detected) pc.showFloatingEyeToInvis();
	}



    static HandlerResult castNpcStrikerGale(CSkillUse su, CCreature target,
            int undeadType, Iterator<?> targets) {
        if (!(su.hdUser() instanceof CNPC) || !(target instanceof User pc)
                || !canApplyNpcStrikerGale(pc)) return HandlerResult.HANDLED_WITHOUT_TIMER;
        final int duration = su.exSkill().getBuffDuration();
        if (duration <= 0) return HandlerResult.HANDLED_WITHOUT_TIMER;
        return submitContextBuff(pc, CSkillId.NPC_STRIKER_GALE, duration, 0, su.exSkill().getCastGfx(), null)
                ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
    }

    private static boolean canApplyNpcStrikerGale(User pc) {
        return !pc.isDead() && pc.getCurrentHp() > 0 && !pc.isLogoutStarted()
                && !pc.hasSkillEffect(CSkillId.STRIKER_GALE)
                && !pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)
                && !pc.hasSkillEffect(CSkillId.ICE_LANCE);
    }

    static void startNpcStrikerGaleFromOwner(User pc, int skillId, int duration, int option, int gfx,
            boolean partyMember) {
        if (skillId != CSkillId.NPC_STRIKER_GALE || duration <= 0 || !canApplyNpcStrikerGale(pc)) return;
        // Share the canonical effect (including removal, login and ER calculation),
        // not the player cast definition. Owner serialization prevents refresh races.
        final int effect = CSkillId.STRIKER_GALE;
        pc.skillEffectSetFromOwner(effect, Math.clamp(duration * 1000L, 0, Integer.MAX_VALUE));
        if (!pc.hasSkillEffect(effect)) return;
        sendRestatBuffNoti(pc, effect, duration, 2357, 10, 1084, 1084, 2200, false);
        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
        SC_OwnCharStatus.send(pc);
        // Keep the modern buff notification on the victim. The legacy self effect
        // may also generate a client-side message; keep the visual for other viewers.
        if (gfx > 0) SC_SkillSound.broadcastFast(pc, pc.getId(), gfx);
    }

    static HandlerResult castNpcDisease(CSkillUse su, CCreature target,
            int undeadType, Iterator<?> targets) {
        if (!(su.hdUser() instanceof CNPC) || !(target instanceof User pc)
                || pc.isDead() || pc.getCurrentHp() <= 0 || pc.isLogoutStarted()
                || CSkillInfo.hasDiseaseEffect(pc)) {
            return HandlerResult.HANDLED_WITHOUT_TIMER;
        }
        final int duration = Math.clamp(su.exSkill().getBuffDuration() * 1000L, 0, Integer.MAX_VALUE);
        if (duration == 0) return HandlerResult.HANDLED_WITHOUT_TIMER;
        return submitContextBuff(pc, CSkillId.NPC_DISEASE, duration, 0, su.exSkill().getCastGfx(), null)
                ? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
    }

    static void startNpcDiseaseFromOwner(User pc, int skillId, int duration, int option, int gfx,
            boolean partyMember) {
        if (skillId != CSkillId.NPC_DISEASE || duration <= 0 || pc.isDead()
                || pc.getCurrentHp() <= 0 || pc.isLogoutStarted() || CSkillInfo.hasDiseaseEffect(pc)) return;
        // A separate NPC cast definition shares the existing disease lifetime, stat
        // source and removal/restore handler. Concurrent accepted casts cannot stack it.
        final int effect = CSkillId.DISEASE;
        try {
            pc.skillEffectSetFromOwner(effect, duration);
            CSkillInfo.applyFixedModifierFromOwner(pc, effect);
        } catch (RuntimeException | Error failure) {
            pc.skillEffectRemoveFromOwner(effect, true);
            pc.removeSkillModifierFromOwner(effect);
            throw failure;
        }
        SC_OwnCharAttrDef.send(pc);
        if (gfx > 0) sendSkillSoundBroadcast(pc, gfx);
    }

	static void startDisease(User pc, int skillId, int duration) {
		if (duration < 0) {
			// The desert NPC version reduces weapon damage instead of accuracy.
			pc.applySkillModifierFromOwner(skillId, -6L << 32);
			applySkillEffectSec(pc, skillId, -duration);
		} else {
			startCommonStatBuff(pc, skillId, duration);
		}
	}


	static void startCommonStatBuff(User pc, int skillId, int duration) {
		if (duration <= 0) return;
		// Replacing the recorded source is idempotent; the common timer keeps its refresh policy.
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		applySkillEffectSec(pc, skillId, duration);
		switch (skillId) {
		case CSkillId.RESIST_ELEMENTAL, CSkillId.ELEMENTAL_PROTECTION,
			 CSkillId.MIRROR_IMAGE, CSkillId.UNCANNY_DODGE -> SC_OwnCharAttrDef.send(pc);
		case CSkillId.INSIGHT, CSkillId.PANIC -> pc.resetBaseMr();
		default -> { }
		}
	}



	static HandlerResult castInvisibility(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.NOT_HANDLED;
		if (pc.is_combat_field() || CCastleSiegeManager.isNearActiveGuardianTower(pc)) return HandlerResult.RETURN;
		final int id = cast.hdSkillId();
		return submitContextBuff(pc, id, durationSecForBuff(cast, id), 0, 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startInvisibility(User pc, int id, int duration, int option, int gfx, boolean partyMember) {
		if (pc.is_combat_field() || CCastleSiegeManager.isNearActiveGuardianTower(pc)) return;
		if (id == CSkillId.BLIND_HIDING && pc.hasSkillEffect(id)) {
			pc.delBlindHiding();
			return;
		}
		if (pc.getDollList() != null) {
			for (Object doll : pc.getDollList().values()) {
				if (doll instanceof CMagicDoll active) active.deleteDoll(false);
			}
		}
		applySkillEffectSec(pc, id, duration);
		SC_Invis.send(pc, pc.getId(), 1);
		SC_Invis.broadcastFast(pc, pc.getId(), 1);
		NpcEventFactory.onPlayerInvisibility(pc);
	}


	static void startNormalBlessing(User pc, int skillId, int duration) {
		if (duration <= 0) return;
		pc.applySkillModifierFromOwner(skillId, 0);
		applySkillEffectSec(pc, skillId, duration);
	}

	private static HandlerResult onAreaOfSilenceSound(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.HANDLED;
		User pc = (User) cha;

		SC_SkillSound.send(pc, pc.getId(), 10708);
		SC_SkillSound.broadcastFast(pc, pc.getId(), 10708);
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onBossCounterBarrierEffect(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (!(cha instanceof User)) return HandlerResult.HANDLED;
		User pc = (User) cha;

		pc.send_effect(10709);
		return HandlerResult.HANDLED;
	}





	static void startBerserkers(User pc, int skillId, int duration) {
        if (duration == 0) return;
        final boolean support = duration < 0;
        if (support) resetEffect(pc, skillId);
        final int millis = (int) Math.min(Integer.MAX_VALUE, Math.abs((long) duration) * 1000L);
        pc.applyBerserkersFromOwner(millis, support);
        if (support) SC_OwnCharAttrDef.send(pc);
	}



	static void startClearMind(User pc, int skillId, int durSec) {
		if (durSec <= 0) return;
		resetEffect(pc, skillId);
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		applySkillEffectSec(pc, skillId, durSec);

		// on_icon=745, off_icon=5279 (서로 다름)
		sendRestatBuffNotiDualIcon(
				pc,
				CSkillId.CLEAR_MIND,
				durSec,
				745,    // on icon
				5279,   // off icon
				10,     // priority
				861,    // tooltip
				861,    // new
				0,      // end 없음
				true
				);
	}




	static void startMeleeBuff(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		if (skillId == CSkillId.GLOWING_AURA) {
			SC_SkillIconAura.send(pc, 113, duration);
			applySkillEffectSec(pc, skillId, duration > 0 ? duration : durationSecForBuff(null, skillId));
			return;
		}

		applySkillEffectSec(pc, skillId, duration);
		if (skillId == CSkillId.IllUSION_OGRE) {
			sendRestatBuffNoti(pc, skillId, duration, 3117, 10, 1340, 1366, 2212, true);
		} else if (skillId == CSkillId.ENCHANT_ACURUCY) {
			SC_SystemMessage.send(pc, "인챈트 어큐러시: 근거리 명중+5");
			sendRestatBuffNoti(pc, skillId, duration, 9487, 10, 5888, 0, 0, true);
		}
	}

	static void startShiningShield(User pc, int skillId, int iconDuration) {
		final boolean shining = skillId == CSkillId.SHINING_AURA;
		pc.applySkillModifierFromOwner(skillId, shining ? -8 : -2);
		SC_OwnCharAttrDef.send(pc);
		if (shining) SC_SkillIconAura.send(pc, 114, iconDuration);
		else SC_SkillIconShield.send(pc, 2, iconDuration);
		int duration = iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}

	static void startBraveAura(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		SC_SkillIconAura.send(pc, 116, duration);
		applySkillEffectSec(pc, skillId, duration > 0 ? duration : durationSecForBuff(null, skillId));
	}

	static void startShadowArmor(User pc, int skillId, int duration) {
		if (duration <= 0) return;
		pc.applySkillModifierFromOwner(skillId, 5L << 32);
		SC_SPMR.send(pc);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}

	static void startDressStatBuff(User pc, int skillId, int iconDuration) {
		final boolean dexterity = skillId == CSkillId.DRESS_DEXTERITY;
		pc.applySkillModifierFromOwner(skillId, dexterity ? 3 << 8 : 3);
		if (dexterity) SC_Dexup.send(pc, pc, 2, iconDuration);
		else SC_Strup.send(pc, pc, 2, iconDuration);
		final int duration = iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}


	static HandlerResult onDesperado(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final CCreature user = su.hdUser();
		final User player = su.hdPlayer();
		final CCreature target = (cha != null ? cha : su.hdTarget());

		if (user == null || target == null) return HandlerResult.NOT_HANDLED;

		int shockDur = SkillUseHelper.pickMillis(SkillUseHelper.DEPE_OFFICIAL);
		int effectNpcId = 9416;

		if (player != null && player.isPassive(PassiveID.DESPERADO_ABSOLUTE.toInt())) {		
			int bonusTime = SkillUseHelper.pickMillis(SkillUseHelper.BOUNS);
			shockDur += bonusTime;
			effectNpcId = 9418;
		}

		su.hdSetShockStunDuration(shockDur);

		if (target instanceof User pc) {
			return submitContextBuff(pc, CSkillId.DESPERADO, shockDur,
					user.getLevel(), effectNpcId, null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		} else if (target instanceof CMonster
				|| target instanceof CSummon
				
				|| target instanceof CPet) {

			CNPC npc = (CNPC) target;
			if (!npc.trySetSkillEffect(CSkillId.DESPERADO, shockDur)) {
				throw new java.util.concurrent.RejectedExecutionException("NPC DESPERADO admission exhausted");
			}
			spawnEffectAtTarget(target, effectNpcId, shockDur);
		} else {
			spawnEffectAtTarget(target, effectNpcId, shockDur);
		}

		return HandlerResult.HANDLED;
	}

	static HandlerResult onThunderGrab(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		if (cha == null) return HandlerResult.NOT_HANDLED;

		final User player = su.hdPlayer();
		// 확률 판정
		boolean ok = false;
		try {
			ok = CSkillFunc.calcProbabilityMagic(su, cha, su.hdSkillId());
		} catch (Throwable ignore) {
		}
		if (!ok) return HandlerResult.HANDLED;

		int shockDur = SkillUseHelper.pickMillis(SkillUseHelper.DEPE_OFFICIAL);

		if (player != null && player.isPassive(PassiveID.THUNDER_GRAP_BRAVE.toInt())) {		
			int bonusTime = SkillUseHelper.pickMillis(SkillUseHelper.BOUNS);
			shockDur += bonusTime;
		}
		// PC
		if (cha instanceof User pc) {
			return submitContextBuff(pc, CSkillId.THUNDER_GRAB, shockDur, 0, 0, null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		}

		// NPC/소환/펫/동료
		if (cha instanceof CMonster || cha instanceof CSummon  || cha instanceof CPet) {
			final CNPC npc = (CNPC) cha;

			if (!npc.trySetSkillEffect(CSkillId.STATUS_FREEZE, shockDur)) {
				throw new java.util.concurrent.RejectedExecutionException("NPC STATUS_FREEZE admission exhausted");
			}
			spawnEffectAtTarget(cha, 81182, shockDur);
			sendSkillSoundBroadcast(npc, 4184);
			return HandlerResult.HANDLED;
		}

		return HandlerResult.NOT_HANDLED;
	}

	// =========================
	//  REMOVE_CURSE
	// =========================
	private static HandlerResult onRemoveCurse(
	        CSkillUse su,
	        CCreature cha,
	        int undeadType,
	        Iterator<?> iter) {

	    if (cha == null) {
	        return HandlerResult.NOT_HANDLED;
	    }

	    cha.curePoison();

	    if (cha.hasSkillEffect(CSkillId.STATUS_CURSE_PARALYZING)
	            || cha.hasSkillEffect(CSkillId.STATUS_CURSE_PARALYZED)
	            || cha.hasSkillEffect(CSkillId.ANTA_MESSAGE_1)
	            || cha.hasSkillEffect(CSkillId.ANTA_MESSAGE_6)
	            || cha.hasSkillEffect(CSkillId.ANTA_MESSAGE_7)
	            || cha.hasSkillEffect(CSkillId.ANTA_MESSAGE_8)
	            || cha.hasSkillEffect(CSkillId.OMAN_STUN)
	            || cha.hasSkillEffect(CSkillId.Maeno_STUN)) {
	        cha.cureParalaysis();
	    }

	    // Both removable blind sources may coexist. Let each source's owner
	    // expiry handler restore sight only when the last blind source is gone.
	    if (cha.hasSkillEffect(CSkillId.CURSE_BLIND)) {
	        cha.removeSkillEffect(CSkillId.CURSE_BLIND);
	    }
	    if (cha.hasSkillEffect(CSkillId.DARKNESS)) {
	        cha.removeSkillEffect(CSkillId.DARKNESS);
	    }

	    return HandlerResult.HANDLED;
	}

	private static HandlerResult castFreeze(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED_WITHOUT_TIMER;
		final int id = cast.hdSkillId();
		final boolean ice = id == CSkillId.ICE_LANCE;
        final int type = cast.exSkill().getType();
        final boolean alreadyRolled = type == CSkillData.TYPE_CURSE || type == CSkillData.TYPE_PROBABILITY;
		if (ice && !alreadyRolled && !CSkillFunc.calcProbabilityMagic(cast, target, id))
            return HandlerResult.HANDLED_WITHOUT_TIMER;
		int duration = DurationResolver.INSTANCE.resolveDurationMs(cast);
		final int visual = ice ? (int) Math.clamp(cast.hdGetBuffIconDuration() * 1000L, 0, Integer.MAX_VALUE) : 0;
        if (target instanceof User && duration <= 0) {
            if (ice) return HandlerResult.HANDLED_WITHOUT_TIMER;
            duration = SkillUseHelper.pickMillis(SkillUseHelper.EARTH_BIND_DUR);
            cast.hdSetEarthBindDuration(duration);
        }
		if (target instanceof CNPC npc) {
			final int fallback = ice ? visual : SkillUseHelper.pickMillis(SkillUseHelper.EARTH_BIND_DUR);
			final int npcDuration = duration > 0 ? duration : fallback;
			if (!canFreezeNpc(npc) || npcDuration <= 0 || !npc.trySetSkillEffect(id, npcDuration))
				return HandlerResult.HANDLED_WITHOUT_TIMER;
		}
		if (ice) spawnEffectAtTarget(target, 81168, visual > 0 ? visual : duration);
		sendFreeze(target);
		return HandlerResult.HANDLED;
	}

	private static boolean canFreezeNpc(CNPC target) {
		return target instanceof CMonster || target instanceof CSummon
				 || target instanceof CPet;
	}

	private static void sendFreeze(CCreature target) {
		if (target instanceof User pc) {
			SC_Poison.send(pc, pc.getId(), 2);
			SC_Poison.broadcastFast(pc, pc.getId(), 2);
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_FREEZE, true);
		} else if (target instanceof CNPC) {
			SC_Poison.broadcastFast(target, target.getId(), 2);
		}
	}

	private static HandlerResult onDgUiAndKill(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final CCreature user = su.hdUser();
		final User player = su.hdPlayer();

		if (user instanceof CNPC) {
			final CNPC npc = (CNPC) user;
			SC_NpcChatPacket.broadcastNpcFast(npc, npc, "$3717", 0);
		} else if (player != null) {
			SC_ChatPacket.broadcastComplex0(player, "$3717", 0);
		}

		if (cha != null) {
			su.hdSetDamage(cha.getCurrentHp());
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult onTeleportFront5(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		// 10057 : 타겟 앞 5칸 소환
		if (cha == null) return HandlerResult.HANDLED;
		final CCreature user = su.hdUser();
		if (user == null) return HandlerResult.HANDLED;

		CCharacterTeleport.teleportToTargetFront(cha, user, 5, true);
		return HandlerResult.HANDLED;
	}


	public static void notifyCashScrollStats(User pc, int id) {
		switch (id) {
		case CSkillId.STATUS_CASHSCROLL -> {
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
			if (pc.isInParty()) pc.getParty().refreshPartyMemberStatus(pc);
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		}
		case CSkillId.STATUS_CASHSCROLL2 -> SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		case CSkillId.STATUS_CASHSCROLL3, CSkillId.STATUS_CASHSCROLL4 -> SC_SPMR.send(pc);
		default -> { }
		}
	}

	static void startNpcBloodBuff(User pc, int skillId, int duration) {
		final boolean showDefense = skillId == CSkillId.BUFF_SAEL || skillId == CSkillId.BUFF_GUNTER;
		final int handled = pc.ApplyInfectedSkillModifier(skillId, 0);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		if (showDefense) SC_OwnCharAttrDef.send(pc);
		SC_SPMR.send(pc);
		if (showDefense) refreshSkillEffectSecFromOwner(pc, skillId, duration);
		else applySkillEffectSec(pc, skillId, duration);
	}

	private static HandlerResult castMovementSpeed(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		final int id = cast.hdSkillId();
		final boolean greater = id == CSkillId.GREATER_HASTE;
		if (target == null || (greater && !(target instanceof User))) return HandlerResult.NOT_HANDLED;
		final User pc = target instanceof User player ? player : null;
		if (pc != null && pc.getHasteItemEquipped() > 0)
			return id == CSkillId.HASTE ? HandlerResult.HANDLED : HandlerResult.CONTINUE;

		final int speed = target.getMoveSpeed();
		final int duration = durationSecForBuff(cast, id);
		if (id != CSkillId.HASTE && !greater) {
			if (speed == 0) {
				target.setMoveSpeed(2);
				if (pc != null) SC_SkillHaste.send(pc, pc.getId(), 2, duration);
				SC_SkillHaste.broadcastFast(target, target.getId(), 2, duration);
			} else if (speed == 1 && cancelOpposingSpeed(target, id, MovementSpeedEffects.activeHaste(target, 0))) {
				return HandlerResult.CONTINUE;
			}
			return HandlerResult.HANDLED;
		}

		if (speed == 2) {
			final boolean removed = cancelOpposingSpeed(target, id, MovementSpeedEffects.activeSlow(target, 0));
			return greater && removed ? HandlerResult.CONTINUE : HandlerResult.HANDLED;
		}
		target.setMoveSpeed(1);
		if (pc != null) SC_SkillHaste.send(pc, pc.getId(), 1, duration);
		SC_SkillHaste.broadcastFast(target, target.getId(), 1, 0);
		if (greater) applySkillEffectSec(pc, id, duration);
		return HandlerResult.HANDLED;
	}

	private static boolean cancelOpposingSpeed(CCreature target, int incoming, int opposing) {
		if (opposing == 0) return false;
		target.removeSkillEffect(opposing);
		target.removeSkillEffect(incoming);
		return true;
	}

	static void startDragonMaan(User pc, int skillId, int duration) {
		pc.applySkillModifierFromOwner(skillId, 0);
		if (hasDragonMaanSpellPower(skillId)) sendSpMr(pc);
		applySkillEffectSec(pc, skillId, duration);
	}

	static boolean hasDragonMaanSpellPower(int skillId) {
		return skillId == CSkillId.LIND_MAAN || skillId == CSkillId.SHAPE_MAAN || skillId == CSkillId.LIFE_MAAN;
	}


	static void startDragonBlood(User pc, int skillId, int duration) {
		if (pc.hasSkillEffect(skillId)) pc.removeSkillEffect(skillId);
		pc.applySkillModifierFromOwner(skillId, 0);
		sendOwnStatus(pc);
		sendDragonBloodIcon(pc, dragonBloodIcon(skillId), Math.max(1, duration / 60));
		applySkillEffectSec(pc, skillId, duration);
	}

	static int dragonBloodIcon(int skillId) {
		return switch (skillId) {
			case CSkillId.ANTA_BUFF -> 82;
			case CSkillId.FAFU_BUFF -> 85;
			case CSkillId.RIND_BUFF -> 88;
			default -> throw new IllegalArgumentException("Unknown dragon blood effect " + skillId);
		};
	}

	private static void sendOwnStatus(User pc) {
		try { SC_OwnCharStatus.send(pc); } catch (Throwable ignore) {}
	}

	private static void sendDragonBloodIcon(User pc, int iconId, int minutes) {
		try { SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, iconId, minutes); } catch (Throwable ignore) {}
	}

	/** Keep the original 2-6 tick distribution; begin generation on the victim owner. */
	static void startTomahawkFromOwner(User pc, int id, int ticks,
			int casterLevel, int casterId, boolean partyMember) {
		if (pc.isDead() || ticks < 2 || ticks > 6 || casterLevel <= 0) return;
		TomahawkBleedService.getInstance().startResolvedFromOwner(
				pc, casterId, casterLevel, ticks);
	}

	/**
	 * 토마호크:
	 */
	static HandlerResult onTomahawk(CSkillUse su, CCreature cha, int undeadType, Iterator<?> iter) {
		final User caster = su.hdPlayer();
		if (caster == null) return HandlerResult.NOT_HANDLED;

		final CCreature target = (cha != null ? cha : su.hdTarget());
		if (target == null) return HandlerResult.NOT_HANDLED;

		// Keep TYPE_ATTACK and its cast animation. Only an admitted FEAR roll
		// may start or replace the victim's bleed generation.
		if (!CSkillFunc.calcProbabilityMagic(su, cha, CSkillId.TOMAHAWK)) {
			return HandlerResult.HANDLED_WITHOUT_TIMER;
		}

		if (target instanceof User pc) {
			final int ticks = 2 + su.hdRandom().nextInt(5);
			return submitContextBuff(pc, CSkillId.TOMAHAWK, ticks,
					caster.getLevel(), caster.getId(), null)
					? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
		}
		TomahawkBleedService.getInstance().start(su, caster, target);
		return HandlerResult.HANDLED;
	}

	static void startTimedInventoryIcon(User pc, int skillId, int duration) {
		if (pc.hasSkillEffect(skillId)) {
			pc.removeSkillEffect(skillId);
			SC_InventoryIcon.icoReset(pc, skillId, duration, true);
		} else {
			SC_InventoryIcon.icoNew(pc, skillId, duration, true);
		}
		applySkillEffectSec(pc, skillId, duration);
		if (skillId == CSkillId.TITANL_RISING) pc.setRisingUp(5 + Math.clamp(pc.getLevel() - 60, 1, 5));
	}



	static void startFeatherBuff(User pc, int skillId, int duration) {
		final int reduction = switch (skillId) {
			case CSkillId.FEATHER_BUFF_A -> 3;
			case CSkillId.FEATHER_BUFF_B -> 2;
			default -> 0;
		};
		final int handled = pc.ApplyInfectedSkillModifier(skillId, reduction);
		if (reduction != 0) sendSpMr(pc);
		else sendAttrDef(pc);
		if (skillId != CSkillId.FEATHER_BUFF_D) {
			pc.SendPartyStatusUpdate(handled);
			pc.SendUserHPInfo(handled);
			pc.SendUserMPInfo(handled);
		}
		applySkillEffectSec(pc, skillId, duration);
	}

	// ===== helpers (CSkillEffectActivation 안에 같이 둬도 되고 Helper 클래스로 빼도 됨) =====

	private static void sendSpMr(User pc) {
		try {
			SC_SPMR.send(pc);
		} catch (Throwable ignore) {}
	}

	private static void sendAttrDef(User pc) {
		try {
			SC_OwnCharAttrDef.send(pc);
		} catch (Throwable ignore) {}
	}

	static void startEvasionBuff(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		CSkillInfo.applyFixedModifierFromOwner(pc, skillId);
		SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
		applySkillEffectSec(pc, skillId, duration);

		switch (skillId) {
		case CSkillId.DRESS_EVASION -> sendEvasionIcon(pc, skillId, duration, 1608, 970, 2176);
		case CSkillId.AQUA_PROTECTER -> sendEvasionIcon(pc, skillId, duration, 2342, 1085, 2201);
		case CSkillId.SOLID_CARRIAGE -> sendEvasionIcon(pc, skillId, duration, 2351, 1087, 2203);
		case CSkillId.FREEZEENG_ARMOR -> sendEvasionIcon(pc, skillId, duration, 9490, 5889, 0);
		case CSkillId.SHINING_ARMOR -> sendEvasionIcon(pc, skillId, duration, 9483, 5892, 0);
		}
	}

	private static void sendEvasionIcon(User pc, int skillId, int duration,
			int icon, int statusMessage, int endMessage) {
		sendRestatBuffNoti(pc, skillId, duration, icon, icon, 10, statusMessage, statusMessage, endMessage, true);
	}

	// =========================
	// helpers
	// =========================
	static void startInventoryIconTimer(User pc, int skillId, int duration) {
		resetEffect(pc, skillId);
		applySkillEffectSec(pc, skillId, duration);
		sendIvenBuffIcon(pc, skillId, duration);
	}

	private static int weaponType1(final User pc) {
		if (pc == null) return -1;
		if (pc.getWeapon() == null || pc.getWeapon().getItem() == null) return -1;
		return CTransformCombatData.weaponAction(pc, pc.getWeapon());
	}

	private static boolean isOneOf(int v, int... arr) {
		for (int a : arr) if (v == a) return true;
		return false;
	}

	static int durationSecForBuff(final CSkillUse su, final int skillId) {
		int d = 0;
		if (su != null) d = su.hdGetBuffIconDuration();
		if (d > 0) return d;

		try {
			final CSkillData t = CSkillDB.getInstance().getTemplate(skillId);
			if (t != null && t.getBuffDuration() > 0) return t.getBuffDuration();
		} catch (Throwable ignore) {
		}

		return 1;
	}

	static void applySkillEffectSec(final User pc, final int skillId, final int durSec) {
		if (pc == null) return;
		if (durSec <= 0) return;
		pc.setSkillEffect(skillId, (int) Math.min(Integer.MAX_VALUE, durSec * 1000L));
	}

	private static void refreshSkillEffectSecFromOwner(User pc, int skillId, int duration) {
		if (duration > 0) pc.skillEffectRefreshFromOwner(skillId, (int) Math.min(Integer.MAX_VALUE, duration * 1000L));
	}

	private static void sendRestatBuffNoti(
			final User pc,
			final int spellId,
			final int durSec,
			final int iconId,
			final int iconPriority,
			final int tooltipStrId,
			final int newStrId,
			final int endStrId,
			final boolean isGood
			) {
		sendRestatBuffNoti(pc, spellId, durSec, iconId, iconId, iconPriority, tooltipStrId, newStrId, endStrId, isGood);
	}

	static void startNoticeTimer(User pc, int skillId, int duration,
			int icon, int priority, int tooltip, int startMessage, int endMessage, boolean statModifier) {
		resetEffect(pc, skillId);
		if (statModifier) pc.applySkillModifierFromOwner(skillId, 0);
		applySkillEffectSec(pc, skillId, duration);
		sendRestatBuffNoti(pc, skillId, duration, icon, icon, priority, tooltip, startMessage, endMessage, skillId != CSkillId.STRIKER_GALE);
	}

	private static void sendRestatBuffNoti(
			final User pc,
			final int spellId,
			final int durSec,
			final int onIconId,
			final int offIconId,
			final int iconPriority,
			final int tooltipStrId,
			final int newStrId,
			final int endStrId,
			final boolean isGood
			) {
		if (pc == null) return;

		l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
		int notiWire_spellId = 0;
		int notiWire_duration = 0;
		l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eDurationShowType notiWire_durationShowType = null;
		int notiWire_onIconId = 0;
		int notiWire_offIconId = 0;
		int notiWire_iconPriority = 0;
		int notiWire_tooltipStrId = 0;
		int notiWire_newStrId = 0;
		int notiWire_endStrId = 0;
		boolean notiWire_isGood = false;
		int notiWire_bit = 0;


		{ notiWire_bit |= 1; notiWire_notiType = eNotiType.RESTAT; }
		{ notiWire_bit |= 2; notiWire_spellId = spellId; }
		{ notiWire_bit |= 4; notiWire_duration = durSec; }
		{ notiWire_bit |= 8; notiWire_durationShowType = eDurationShowType.TYPE_EFF_AUTO_DAY_HOUR_MIN_SEC; }

		{ notiWire_bit |= 16; notiWire_onIconId = onIconId; }
		{ notiWire_bit |= 32; notiWire_offIconId = offIconId; }

		if (iconPriority > 0) { notiWire_bit |= 64; notiWire_iconPriority = iconPriority; }

		if (tooltipStrId > 0) { notiWire_bit |= 128; notiWire_tooltipStrId = tooltipStrId; }
		if (newStrId > 0)     { notiWire_bit |= 256; notiWire_newStrId = newStrId; }
		if (endStrId > 0)     { notiWire_bit |= 512; notiWire_endStrId = endStrId; }

		{ notiWire_bit |= 1024; notiWire_isGood = isGood; }
		SC_SPELL_BUFF_NOTI.sendFields(
		        pc, notiWire_notiType, notiWire_spellId, notiWire_duration, notiWire_durationShowType, notiWire_onIconId,
		        notiWire_offIconId, notiWire_iconPriority, notiWire_tooltipStrId, notiWire_newStrId, notiWire_endStrId,
		        notiWire_isGood, 0, 0, 0, notiWire_bit);
	}

	private static void sendRestatBuffNotiDualIcon(
			final User pc,
			final int spellId,
			final int durSec,
			final int onIconId,
			final int offIconId,
			final int iconPriority,
			final int tooltipStrId,
			final int newStrId,
			final int endStrId,
			final boolean isGood
			) {
		if (pc == null) return;
		sendRestatBuffNoti(pc, spellId, durSec, onIconId, offIconId, iconPriority, tooltipStrId, newStrId, endStrId, isGood);
	}

private static void sendIvenBuffIcon(final User pc, final int skillId, final int durSec) {
		if (pc == null) return;

		SC_IvenBuffIcon.send(pc, skillId, true, 0, durSec);
	}



	// =====================================================
	// 원본 CSkillUse 누락 이관 handlers
	// 기존 handler 본문은 수정하지 않음
	// =====================================================

	private static void registerNpcBossEffects(int id, int firstTemplate, boolean instant, SkillHandler... actions) {
		CSkillInfo.registerCast(id, (su, target, undeadType, targets) -> {
			if (target == null || !(su.hdUser() instanceof CNPC npc)) return HandlerResult.HANDLED;
			final CNPCClassConst template = npc.getNpcTemplate();
			if (template == null || template.get_npcId() < firstTemplate || template.get_npcId() > firstTemplate + 2)
				return HandlerResult.HANDLED;
			for (SkillHandler action : actions) {
				final HandlerResult result = action.handle(su, target, undeadType, targets);
				if (result != HandlerResult.HANDLED) return result;
			}
			return HandlerResult.HANDLED;
		}, instant);
	}

	private static HandlerResult cancelBossTargetEffects(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target instanceof User pc) applyBossCancellation(su, pc, 870, true);
		return HandlerResult.HANDLED;
	}

	private static HandlerResult antarasParalysisRoll(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		// Keep the original RNG consumption even when the roll cannot inflict paralysis.
		final int roll = su.hdRandom().nextInt(5) + 1;
		if (target instanceof User pc && roll > 10) ParalysisPoison.doInfection(pc, su.hdSkillId());
		return HandlerResult.HANDLED;
	}

	private static HandlerResult antarasDamagePoison(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final int damage = su.hdRandom().nextInt(50) + 1;
		final int seconds = su.hdRandom().nextInt(15) + 1;
		if (target instanceof User pc && seconds > 2) {
			final CCreature primary = su.hdTarget() != null ? su.hdTarget() : target;
			DamagePoison.doInfection(pc, primary, seconds * 1000, damage, true, 7000);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult antarasStun(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final int duration = 4500 + 500 * su.hdRandom().nextInt(3);
		su.hdSetShockStunDuration(duration);
		final CCreature primary = su.hdTarget() != null ? su.hdTarget() : target;
		final int effectDuration = primary.hasSkillEffect(CSkillId.리버레이션)
				? (int) (duration * Config.리버레이션절감) : duration;
		if ((target instanceof CMonster || target instanceof CSummon
				 || target instanceof CPet)
				&& !admitNpcControl(su, (CNPC) target, duration)) return HandlerResult.CONTINUE;
		CEffectSpawn.getInstance().spawnEffect(81162, effectDuration, target.getX(), target.getY(), target.getMapId());
		if (target instanceof User pc) SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, true);
		return HandlerResult.HANDLED;
	}

	private static HandlerResult antarasWeaponBreak(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		applyBossWeaponDamage(su, target, 3, false, false);
		return HandlerResult.HANDLED;
	}

	static void startBattleScroll(User pc, int skillId, int iconDuration) {
		if (pc.hasSkillEffect(skillId)) return;
		pc.applySkillModifierFromOwner(skillId, 0);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		sendRestatBuffNoti(pc, skillId, iconDuration, 9151, 0, 5021, 5022, 5023, true);
		applySkillEffectSec(pc, skillId, 300);
	}

	private static HandlerResult onBlackElderDeathHell(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		final int chance =
				su.hdRandom().nextInt(100) + 1;

		applyTimedBossDebuff(
				cha,
				7780,
				CSkillId.PAP_DEATH_HELL);

		if (chance > 33
				&& cha instanceof User) {

			final User pc =
					(User) cha;

			applyBossCancellation(
					su,
					pc,
					su.hdSkillCastGfx(),
					false);

			// 원본은 캔슬 후 870을 한 번 더 전송.
			sendSkillSoundBroadcast(
					pc,
					870);
		}

		return HandlerResult.HANDLED;
	}


	private static void registerBossDamage(int id, int sound, boolean playerOnlySound) {
		CSkillInfo.registerInstant(id, (su, target, undeadType, targets) -> {
			if (target == null) return HandlerResult.HANDLED;
			if (!playerOnlySound) SC_Sound.sendAndBroadcastFast(target, sound);
			else if (target instanceof User) sendSkillSoundBroadcast(target, sound);
            applyBossDamageIfNeeded(su, target, id);
			return HandlerResult.HANDLED;
		});
	}

	private static HandlerResult castMilpitasSummon(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED;
		SC_Sound.sendAndBroadcastFast(target, 11009);
		SC_Sound.sendAndBroadcastFast(target, 11006);
		SC_SkillSound.sendAndBroadcast(target, 11473);
		if (target instanceof User pc) CSpawnUtil.spawn(pc, 181163, 5, 6 * 2000, true);
        applyBossDamageIfNeeded(su, target, CSkillId.TROGIR_MILPITAS2);
		return HandlerResult.HANDLED;
	}

    private static void applyBossDamageIfNeeded(CSkillUse su, CCreature target, int skillId) {
        // TargetSkillProcessor already resolved normal hostile attack damage.
        if (su.hdUser() == target || su.exSkill().getType() != CSkillData.TYPE_ATTACK) {
            su.hdSetCalculatedDamage(CSkillFunc.calcMagicAttackDamage(su, target, skillId));
        }
    }

	private static HandlerResult onConcentration(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		if (cha == null) return HandlerResult.HANDLED;

		final CCreature user = su.hdUser();
		if (user instanceof User) {
			User.OnVioletHelp(cha, user);
		}

		return HandlerResult.HANDLED;
	}
	
	static void startMetisBlessScroll(User pc, int skillId, int duration) {
		final int handled = pc.ApplyInfectedSkillModifier(skillId, 0);
		SC_SPMR.send(pc);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		refreshSkillEffectSecFromOwner(pc, skillId, duration);
	}
	
	static void startSpecialBuff(User pc, int skillId, int iconDuration) {
		if (pc.isDead()) return;
		if (skillId != CSkillId.BUFF_특별한성장축복) {
			final int handled = pc.ApplyInfectedSkillModifier(skillId, 0);
			if (skillId == CSkillId.BUFF_특별한방어축복) pc.SendUserHPInfo(handled);
			else pc.SendUserMPInfo(handled);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
		}
		if (pc.hasSkillEffect(skillId)) SC_InventoryIcon.icoReset(pc, skillId, iconDuration, true);
		else SC_InventoryIcon.icoNew(pc, skillId, iconDuration, true);
		refreshSkillEffectSecFromOwner(pc, skillId, iconDuration > 0 ? iconDuration : durationSecForBuff(null, skillId));
	}









	private static HandlerResult castDesertParalysis(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc) || pc.hasSkillEffect(CSkillId.EARTH_BIND)
				|| pc.hasSkillEffect(CSkillId.ICE_LANCE) || pc.hasSkillEffect(CSkillId.DESERT_SKILL1)
				|| pc.hasSkillEffect(CSkillId.DESERT_SKILL2)) return HandlerResult.HANDLED;
		if (pc.isDead()) return HandlerResult.CONTINUE;
		if (su.hdSkillId() == CSkillId.DESERT_SKILL1) {
			CurseParalysis.curse(pc, CSkillId.DESERT_SKILL1);
		} else {
			pc.setSkillEffect(CSkillId.EARTH_BIND, 12_000);
			SC_Poison.send(pc, pc.getId(), 2);
			SC_Poison.broadcastFast(pc, pc.getId(), 2);
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_FREEZE, true);
			sendSkillSoundBroadcast(pc, 2251);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult castDesertManaDrain(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED;
		final int drain = su.hdRandom().nextInt(20);
		if (target instanceof User pc) {
			if (pc.getCurrentMp() <= drain || pc.isDead()) return HandlerResult.CONTINUE;
			pc.setCurrentMp(pc.getCurrentMp() - drain);
			sendSkillSoundBroadcast(pc, 2172);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult castDesertPoison(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED;
		final int seconds = su.hdRandom().nextInt(5) + 1;
		if (target instanceof User && seconds > 2) {
			DamagePoison.doInfection(su.hdUser(), target, seconds * 1000, 500, true, 7000);
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult castDesertDebuffs(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.HANDLED;

		if (pc.isDead() || pc.hasSkillEffect(CSkillId.CURSE_PARALYZE)) return HandlerResult.CONTINUE;
		CurseParalysis.curse(pc, su.hdSkillId());
		pc.setSkillEffect(CSkillId.CURSE_PARALYZE, 4_000);
		sendSkillSoundBroadcast(pc, 10704);

		if (pc.isDead() || pc.hasSkillEffect(CSkillId.DECAY_POTION)) return HandlerResult.CONTINUE;
		pc.setSkillEffect(CSkillId.DECAY_POTION, 16_000);
		sendSkillSoundBroadcast(pc, 2232);
		if (!applyDesertBlindness(pc)) return HandlerResult.CONTINUE;

		if (!applyDesertStatDebuff(pc, CSkillId.DISEASE, -64, 2230)) return HandlerResult.CONTINUE;
		return applyDesertStatDebuff(pc, CSkillId.WEAKNESS, 64, 2228)
				? HandlerResult.HANDLED : HandlerResult.CONTINUE;
	}

	private static boolean applyDesertStatDebuff(User pc, int id, int duration, int sound) {
		if (pc.isDead() || pc.hasSkillEffect(id) || !pc.submitSkillPumpStart(id, duration)) return false;
		sendSkillSoundBroadcast(pc, sound);
		return true;
	}

	private static HandlerResult castDesertBlindness(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		return !(target instanceof User pc) || applyDesertBlindness(pc) ? HandlerResult.HANDLED : HandlerResult.CONTINUE;
	}

	private static boolean applyDesertBlindness(User pc) {
		if (pc.isDead() || pc.hasSkillEffect(CSkillId.DARKNESS)) return false;
		SC_CurseBlind.send(pc, pc.hasSkillEffect(CSkillId.STATUS_FLOATING_EYE) ? 2 : 1);
		pc.setSkillEffect(CSkillId.DARKNESS, 32_000);
		sendSkillSoundBroadcast(pc, 2175);
		return true;
	}

	private static HandlerResult castDesertSleep(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null) return HandlerResult.HANDLED;
		final int id = CSkillId.FOG_OF_SLEEPING;
		if (target.isDead() || target.hasSkillEffect(id)) return HandlerResult.CONTINUE;
		if (target instanceof User pc) {
			if (!submitContextBuff(pc, id, 32_000, 1, 0, null)) return HandlerResult.CONTINUE;
		} else if (target instanceof CNPC npc) {
			if (!npc.trySetSkillEffect(id, 32_000)) return HandlerResult.CONTINUE;
		} else {
			target.setSkillEffect(id, 32_000);
		}
		return HandlerResult.HANDLED_WITHOUT_TIMER;
	}

	private static HandlerResult castDesertSound(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target instanceof User pc) sendSkillSoundBroadcast(pc, 10082);
		return HandlerResult.HANDLED;
	}

	private static HandlerResult castDesertSummon(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		if (target == null || !(su.hdUser() instanceof CNPC npc)) return HandlerResult.HANDLED;
		if (su.hdSkillId() == CSkillId.DESERT_SKILL9) {
			for (int wave = 0; wave < 4; wave++) {
				for (int npcId = 5138; npcId <= 5145; npcId++) CSpawnUtil.spawn(npc, npcId, 6, 120_000);
			}
		} else {
			final int count = su.hdRandom().nextInt(3) + 1;
			for (int wave = 0; wave < count; wave++) CSpawnUtil.spawn(npc, 5095, 6, 3000);
		}
		return HandlerResult.HANDLED;
	}

	static void startDragonSet(User pc, int skillId, int duration) {
		if (pc.hasSkillEffect(skillId)) {
			SC_InventoryIcon.icoReset(pc, skillId, 5016, 600L, true);
		} else {
			pc.applySkillModifierFromOwner(skillId, 0);
			SC_SPMR.send(pc);
			SC_OwnCharAttrDef.send(pc);
			SC_InventoryIcon.icoNew(pc, skillId, 5016, 600L, true);
		}
		applySkillEffectSec(pc, skillId, duration);
	}

	private static HandlerResult onDrakeMassTeleport(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		if (!(cha instanceof User)) {
			return HandlerResult.HANDLED;
		}

		final User pc =
				(User) cha;

		if (pc.isDead()) {
			return HandlerResult.CONTINUE;
		}

		final CLocation newLocation = pc.randomLocation(5, true);

		pc.TeleportToLocation(
				newLocation.getX(),
				newLocation.getY(),
				pc.getMapId(),
				pc.getHeading(),
				169,
				true,
				true);

		return HandlerResult.HANDLED;
	}


	private static HandlerResult onEfreetSummon(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		summonBossMinions(
				su,
				5121);

		return HandlerResult.HANDLED;
	}

	static void startEventIconBuff(User pc, int skillId, int duration) {
		final int tooltip = switch (skillId) {
			case CSkillId.DRAGON_HUNTER_BLESS -> 5016;
			case CSkillId.HUNTER_BLESS -> 4992;
			case CSkillId.HUNTER_BLESS2 -> 993;
			default -> throw new IllegalArgumentException("Unknown hunting effect " + skillId);
		};
		if (pc.hasSkillEffect(skillId)) SC_InventoryIcon.icoReset(pc, skillId, tooltip, 1800L, true);
		else SC_InventoryIcon.icoNew(pc, skillId, tooltip, 1800L, true);
		applySkillEffectSec(pc, skillId, duration);
	}

	private static HandlerResult summonPapMinions(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		final CCreature source = su.hdUser();
		for (int wave = 0; wave < 2; wave++) {
			for (int npcId = 900049; npcId <= 900052; npcId++) {
				final int duration = npcId == 900052 ? 120_000 : 60_000;
				CSpawnUtil.spawn2(source.getX(), source.getY(), (short) source.getMap().getId(), npcId, 8, duration, 0);
			}
		}
		return HandlerResult.HANDLED;
	}

	private static HandlerResult papWeaponBreak(CSkillUse su, CCreature target, int undeadType, Iterator<?> targets) {
		applyBossWeaponDamage(su, target, 2, true, false);
		return HandlerResult.HANDLED;
	}

	private static SkillHandler timedBossDebuff(int sound, int debuffId) {
		return (su, target, undeadType, targets) -> {
			applyTimedBossDebuff(target, sound, debuffId);
			return HandlerResult.HANDLED;
		};
	}

	private static HandlerResult onDragonCancellation(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		if (su.hdRandom().nextInt(100) + 1 > 33
				&& cha instanceof User) {

			applyBossCancellation(
					su,
					(User) cha,
					870,
					true);
		}

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onPhoenixSummon(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		summonBossMinions(
				su,
				900177);

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onRindviorBow(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		// 원본은 cha가 아니라 primary _target 기준.
		final CCreature primary =
				su.hdTarget();

		if (!(primary instanceof User)) {
			return HandlerResult.HANDLED;
		}

		final User pc =
				(User) primary;

		if (pc.isDead()) {
			return HandlerResult.CONTINUE;
		}

		final CCreature user =
				su.hdUser();

		if (!(user instanceof CNPC)) {
			return HandlerResult.HANDLED;
		}

		final CNPC npc =
				(CNPC) user;

		int sprNum = 0;
		int pcX = pc.getX();
		int pcY = pc.getY();

		switch (npc.getNpcTemplate().get_npcId()) {
		case 5097:
			pcY -= 6;
			sprNum = 7987;
			break;

		case 5098:
			pcX += 4;
			pcY -= 4;
			sprNum = 8050;
			break;

		case 5099:
			pcX += 5;
			sprNum = 8051;
			break;

		default:
			break;
		}

		final long packet = SC_EffectLocation.pack(
						pcX,
						pcY,
						sprNum);

		SC_EffectLocation.sendPacked(pc, packet);
		SC_EffectLocation.broadcastFastPacked(pc, packet);

		return HandlerResult.HANDLED;
	}


	private static HandlerResult onRindviorPredicate(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		if (!(cha instanceof User)) {
			return HandlerResult.HANDLED;
		}

		final CCreature user = su.hdUser();

		if (!(user instanceof CNPC)) {
			return HandlerResult.HANDLED;
		}

		final User pc =
				(User) cha;

		final CNPC npc =
				(CNPC) user;

		if (npc.getTileLineDistance(pc) > 4) {

			for (int count = 0;
					count < 10;
					count++) {

				final CLocation newLoc = npc.randomLocation(3, 4, false);

				if (npc.glanceCheck(
						newLoc.getX(),
						newLoc.getY())) {

					pc.TeleportToLocation(
							newLoc.getX(),
							newLoc.getY(),
							npc.getMapId(),
							pc.getHeading(),
							169,
							true,
							true);

					break;
				}
			}
		}

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onRindviorPredicateCancellation(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		if (su.hdRandom().nextInt(100) + 1 <= 33) {
			return HandlerResult.HANDLED;
		}

		if (!(cha instanceof User)) {
			return HandlerResult.HANDLED;
		}

		final CCreature user =
				su.hdUser();

		if (!(user instanceof CNPC)) {
			return HandlerResult.HANDLED;
		}

		final User pc =
				(User) cha;

		final CNPC npc =
				(CNPC) user;

		if (npc.getTileLineDistance(pc) > 4) {

			for (int count = 0;
					count < 10;
					count++) {

				final CLocation newLoc = npc.randomLocation(3, 4, false);

				if (npc.glanceCheck(
						newLoc.getX(),
						newLoc.getY())) {

					pc.TeleportToLocation(
							newLoc.getX(),
							newLoc.getY(),
							npc.getMapId(),
							5,
							169,
							true,
							true);

					break;
				}
			}
		}

		applyBossCancellation(
				su,
				pc,
				870,
				true);

		return HandlerResult.HANDLED;
	}

	static HandlerResult castRindviorSilence(CSkillUse cast, CCreature target, int undeadType, Iterator<?> targets) {
		if (!(target instanceof User pc)) return HandlerResult.HANDLED;
		if (pc.isDead()) return HandlerResult.CONTINUE;
		return submitContextBuff(pc, cast.hdSkillId(), DurationResolver.INSTANCE.resolveDurationMs(cast), 0, 0, null)
				? HandlerResult.HANDLED_WITHOUT_TIMER : HandlerResult.CONTINUE;
	}

	static void startRindviorSilence(User pc, int id, int durationMs, int option, int gfx, boolean partyMember) {
		if (pc.isDead()) return;
		pc.skillEffectSetFromOwner(CSkillId.SILENCE, 12_000);
		sendSkillSoundBroadcast(pc, 2177);
		if (durationMs > 0) pc.skillEffectSetFromOwner(id, durationMs);
	}

	private static HandlerResult onRindviorSummon(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		final CCreature user = su.hdUser();

		if (!(user instanceof CNPC)) {
			return HandlerResult.HANDLED;
		}

		final CNPC npc =
				(CNPC) user;

		final int[] mobIds = {
				5106,
				5107,
				5108,
				5109
		};

		final int rnd =
				su.hdRandom().nextInt(100);

		final int count =
				su.hdRandom().nextInt(2) + 1;

		for (int i = 0; i < count; i++) {
			CSpawnUtil.spawn(
					npc,
					mobIds[rnd % mobIds.length],
					su.hdRandom().nextInt(3) + 8);
		}

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onRindviorSummonCloud(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		final CCreature user = su.hdUser();

		if (user instanceof CNPC) {
			CSpawnUtil.spawn(
					(CNPC) user,
					5110,
					10);
		}

		return HandlerResult.HANDLED;
	}

	private static HandlerResult onRindviorWeapon(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {

		return applyBossWeaponDamage(
				su,
				cha,
				3,
				true,
				true);
	}


	private static void applyBossCancellation(
			CSkillUse su,
			User pc,
			int soundGfx,
			boolean preserveChatProhibited) {

		if (pc == null) return;

		sendSkillSoundBroadcast(
				pc,
				soundGfx);

        CIOThreadCallback.getInstance().submitCharacterDispel(pc,
                BOSS_DISPEL | (preserveChatProhibited ? KEEP_CHAT : 0));
    }

    private static final int BOSS_DISPEL = 1;
    private static final int KEEP_CHAT = 2;
    private static final int KEEP_FREEZE = 4;

    /** On the existing PC/NPC skill owner. Preserve skill-before-status and
     * ascending ID order even though stopping a skill swaps the final slot in. */
    public static void DispelByCategory(CCreature target, int flags) {
        final var player = target instanceof User pc ? pc : null;
        final var session = player == null ? null : player.BeginParamChange();
        try {
            dispelByCategoryFromOwner(target, flags);
        } finally {
            if (player != null) player.EndParamChange(session);
        }
    }

    private static void dispelByCategoryFromOwner(CCreature target, int flags) {
        final boolean boss = (flags & BOSS_DISPEL) != 0;
        dispelActive(target, CSkillId.SKILLS_BEGIN, CSkillId.SKILLS_END, flags, false);
        dispelActive(target, CSkillId.STATUS_BEGIN, CSkillId.STATUS_END, flags, true);
        if (!boss && target.hasSkillEffect(CSkillId.STATUS_FRUIT)) {
            stopDispelledSkill(target, CSkillId.STATUS_FRUIT);
        }
        // Existing cooking bounds are intentionally empty. Do not broaden
        // cancellation to unrelated item effects between noncontiguous IDs.
        if (boss) dispelActive(target, CSkillId.COOKING_BEGIN, CSkillId.COOKING_END, flags, false);
        target.curePoison();
        target.cureParalaysis();
        if (!boss) dispelActive(target, CSkillId.COOKING_BEGIN, CSkillId.COOKING_END, flags, false);
        PostJobAfterDispel(target, flags);
    }

    private static void dispelActive(CCreature target, int begin, int end, int flags, boolean status) {
        final boolean boss = (flags & BOSS_DISPEL) != 0;
        for (int first = begin; first <= end; first += Long.SIZE) {
            final int last = Math.min(first + Long.SIZE - 1, end);
            long active = target.GetInfectedSkillMaskFromOwner(first, last);
            for (; active != 0; active &= active - 1) {
                final int id = first + Long.numberOfTrailingZeros(active);
                if (status) {
                    if (id == CSkillId.STATUS_CHAT_PROHIBITED && (!boss || (flags & KEEP_CHAT) != 0)) continue;
                    if (!boss && (id == CSkillId.STATUS_CURSE_BARLOG || id == CSkillId.STATUS_CURSE_YAHEE)) continue;
                }
                // Boss status removal deliberately bypasses the normal protection table.
                if (!(boss && status) && SkillUseHelper.isNotCancelable(id) && !target.isDead()) continue;
                if (!target.hasSkillEffect(id)) continue;
                if (id == CSkillId.SHAPE_CHANGE && target instanceof User pc) {
                    if (isRankingTransform(pc)) continue;
                    if (pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
                        if (!boss) {
                            final long sound = SC_SkillSound.pack(pc.getId(), 15846);
                            SC_SkillSound.sendPacked(pc, sound);
                            SC_SkillSound.broadcastFastPacked(pc, sound);
                        }
                        continue;
                    }
                }
                stopDispelledSkill(target, id);
            }
        }
    }

    private static void stopDispelledSkill(CCreature target, int id) {
        try {
            target.skillEffectRemoveFromOwner(id, true);
        } catch (RuntimeException failure) {
            // One faulty stop callback must not strand the remaining effects
            // now that the whole dispel shares a single controller entry.
            java.util.logging.Logger.getLogger(CSkillEffectActivation.class.getName()).log(
                    java.util.logging.Level.WARNING,
                    "Dispel stop failed: actor=" + target.getId() + " skill=" + id, failure);
        }
    }

    private static boolean isRankingTransform(User pc) {
        return pc.getRankLevel() >= 9 && CTransformDB.getInstance().isRankingPoly(pc.getCurrentSpriteId());
    }

    private static void PostJobAfterDispel(CCreature target, int flags) {
        if ((flags & BOSS_DISPEL) != 0 && target instanceof User pc) {
            // CancelTransform also clears the ring source. Both protections
            // therefore have to survive the final appearance update as well.
            if (!isRankingTransform(pc) && !pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
                pc.CancelTransform();
                final long visual = SC_CharVisualUpdate.pack(pc);
                SC_CharVisualUpdate.sendPacked(pc, visual);
                SC_CharVisualUpdate.broadcastFastPacked(pc, visual);
            }
            if (pc.getHasteItemEquipped() > 0) {
                pc.setMoveSpeed(0);
                SC_SkillHaste.send(pc, pc.getId(), 0, 0);
                SC_SkillHaste.broadcastFast(pc, pc.getId(), 0, 0);
            }
            removeBossInvisibility(pc);
        }
        if ((flags & KEEP_FREEZE) == 0 && target.hasSkillEffect(CSkillId.STATUS_FREEZE)) {
            stopDispelledSkill(target, CSkillId.STATUS_FREEZE);
        }
    }

	private static HandlerResult applyBossWeaponDamage(
			CSkillUse su,
			CCreature target,
			int maxDamage,
			boolean chanceCheck,
			boolean continueIfDead) {

		if (!(target instanceof User)) {
			return HandlerResult.HANDLED;
		}

		final User pc =
				(User) target;

		final CItem weapon =
				pc.getWeapon();

		if (weapon == null) {
			return HandlerResult.HANDLED;
		}

		if (chanceCheck
				&& su.hdRandom().nextInt(100) + 1 <= 33) {
			return HandlerResult.HANDLED;
		}

		if (continueIfDead
				&& pc.isDead()) {
			return HandlerResult.CONTINUE;
		}

		final int weaponDamage =
				su.hdRandom()
						.nextInt(maxDamage) + 1;

		if (pc.getInventory().receiveDamage(weapon, weaponDamage) == null)
			return HandlerResult.HANDLED;
		SC_ServerMessage.send(pc, 268, weapon.getLogName());

		sendSkillSoundBroadcast(
				pc,
				172);

		return HandlerResult.HANDLED;
	}

	private static void applyTimedBossDebuff(
			CCreature target,
			int soundId,
			int effectId) {

		if (!(target instanceof User)) {
			return;
		}

		final User pc =
				(User) target;

		sendSkillSoundBroadcast(
				pc,
				soundId);

		pc.setSkillEffect(
				effectId,
				12 * 1000);
	}

	private static void removeBossInvisibility(
			User pc) {

		if (pc == null
				|| !pc.isInvisble()) {
			return;
		}

		if (pc.hasSkillEffect(
				CSkillId.INVISIBILITY)) {

			pc.setGmInvis(false);

			pc.killSkillEffectTimer(
					CSkillId.INVISIBILITY);

			SC_Invis.send(pc, 
							pc.getId(),
							0);

			SC_Invis.broadcastFast(pc, 
							pc.getId(),
							0);

			SC_Sound.send(pc, 147);
		}

		if (pc.hasSkillEffect(
				CSkillId.BLIND_HIDING)) {

			pc.setGmInvis(false);

			pc.killSkillEffectTimer(
					CSkillId.BLIND_HIDING);

			SC_Invis.send(pc, 
							pc.getId(),
							0);

			SC_Invis.broadcastFast(pc, 
							pc.getId(),
							0);
		}
	}

	private static void summonBossMinions(
			CSkillUse su,
			int npcId) {

		final CCreature user =
				su.hdUser();

		if (!(user instanceof CNPC)) {
			return;
		}

		final CNPC npc =
				(CNPC) user;

		for (int i = 0; i < 2; i++) {
			CSpawnUtil.spawn(
					npc,
					npcId,
					su.hdRandom()
							.nextInt(3) + 8);
		}
	}

	private static HandlerResult onOmanCancellation(
			CSkillUse su, CCreature cha,
			int undeadType, Iterator<?> iter) {
		if (cha instanceof User) {
			applyBossCancellation(su, (User) cha, 870, true);
		}
		return HandlerResult.HANDLED;
	}

	static void startLegacyBlessing(User pc, int skillId, int duration) {
		pc.applySkillModifierFromOwner(skillId, 0);
		applySkillEffectSec(pc, skillId, duration);
	}

	static void startStrongmanBuff(User pc, int skillId, int duration) {
		if (pc.hasSkillEffect(skillId)) pc.removeSkillEffect(skillId);
		pc.applySkillModifierFromOwner(skillId, 0);
		SC_PacketBox.send(pc, SC_PacketBox.ICON_COOKING, pc, 187, 1800);
		pc.setDessertId(skillId);
		SC_ServerMessage.send(pc, 1426);
		applySkillEffectSec(pc, skillId, duration);
	}

	private static void registerSandWormCue(int id, int gfx) {
		CSkillInfo.registerInstant(id, (su, target, undeadType, targets) -> {
			final User player = su.hdPlayer();
			final CCreature caster = su.hdUser();
			if (player == null || caster == null) return HandlerResult.HANDLED;
			SC_UseAttackSkill.broadcastPair(caster, caster, player, player.getId(), gfx,
					player.getX(), player.getY(), ActionCodes.ACTION_Attack, false);
			SC_SkillSound.send(player, player.getId(), gfx);
			return HandlerResult.HANDLED;
		});
	}


	// ===== common small utilities (dup 제거) =====
	private static void resetEffect(final CCreature cha, final int skillId) {
		if (cha == null) return;
		if (cha.hasSkillEffect(skillId)) cha.removeSkillEffect(skillId);
	}

	private static void sendSkillSoundBroadcast(final CCreature cha, final int gfx) {
		if (cha == null) return;
		final long snd = SC_SkillSound.pack(cha.getId(), gfx);

		// PC/NPC는 sendPackets가 존재 (캐스팅 없이도 안전하게 처리)
		if (cha instanceof User) {
			SC_SkillSound.sendPacked(((User) cha), snd);
		} 
		SC_SkillSound.broadcastFastPacked(cha, snd);
	}


	private static void sendSkillSoundOnce(final User pc, final int gfx) {
		if (pc == null) return;
		final long snd = SC_SkillSound.pack(pc.getId(), gfx);
		SC_SkillSound.sendPacked(pc, snd);
		SC_SkillSound.broadcastFastPacked(pc, snd);
	}

	private static final int[] ELEM_LESSER = { 45306, 45303, 45304, 45305 };

	private static final int[] ELEM_GREATER = { 460000355, 460000355, 460000355, 460000355 };

	private static final int[] MYTH_SPRITES = { 21070, 21053, 21066, 21049, 21140, 19514 };

	private static boolean isOneOfSprite(int sprite, int[] arr) {
		for (int v : arr) if (v == sprite) return true;
		return false;
	}

	private static boolean canRecallElemental(final User pc) {
		if (pc == null) return false;
		return ((pc.getMap().isRecallPets() && !pc.isInWarArea()) || pc.isGm());
	}

    private static int countSummons(final User pc) {
        if (pc == null) return 0;
        int count = 0;
        for (var pet : pc.getPetList().values()) {
            if (pet instanceof CSummon) count++;
        }
        return count;
    }

    private static void deleteAllSummons(final User pc) {
        if (pc == null) return;
        for (var pet : pc.getPetList().values()) {
            if (!(pet instanceof CSummon summon)) continue;
            try {
                synchronized (summon) {
                    if (summon.getMaster() == pc) summon.deleteMe();
                }
            } catch (RuntimeException failure) {
                java.util.logging.Logger.getLogger(CSkillEffectActivation.class.getName()).log(
                        java.util.logging.Level.WARNING, "Elemental replacement failed " + summon.getId(), failure);
            }
        }
    }

	private static int[] pickElementalCandidates(final int skillId, final boolean mythPoly) {
		if (skillId == CSkillId.LESSER_ELEMENTAL) {
			return ELEM_LESSER;
		}
		// GREATER_ELEMENTAL
		if (mythPoly) {
			return ELEM_GREATER;
		} else {
			return ELEM_GREATER;
		}
	}

	private static int pickSummonIdByAttr(final Random rng, final int[] candidates, final int elfAttr) {
		if (candidates == null || candidates.length == 0) return 0;

		int summonId = 0;
		int npcattr = 1;
		for (int i = 0; i < candidates.length; i++) {
			if (npcattr == elfAttr) {
				summonId = candidates[i];
				break;
			}
			npcattr *= 2;
		}

		if (summonId == 0) {
			summonId = candidates[rng.nextInt(candidates.length)];
		}
		return summonId;
	}

	private static void resetScalesEffectIfPresent(final User pc, final int skillId) {
		if (pc == null) return;
		if (!pc.hasSkillEffect(skillId)) return;

		switch (skillId) {
		case CSkillId.SCALES_WATER_DRAGON:
			pc.removeSkillModifierFromOwner(skillId);
			SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
			break;
		case CSkillId.SCALES_EARTH_DRAGON:
			pc.removeSkillModifierFromOwner(skillId);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
			break;
		case CSkillId.SCALES_RINDVIOR_DRAGON:
			pc.removeSkillModifierFromOwner(skillId);
			break;
		case CSkillId.SCALES_FIRE_DRAGON:
			pc.removeSkillModifierFromOwner(skillId);
			break;
		}
		pc.killSkillEffectTimer(skillId);
	}

}
