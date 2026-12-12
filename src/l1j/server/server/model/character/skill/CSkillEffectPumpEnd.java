package l1j.server.server.model.character.skill;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;


import l1j.server.server.model.network.core.sc.packet.SC_TrueTargetNew;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.Config;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.PcClanBuffEffects;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.item.tam.TamFruitUseService;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_IvenBuffIcon;

import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;


import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.eKind;

import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_Poison;
import l1j.server.server.model.network.core.sc.packet.SC_Liquor;
import l1j.server.server.model.network.core.sc.packet.SC_Dexup;
import l1j.server.server.model.network.core.sc.packet.SC_Strup;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconShield;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconAura;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWisdomPotion;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWindShackle;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconBlessOfEva;
import l1j.server.server.model.network.core.sc.packet.SC_CurseBlind;
public final class CSkillEffectPumpEnd {

	private CSkillEffectPumpEnd() {}

	// ===== 결과 =====
	private static final java.util.logging.Logger LOG =
			java.util.logging.Logger.getLogger(CSkillEffectPumpEnd.class.getName());

	public enum StopResult {
		NOT_HANDLED, 
		HANDLED   

	}

	@FunctionalInterface
	public interface StopHandler extends CSkillEffect {
		StopResult handle(CCreature cha, int skillId);

		@Override default StopResult pumpEnd(CCreature target, int skillId) {
			return handle(target, skillId);
		}
	}

	static void registerEffects() {
		register(CSkillId.혈맹버프AC,   CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프마방, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프PVP추가, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프PVP감소, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프HP증가, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프올내성, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프올적중, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프올스텟, CSkillEffectPumpEnd::offClanScroll);
		register(CSkillId.혈맹버프회복,     CSkillEffectPumpEnd::offNoop);

		register(CSkillId.천하장사버프,     CSkillEffectPumpEnd::offPlayerModifier);

		register(CSkillId.N_BUFF_PVP_DMG,   CSkillEffectPumpEnd::offNBuffPvpDmg);
		register(CSkillId.N_BUFF_HPMP,      CSkillEffectPumpEnd::offNBuffHpMp);
		register(CSkillId.N_BUFF_DMG,       CSkillEffectPumpEnd::offNBuffDmg);
		register(CSkillId.N_BUFF_REDUCT,    CSkillEffectPumpEnd::offNBuffReduct);
		register(CSkillId.N_BUFF_SP,        CSkillEffectPumpEnd::offNBuffSp);
		register(CSkillId.N_BUFF_STUN,      CSkillEffectPumpEnd::offNBuffStun);
		register(CSkillId.N_BUFF_HOLD,      CSkillEffectPumpEnd::offNBuffHold);

		register(CSkillId.N_BUFF_WATER_DMG, CSkillEffectPumpEnd::offInventoryElementalTimer);
		register(CSkillId.N_BUFF_WIND_DMG,  CSkillEffectPumpEnd::offInventoryElementalTimer);
		register(CSkillId.N_BUFF_EARTH_DMG, CSkillEffectPumpEnd::offInventoryElementalTimer);
		register(CSkillId.N_BUFF_FIRE_DMG,  CSkillEffectPumpEnd::offInventoryElementalTimer);

		register(CSkillId.N_BUFF_STR,       CSkillEffectPumpEnd::offNBuffStr);
		register(CSkillId.N_BUFF_DEX,       CSkillEffectPumpEnd::offNBuffDex);
		register(CSkillId.N_BUFF_INT,       CSkillEffectPumpEnd::offNBuffInt);
		register(CSkillId.N_BUFF_WIS,       CSkillEffectPumpEnd::offNBuffWis);

		register(CSkillId.N_BUFF_WATER,     CSkillEffectPumpEnd::offNBuffWater);
		register(CSkillId.N_BUFF_WIND,      CSkillEffectPumpEnd::offNBuffWind);
		register(CSkillId.N_BUFF_EARTH,     CSkillEffectPumpEnd::offNBuffEarth);
		register(CSkillId.N_BUFF_FIRE,      CSkillEffectPumpEnd::offNBuffFire);
		register(CSkillId.N_BUFF_ALL_RESIST,CSkillEffectPumpEnd::offNBuffAllResist);

		register(CSkillId.FEAR,             CSkillEffectPumpEnd::offFear);

		register(CSkillId.EXP_POTION,       CSkillEffectPumpEnd::offExpPotion);
		register(CSkillId.TOGO_BUFF,        CSkillEffectPumpEnd::offSimpleInventoryIcon);
		register(CSkillId.TELEPORT_RULER,   CSkillEffectPumpEnd::offNoop);
		register(CSkillId.miso1, CSkillEffectPumpEnd::offMiso1);
		register(CSkillId.miso2, CSkillEffectPumpEnd::offMiso2);
		register(CSkillId.miso3, CSkillEffectPumpEnd::offMiso3);

		register(CSkillId.DRAGON_SET, CSkillEffectPumpEnd::offDragonSet);

		register(CSkillId.HUNTER_BLESS,  CSkillEffectPumpEnd::offMiso1);
		register(CSkillId.HUNTER_BLESS1, CSkillEffectPumpEnd::offHunterBless1);

		register(CSkillId.MEDITATION, CSkillEffectPumpEnd::offMiso1);

		register(CSkillId.POLY_RING_MASTER, CSkillEffectPumpEnd::offPolyRingMaster);
        register(CSkillId.BRAVE_AVATAR_1ST, CSkillEffectPumpEnd::offPartyAura);

		register(CSkillId.THUNDER_GRAB, CSkillEffectPumpEnd::offThunderGrab);

		register(CSkillId.SOUL_BARRIER, CSkillEffectPumpEnd::offSoulBarrier);

		register(CSkillId.DOUBLE_BRAKE, CSkillEffectPumpEnd::offDoubleBrake);

		register(CSkillId.EXP_BUFF,         CSkillEffectPumpEnd::offExpBuff);
		register(CSkillId.TITANL_RISING,    CSkillEffectPumpEnd::offTitanlRising);
		register(CSkillId.ABSOLUTE_BLADE,   CSkillEffectPumpEnd::offAbsoluteBlade);
		register(CSkillId.DEATH_HEAL_Mob,   CSkillEffectPumpEnd::offMiso1);
		register(CSkillId.DEATH_HEAL,       CSkillEffectPumpEnd::offMiso1);

		register(CSkillId.CLAN_BUFF1,       CSkillEffectPumpEnd::offClanStance);
		register(CSkillId.CLAN_BUFF2,       CSkillEffectPumpEnd::offClanStance);
		register(CSkillId.CLAN_BUFF3,       CSkillEffectPumpEnd::offClanStance);
		register(CSkillId.CLAN_BUFF4,       CSkillEffectPumpEnd::offClanStance);

		register(CSkillId.정상의가호,       CSkillEffectPumpEnd::offNormalBlessing);

		register(CSkillId.레벨업보너스,     CSkillEffectPumpEnd::offLevelUpBonus);
		register(CSkillId.DRAGON_PUPLE,     CSkillEffectPumpEnd::offDragonPuple);
		register(CSkillId.DRAGON_TOPAZ,     CSkillEffectPumpEnd::offDragonTopaz);


		register(CSkillId.TOMAHAWK,   CSkillEffectPumpEnd::offMiso1);
		register(CSkillId.완력빙수,   CSkillEffectPumpEnd::offStrIce);
		register(CSkillId.민첩빙수,   CSkillEffectPumpEnd::offDexIce);
		register(CSkillId.지식빙수,   CSkillEffectPumpEnd::offIntIce);

		register(CSkillId.LIGHT,          CSkillEffectPumpEnd::offLight);
		register(CSkillId.TRUE_TARGET,    CSkillEffectPumpEnd::offTrueTarget);
		register(CSkillId.GLOWING_AURA, CSkillEffectPumpEnd::offGlowingWeapon);
		register(CSkillId.God_buff,       CSkillEffectPumpEnd::offGodBuff);

		register(CSkillId.BUFF_SAEL,      CSkillEffectPumpEnd::offNpcBloodBuff);
		register(CSkillId.SHINING_AURA, CSkillEffectPumpEnd::offShiningShield);
		register(CSkillId.BRAVE_AURA,   CSkillEffectPumpEnd::offBraveMental);
		register(CSkillId.SHIELD,         CSkillEffectPumpEnd::offShield);
		register(CSkillId.BLIND_HIDING,   CSkillEffectPumpEnd::offBlindHiding);
		register(CSkillId.SHADOW_ARMOR,   CSkillEffectPumpEnd::offShadowArmor);
		register(CSkillId.DRESS_DEXTERITY,CSkillEffectPumpEnd::offDressDexterity);
		register(CSkillId.DRESS_MIGHTY,   CSkillEffectPumpEnd::offDressMighty);
		

		register(CSkillId.PATIENCE, CSkillEffectPumpEnd::offPatience);
		
		register(CSkillId.EARTH_GUARDIAN, CSkillEffectPumpEnd::offEarthGuardian);
		register(CSkillId.RESIST_MAGIC,   CSkillEffectPumpEnd::offResistMagic);

		register(CSkillId.RESIST_ELEMENTAL,      CSkillEffectPumpEnd::offResistElemental);
		register(CSkillId.ELEMENTAL_PROTECTION, CSkillEffectPumpEnd::offElementalProtection);
		register(CSkillId.ELEMENTAL_FALL_DOWN,  CSkillEffectPumpEnd::offElementalFallDown);
		register(CSkillId.IRON_SKIN,            CSkillEffectPumpEnd::offIronSkin);
		register(CSkillId.FIRE_SHIELD,          CSkillEffectPumpEnd::offFireShield);
		register(CSkillId.PHYSICAL_ENCHANT_STR, CSkillEffectPumpEnd::offPhysicalEnchantStr);
		register(CSkillId.PHYSICAL_ENCHANT_DEX, CSkillEffectPumpEnd::offPhysicalEnchantDex);
		register(CSkillId.EARTH_WEAPON,         CSkillEffectPumpEnd::offEarthWeapon);

		register(CSkillId.INFERNO,        CSkillEffectPumpEnd::offInferno);

		register(CSkillId.FOCUS_WAVE,     CSkillEffectPumpEnd::offFocusWave);
		register(CSkillId.HURRICANE,      CSkillEffectPumpEnd::offBraveSpeedReset);
		register(CSkillId.SAND_STORM,     CSkillEffectPumpEnd::offBraveSpeedReset);
		register(CSkillId.DANCING_BLADES, CSkillEffectPumpEnd::offBraveSpeedReset);

		register(CSkillId.BUFF_CRAY,      CSkillEffectPumpEnd::offNpcBloodBuff);
		register(CSkillId.BUFF_Vala,      CSkillEffectPumpEnd::offNpcBloodBuff);
		register(CSkillId.BUFF_GUNTER,    CSkillEffectPumpEnd::offNpcBloodBuff);

		register(CSkillId.UNCANNY_DODGE,  CSkillEffectPumpEnd::offUncannyDodge);
		register(CSkillId.BURNING_WEAPON, CSkillEffectPumpEnd::offBurningWeapon);
		register(CSkillId.MIRROR_IMAGE,   CSkillEffectPumpEnd::offUncannyDodge);
		register(CSkillId.AQUA_SHOT,      CSkillEffectPumpEnd::offAquaShot);

		register(CSkillId.INSIGHT,     CSkillEffectPumpEnd::offInsight);

		register(CSkillId.Tam_Fruit1,  CSkillEffectPumpEnd::offTamFruitSync);
		register(CSkillId.Tam_Fruit2,  CSkillEffectPumpEnd::offTamFruitSync);
		register(CSkillId.Tam_Fruit3,  CSkillEffectPumpEnd::offTamFruitSync);
		register(CSkillId.Tam_Fruit4,  CSkillEffectPumpEnd::offTamFruitSync);
		register(CSkillId.Tam_Fruit5,  CSkillEffectPumpEnd::offTamFruitSync);

		register(CSkillId.SHAPE_CHANGE, CSkillEffectPumpEnd::offShapeChange);

		register(CSkillId.HOLY_WALK,            CSkillEffectPumpEnd::offBraveSpeedReset);
		register(CSkillId.MOVING_ACCELERATION, CSkillEffectPumpEnd::offBraveSpeedReset);

		register(CSkillId.BLOOD_LUST,           CSkillEffectPumpEnd::offBraveSpeedReset);

		register(CSkillId.DARK_BLIND,           CSkillEffectPumpEnd::offSleepFamily);

		register(CSkillId.CURSE_BLIND,          CSkillEffectPumpEnd::offCurseBlindFamily);
		register(CSkillId.DARKNESS,             CSkillEffectPumpEnd::offCurseBlindFamily);
		register(CSkillId.LINDBIOR_SPIRIT_EFFECT, CSkillEffectPumpEnd::offCurseBlindFamily);
		register(CSkillId.STATUS_FLOATING_EYE, CSkillEffectPumpEnd::offFloatingEye);

		register(CSkillId.CURSE_PARALYZE,       CSkillEffectPumpEnd::offCurseParalyzeFamily);
		register(CSkillId.DESERT_SKILL1,        CSkillEffectPumpEnd::offCurseParalyzeFamily);

		register(CSkillId.WEAKNESS,             CSkillEffectPumpEnd::offWeaknessFamily);
		register(CSkillId.MOB_WEAKNESS_1,       CSkillEffectPumpEnd::offWeaknessFamily);

		register(CSkillId.DISEASE,              CSkillEffectPumpEnd::offDiseaseFamily);
		register(CSkillId.MOB_DISEASE_1,        CSkillEffectPumpEnd::offDiseaseFamily);
		register(CSkillId.MOB_DISEASE_30,       CSkillEffectPumpEnd::offDiseaseFamily);

		register(CSkillId.HORROR_OF_DEATH,      CSkillEffectPumpEnd::offHorrorOfDeath);
		register(CSkillId.PANIC,                CSkillEffectPumpEnd::offPanic);

		register(CSkillId.ICE_LANCE,            CSkillEffectPumpEnd::offFreezeFamily);

		register(CSkillId.MOB_BERSERKERS,       CSkillEffectPumpEnd::offMobBerserkers);

		register(CSkillId.EARTH_BIND,           CSkillEffectPumpEnd::offFreezeFamily);
		register(CSkillId.MOB_BASILL,           CSkillEffectPumpEnd::offFreezeFamily);
		register(CSkillId.MOB_COCA,             CSkillEffectPumpEnd::offFreezeFamily);

		register(CSkillId.SHOCK_STUN,           CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_SHOCKSTUN_30,     CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_RANGESTUN_18,     CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_RANGESTUN_19,     CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_RANGESTUN_20,     CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.Mob_RANGESTUN_30,     CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_TIKAL_RANGE_STUN, CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.MOB_RANGE_STUN_ALT_19, CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.PONOS_SHOCK_STUN,    CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.FAUST_SPIRIT_SHOCK_STUN, CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.ANTA_MESSAGE_6,       CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.ANTA_MESSAGE_7,       CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.ANTA_MESSAGE_8,       CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.ANTA_SHOCKSTUN,       CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.OMAN_STUN,            CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.Maeno_STUN,           CSkillEffectPumpEnd::offStunFamily);

		register(CSkillId.EMPIRE,               CSkillEffectPumpEnd::offStunFamily);
		register(CSkillId.BONE_BREAK,           CSkillEffectPumpEnd::offStunFamily);

		register(CSkillId.PHANTASM,             CSkillEffectPumpEnd::offSleepFamily);
		register(CSkillId.FOG_OF_SLEEPING,      CSkillEffectPumpEnd::offSleepFamily);

		register(CSkillId.SLOW,                  CSkillEffectPumpEnd::offSlowFamily);
		register(CSkillId.MOB_SLOW_1,            CSkillEffectPumpEnd::offSlowFamily);
		register(CSkillId.MOB_SLOW_18,           CSkillEffectPumpEnd::offSlowFamily);
		register(CSkillId.STATUS_FREEZE,         CSkillEffectPumpEnd::offStatusFreeze);
		register(CSkillId.NPC_MURYAN_HOLD,      CNpcMuryanHold::stop);

		register(CSkillId.STATUS_IGNITION,       CSkillEffectPumpEnd::offStatusIgnition);
		register(CSkillId.STATUS_QUAKE,          CSkillEffectPumpEnd::offStatusQuake);
		register(CSkillId.STATUS_SHOCK,          CSkillEffectPumpEnd::offStatusShock);

		register(CSkillId.STATUS_BRAVE,          CSkillEffectPumpEnd::offBraveSpeedReset);
		register(CSkillId.STATUS_FRUIT,          CSkillEffectPumpEnd::offBraveSpeedReset);
		register(CSkillId.STATUS_ELFBRAVE,       CSkillEffectPumpEnd::offBraveSpeedReset);

		register(CSkillId.STATUS_HASTE,          CSkillEffectPumpEnd::offHasteFamily);

		register(CSkillId.STATUS_UNDERWATER_BREATH, CSkillEffectPumpEnd::offUnderwaterBreath);
		register(CSkillId.STATUS_WISDOM_POTION,  CSkillEffectPumpEnd::offWisdomPotion);

		register(CSkillId.STATUS_CHAT_PROHIBITED, CSkillEffectPumpEnd::offChatProhibited);

		register(CSkillId.STATUS_CASHSCROLL,     CSkillEffectPumpEnd::offCashScroll);
		register(CSkillId.STATUS_CASHSCROLL2,    CSkillEffectPumpEnd::offCashScroll);
		register(CSkillId.STATUS_CASHSCROLL3,    CSkillEffectPumpEnd::offCashScroll);
		register(CSkillId.STATUS_CASHSCROLL4,    CSkillEffectPumpEnd::offCashScroll);
		register(CSkillId.STATUS_CASHSCROLL5,    CSkillEffectPumpEnd::offCashScroll);
		register(CSkillId.STATUS_CASHSCROLL6,    CSkillEffectPumpEnd::offCashScroll);

		register(CSkillId.STATUS_POISON,         CSkillEffectPumpEnd::offPoison);

		register(CSkillId.성혈버프,               CSkillEffectPumpEnd::offSeonghyeolBuff);

		register(CSkillId.COMA_A,                CSkillEffectPumpEnd::offComa);
		register(CSkillId.COMA_B,                CSkillEffectPumpEnd::offComa);

		register(CSkillId.FEATHER_BUFF_A,        CSkillEffectPumpEnd::offFeatherBuff);
		register(CSkillId.FEATHER_BUFF_B,        CSkillEffectPumpEnd::offFeatherBuff);
		register(CSkillId.FEATHER_BUFF_C,        CSkillEffectPumpEnd::offFeatherBuff);
		register(CSkillId.FEATHER_BUFF_D,        CSkillEffectPumpEnd::offFeatherBuff);


		register(CSkillId.ANTA_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.FAFU_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.LIND_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.VALA_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.BIRTH_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.SHAPE_MAAN, CSkillEffectPumpEnd::offDragonMaan);
		register(CSkillId.LIFE_MAAN, CSkillEffectPumpEnd::offDragonMaan);

		register(CSkillId.ANTA_BUFF, CSkillEffectPumpEnd::offDragonBlood);
		register(CSkillId.FAFU_BUFF, CSkillEffectPumpEnd::offDragonBlood);
		register(CSkillId.RIND_BUFF, CSkillEffectPumpEnd::offDragonBlood);

		register(CSkillId.STATUS_DRAGON_PEARL, CSkillEffectPumpEnd::offDragonPearl);

		register(CSkillId.BOUNCE_ATTACK, CSkillEffectPumpEnd::offBounceAttack);

		register(CSkillId.COUNTER_MIRROR, CSkillEffectPumpEnd::offCounterMirror);

		register(CSkillId.DECREASE_WEIGHT, CSkillEffectPumpEnd::offReduceOrDecreaseWeight);
		register(CSkillId.REDUCE_WEIGHT,   CSkillEffectPumpEnd::offReduceOrDecreaseWeight);

		register(CSkillId.RINDVIOR_WIND_SHACKLE,   CSkillEffectPumpEnd::offWindShackleIcon);
		register(CSkillId.RINDVIOR_WIND_SHACKLE_1, CSkillEffectPumpEnd::offWindShackleIcon);
		register(CSkillId.DRAKE_WIND_SHACKLE,      CSkillEffectPumpEnd::offWindShackleIcon);

		register(CSkillId.STORM_EYE,  CSkillEffectPumpEnd::offStormEye);
		register(CSkillId.STORM_SHOT, CSkillEffectPumpEnd::offStormShot);
		register(CSkillId.BERSERKERS, CSkillEffectPumpEnd::offBerserkers);
		
		register(CSkillId.MAJESTY, CSkillEffectPumpEnd::offMajesty);
		register(CSkillId.BURNING_SPIRIT, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.IMMUNE_TO_HARM, CSkillEffectPumpEnd::offImmuneToHarm);

		register(CSkillId.FOCUS_SPRITS, CSkillEffectPumpEnd::offFocusSpirits);

		register(CSkillId.CUBE_RICH, CSkillEffectPumpEnd::offCubeRich);
		register(CSkillId.CUBE_GOLEM, CSkillEffectPumpEnd::offCubeGolem);
		register(CSkillId.CUBE_OGRE, CSkillEffectPumpEnd::offCubeOgre);
		register(CSkillId.CUBE_AVATAR, CSkillEffectPumpEnd::offCubeAvatar);

		register(CSkillId.IMPACT, CSkillEffectPumpEnd::offImpact);

		register(CSkillId.LUCIFER, CSkillEffectPumpEnd::offLucifer);
		register(CSkillId.BLOW_ATTACK, CSkillEffectPumpEnd::offBlowAttack);
		register(CSkillId.ARMOR_BRAKE, CSkillEffectPumpEnd::offArmorBrake);

		register(CSkillId.GRACE_AVATAR, CSkillEffectPumpEnd::offGraceAvatar);

		register(CSkillId.DRESS_EVASION, CSkillEffectPumpEnd::offDressEvasion);
		register(CSkillId.AQUA_PROTECTER, CSkillEffectPumpEnd::offAquaProtecter);
		register(CSkillId.SOLID_CARRIAGE, CSkillEffectPumpEnd::offSolidCarriage);

		register(CSkillId.GUARD_BREAK, CSkillEffectPumpEnd::offGuardBreak);
		register(CSkillId.STRIKER_GALE, CSkillEffectPumpEnd::offStrikerGale);

		register(CSkillId.CLEAR_MIND, CSkillEffectPumpEnd::offClearMind);

		register(CSkillId.SHADOW_FANG, CSkillEffectPumpEnd::offWeaponBuff);
		register(CSkillId.BLESS_WEAPON, CSkillEffectPumpEnd::offWeaponBuff);
		register(CSkillId.ENCHANT_WEAPON, CSkillEffectPumpEnd::offWeaponBuff);
		register(CSkillId.BLESSED_ARMOR, CSkillEffectPumpEnd::offBlessedArmor);

		register(CSkillId.CYCLONE, CSkillEffectPumpEnd::offCyclone);

		register(CSkillId.SHINING_ARMOR, CSkillEffectPumpEnd::offShiningArmor);
		register(CSkillId.USER_WANTED, CSkillEffectPumpEnd::offWanted);
		register(CSkillId.USER_WANTED1, CSkillEffectPumpEnd::offWanted);
		register(CSkillId.hp300, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.mp300, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.대미지감소5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.ac5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.mr15, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.모든속성저항20, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.힘3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.덱3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.콘3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.위즈3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.인트3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.pvp대미지7, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.근거리대미지5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.원거리대미지5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.근거리명중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.원거리명중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.sp5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.마법적중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.기술내성8, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.정령내성8, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.용언내성3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.공포내성3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.모든내성3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.정령적중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.모든적중3, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.pvp감소7, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.기술적중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.용언적중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.공포적중5, CSkillEffectPumpEnd::offPersistentPotential);
		register(CSkillId.HOLY_WEAPON, CSkillEffectPumpEnd::offWeaponBuff);

		register(CSkillId.MOEBIUS, CSkillEffectPumpEnd::offMoebius);

		register(CSkillId.SCALES_EARTH_DRAGON, CSkillEffectPumpEnd::offScalesEarthDragon);
		register(CSkillId.SCALES_WATER_DRAGON, CSkillEffectPumpEnd::offScalesWaterDragon);
		register(CSkillId.SCALES_RINDVIOR_DRAGON, CSkillEffectPumpEnd::offScalesRindviorDragon);
		register(CSkillId.SCALES_FIRE_DRAGON, CSkillEffectPumpEnd::offScalesFireDragon);

		register(CSkillId.IllUSION_OGRE, CSkillEffectPumpEnd::offIllusionOgre);
		register(CSkillId.IllUSION_LICH, CSkillEffectPumpEnd::offIllusionLich);
		register(CSkillId.IllUSION_DIAMONDGOLEM, CSkillEffectPumpEnd::offIllusionDiamondGolem);
		register(CSkillId.IllUSION_AVATAR, CSkillEffectPumpEnd::offIllusionAvatar);

		register(CSkillId.REDUCTION_ARMOR, CSkillEffectPumpEnd::offReductionArmor);
		register(CSkillId.FREEZEENG_ARMOR, CSkillEffectPumpEnd::offFreezeengArmor);

		register(CSkillId.ENCHANT_ACURUCY, CSkillEffectPumpEnd::offEnchantAcurucy);

		register(CSkillId.PRIDE,
				(target, id) -> offScaledHp(target, id, CSkillEffect.MaxHp.PRIDE));
		register(CSkillId.GIGANTIC,
				(target, id) -> offScaledHp(target, id, CSkillEffect.MaxHp.GIGANTIC));

		register(CSkillId.EAGGLE_EYE, CSkillEffectPumpEnd::offEaggleEye);

		register(CSkillId.ABSOLUTE_BARRIER, CSkillEffectPumpEnd::offNoop);
		
		register(CSkillId.POWERRIP,        CSkillEffectPumpEnd::offPowerRip);
		register(CSkillId.DESPERADO,       CSkillEffectPumpEnd::offDesperado);
		register(CSkillId.ADVANCE_SPIRIT,  CSkillEffectPumpEnd::offAdvanceSpirit);
		register(CSkillId.HASTE,           CSkillEffectPumpEnd::offHasteFamily);
		register(CSkillId.GREATER_HASTE,   CSkillEffectPumpEnd::offHasteFamily);
		
		register(CSkillId.매직실드1, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.버닝샷, CSkillEffectPumpEnd::offBurningShot);
		register(CSkillId.매직실드2, CSkillEffectPumpEnd::offMagicShield2);
		register(CSkillId.엠파이어오버로드DG, CSkillEffectPumpEnd::offStunControlOverloadDg);
		register(CSkillId.이뮨투함블레이드, CSkillEffectPumpEnd::offImmuneBladeCustom);
		register(CSkillId.비전텔레포트, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.데몰리션대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.엘븐스트라이크대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.엘리멘탈대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.어드밴스대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.쉐도우대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.어벤저대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.버닝샷대기, CSkillEffectPumpEnd::offCooldownNotice);
		register(CSkillId.DRAGON_HUNTER_BLESS, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.격전의주문서, CSkillEffectPumpEnd::offBattleScroll);
		register(CSkillId.루돌프의버프, CSkillEffectPumpEnd::offRudolphBuff);
		register(CSkillId.HUNTER_BLESS2, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.프라임, CSkillEffectPumpEnd::offPrime);
		register(CSkillId.프라임1, CSkillEffectPumpEnd::offPrime1);
		register(CSkillId.프라임85, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.프라임90, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.프라임95, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.에테리얼, CSkillEffectPumpEnd::offSimpleInventoryIcon);
		register(CSkillId.리버레이션, CSkillEffectPumpEnd::offLiberation);
		register(CSkillId.잠재력저지먼트1, CSkillEffectPumpEnd::offJudgment);
		register(CSkillId.잠재력저지먼트2, CSkillEffectPumpEnd::offJudgment);
		register(CSkillId.잠재력저지먼트3, CSkillEffectPumpEnd::offJudgment);
		register(CSkillId.잠재력저지먼트4, CSkillEffectPumpEnd::offJudgment);
		register(CSkillId.잠재력저지먼트5, CSkillEffectPumpEnd::offJudgment);
		register(CSkillId.할파스, CSkillEffectPumpEnd::offHalpas);
		register(CSkillId.할파스의신의, CSkillEffectPumpEnd::offHalpasGod);
		register(CSkillId.할파스의신의PVP, CSkillEffectPumpEnd::offHalpasGodPvp);
		register(CSkillId.잠재력소울, CSkillEffectPumpEnd::offPotentialSoul);
		register(CSkillId.잠재력소울스킬, CSkillEffectPumpEnd::offPotentialSoulSkill);
		register(CSkillId.가드피어효과, CSkillEffectPumpEnd::offGuardFearEffect);
		register(CSkillId.가드피어호러효과, CSkillEffectPumpEnd::offGuardFearHorrorEffect);
	//	register(800018, CSkillEffectPumpEnd::offTikalRespawn);
	//	register(800019, CSkillEffectPumpEnd::offTikalRespawn);
		register(CSkillId.전투지휘, CSkillEffectPumpEnd::offCombatCommand);
		register(CSkillId.DELAY, CSkillEffectPumpEnd::offDelay);
		register(CSkillId.포텐셜, CSkillEffectPumpEnd::offPotential);
		register(CSkillId.어드밴스, CSkillEffectPumpEnd::offLegacyAdvance);
		register(CSkillId.STATUS_BLUE_POTION, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.STATUS_BLUE_POTION2, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.메티스축복주문서, CSkillEffectPumpEnd::offMetisBlessScroll);
		register(CSkillId.버서크, CSkillEffectPumpEnd::offBerserkCustom);
		register(CSkillId.버서크대기, CSkillEffectPumpEnd::offNoop);
		register(CSkillId.SIDE_OF_ME_BLESSING, CSkillEffectPumpEnd::offPlayerModifier);
		register(CSkillId.RE_START_BLESSING, CSkillEffectPumpEnd::offPlayerModifier);
		register(CSkillId.NEW_START_BLESSING, CSkillEffectPumpEnd::offPlayerModifier);
		register(CSkillId.LIFE_BLESSING, CSkillEffectPumpEnd::offPlayerModifier);
		register(CSkillId.COUNTER_BARRIER, CSkillEffectPumpEnd::offCounterBarrierLegacy);

		register(CSkillId.BUFF_특별한성장축복, CSkillEffectPumpEnd::offSpecialBuff);
		register(CSkillId.BUFF_특별한방어축복, CSkillEffectPumpEnd::offSpecialBuff);
		register(CSkillId.BUFF_특별한공격축복, CSkillEffectPumpEnd::offSpecialBuff);
	}

	/** Compatibility entry point. Definitions are frozen automatically during initialization. */
	public static void freeze() {
	}
	
	/** Compatibility entry point. Effect definitions are frozen after boot registration. */
	public static void register(int skillId, StopHandler handler) {
		CSkillInfo.registerPumpEnd(skillId, handler);
	}

	/** stop 처리 디스패치: 핸들러 있으면 처리, 없으면 NOT_HANDLED */
	public static StopResult dispatch(CCreature cha, int skillId) {
		final CSkillInfo info = CSkillInfo.get(skillId);
		final StopHandler h = info == null ? null : info.stopHandler();
		if (h == null) return StopResult.NOT_HANDLED;

		try {
			final StopResult r = h.pumpEnd(cha, skillId);
			return (r != null) ? r : StopResult.NOT_HANDLED;
		} catch (Throwable failure) {
			// A failure in an end handler must not disappear just because the
			// effect was registered as a legacy/stop-only skill.
			LOG.log(java.util.logging.Level.WARNING, "Skill stop failed: " + skillId, failure);
			return StopResult.NOT_HANDLED;
		}
	}

	/** 디버그/점검용: 해당 스킬 stop 핸들러 존재 여부 */
	public static boolean hasHandler(int skillId) {
		return getHandlerOrNull(skillId) != null;
	}

	/** 디버그용: 핸들러 직접 조회 */
	public static StopHandler getHandlerOrNull(int skillId) {
		final CSkillInfo effect = CSkillInfo.get(skillId);
		return effect == null ? null : effect.stopHandler();
	}






	private static StopResult offClanScroll(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		PcClanBuffEffects.notifyChange(pc, skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offBurningShot(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);

		return StopResult.HANDLED;
	}




	// ===== N_BUFF =====

	private static CSkillEffectPumpEnd.StopResult offNBuffPvpDmg(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4346, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffHpMp(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		final int handled = pc.RemoveInfectedSkillModifier(skillId);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		SC_IvenBuffIcon.send(pc, skillId, false, 4347, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffDmg(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4348, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffReduct(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4349, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffSp(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_IvenBuffIcon.send(pc, skillId, false, 4350, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffStun(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4351, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffHold(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4352, 0);
		return StopResult.HANDLED;
	}

	// dmg-attribute icons only

	private static StopResult offInventoryElementalTimer(CCreature target, int skillId) {
		if (!(target instanceof User pc)) return StopResult.NOT_HANDLED;
		SC_IvenBuffIcon.send(pc, skillId, false, 4342 + skillId - CSkillId.N_BUFF_WATER_DMG, 0);
		return StopResult.HANDLED;
	}

	// stat

	private static CSkillEffectPumpEnd.StopResult offNBuffStr(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4338, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffDex(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4339, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffInt(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4340, 0);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffWis(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4341, 0);
		return StopResult.HANDLED;
	}

	// elemental resist

	private static CSkillEffectPumpEnd.StopResult offNBuffWater(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4333, 0);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffWind(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4334, 0);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffEarth(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4335, 0);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffFire(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4336, 0);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offNBuffAllResist(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_IvenBuffIcon.send(pc, skillId, false, 4337, 0);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	// ===== misc =====

	private static CSkillEffectPumpEnd.StopResult offFear(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}

	private static CSkillEffectPumpEnd.StopResult offExpPotion(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		// The activation zone can differ from the expiry zone: close either icon ID.
		SC_InventoryIcon.icoEnd(pc, CSkillId.EXP_POTION);
		SC_InventoryIcon.icoEnd(pc, CSkillId.EXP_POTION + 1);
		return StopResult.HANDLED;
	}


	private static StopResult offMiso1(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		// 원본: 내용 없음 (NO-OP)
		return StopResult.HANDLED;
	}

	private static StopResult offMiso2(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offMiso3(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		cha.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offDragonSet(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}


	private static StopResult offHunterBless1(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}


    private static StopResult offPartyAura(CCreature cha, int skillId) {
        if (cha instanceof User pc) {
            pc.setReceivedAuraFromOwner(null);
            if (pc.removeSkillModifierFromOwner(skillId)) {
                SC_InventoryIcon.icoEnd(pc, CSkillId.아우라);
                SC_OwnCharStatus2.send(pc);
            }
        }
        return StopResult.HANDLED;
    }

    private static StopResult offPolyRingMaster(CCreature cha, int skillId) {
        CTransform.PumpEndTransformSkill(cha, skillId);
        return StopResult.HANDLED;
    }

	private static StopResult offThunderGrab(CCreature cha, int skillId) {
		// STATUS_FREEZE owns the actual bind lifetime.
		return cha instanceof CNPC ? StopResult.HANDLED : StopResult.NOT_HANDLED;
	}

	private static StopResult offSoulBarrier(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		// removed: pc.removeSkillEffect(SOUL_BARRIER);
		SC_InventoryIcon.icoEnd(pc, CSkillId.SOUL_BARRIER);
		return StopResult.HANDLED;
	}

	private static StopResult offDoubleBrake(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 2949, 0, false, true);
		return StopResult.HANDLED;
	}

	private static StopResult offExpBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		// Blessing can cross the threshold while active; never infer the old icon at expiry.
		SC_InventoryIcon.icoEnd(pc, CSkillId.EXP_BUFF);
		SC_InventoryIcon.icoEnd(pc, CSkillId.EXP_BUFF + 1);
		return StopResult.HANDLED;
	}

	private static StopResult offTitanlRising(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		// removed: pc.removeSkillEffect(TITANL_RISING);
		pc.setRisingUp(0);
		return StopResult.HANDLED;
	}

	private static StopResult offClanStance(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		if (skillId == CSkillId.CLAN_BUFF2) SC_OwnCharAttrDef.send(pc);
		SC_ServerMessage.send(pc, 4619, CSkillEffectActivation.clanStanceName(skillId));
		return StopResult.HANDLED;
	}





	private static StopResult offLevelUpBonus(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		SC_PacketBox.send(pc, 0, true, true);
		return StopResult.HANDLED;
	}

	private static StopResult offDragonPuple(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		SC_PacketBox.send(pc, 0, 1, true, true);
		return StopResult.HANDLED;
	}

	private static StopResult offDragonTopaz(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		SC_PacketBox.send(pc, 0, 2, true, true);
		return StopResult.HANDLED;
	}

	private static StopResult offStrIce(CCreature cha, int skillId) {
		if (cha instanceof User pc) {
			pc.removeSkillModifierFromOwner(skillId);
			SC_OwnCharStatus2.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offDexIce(CCreature cha, int skillId) {
		if (cha instanceof User  pc) {
			pc.removeSkillModifierFromOwner(skillId);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offIntIce(CCreature cha, int skillId) {
		if (cha instanceof User  pc) {
			pc.removeSkillModifierFromOwner(skillId);
			SC_OwnCharStatus2.send(pc);
			SC_SPMR.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offLight(CCreature cha, int skillId) {
		if (cha instanceof User) {
			if (!cha.isInvisble()) {
				User pc = (User) cha;
				pc.refreshLight();
			}
			return StopResult.HANDLED;
		}
		return StopResult.NOT_HANDLED;
	}

	private static StopResult offTrueTarget(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			TrueTargetManager.clear(pc);
		}
		SC_TrueTargetNew.broadcastFast(cha, cha.getId(), false);

		return StopResult.HANDLED;
	}

	private static StopResult offGlowingWeapon(CCreature cha, int skillId) {
		if (cha instanceof User pc) {
			pc.removeSkillModifierFromOwner(skillId);
			SC_SkillIconAura.send(pc, 113, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offGodBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}


	private static StopResult offNpcBloodBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		final int handled = pc.RemoveInfectedSkillModifier(skillId);
		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		if (skillId == CSkillId.BUFF_SAEL || skillId == CSkillId.BUFF_GUNTER) SC_OwnCharAttrDef.send(pc);
		SC_SPMR.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offShiningShield(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconAura.send(pc, 114, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offBraveMental(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconAura.send(pc, 116, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offShield(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconShield.send(pc, 1, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offBlindHiding(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		pc.delBlindHiding();
		return StopResult.HANDLED;
	}

	private static StopResult offShadowArmor(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SPMR.send(pc);
			// SC_SkillIconShield.send(pc, 3, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offDressDexterity(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_Dexup.send(pc, pc, 3, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offDressMighty(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_Strup.send(pc, pc, 3, 0);
		}
		return StopResult.HANDLED;
	}
	
	private static StopResult offPatience(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		
	    pc.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offEarthGuardian(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		
	    cha.removeSkillModifierFromOwner(skillId);
		SC_SkillIconShield.send(pc, 7, 0);
		return StopResult.HANDLED;
	}

	private static StopResult offResistMagic(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SPMR.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offResistElemental(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offElementalProtection(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offElementalFallDown(CCreature target, int skillId) {
		if (target instanceof User pc) {
			pc.removeSkillModifierFromOwner(skillId);
			SC_InventoryIcon.icoEnd(pc, skillId);
			SC_OwnCharAttrDef.send(pc);
			return StopResult.HANDLED;
		}
		if (target instanceof CNPC) {
			target.removeSkillModifierFromOwner(skillId);
			return StopResult.HANDLED;
		}
		return StopResult.NOT_HANDLED;
	}

	private static StopResult offIronSkin(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconShield.send(pc, 10, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offFireShield(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconShield.send(pc, 4, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offPhysicalEnchantStr(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			SC_Strup.send(pc, pc, 1, 0);		
		}
		return StopResult.HANDLED;
	}

	private static StopResult offPhysicalEnchantDex(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			SC_Dexup.send(pc, pc, 1, 0);			
		}
		return StopResult.HANDLED;
	}

	private static StopResult offEarthWeapon(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offInferno(CCreature cha, int skillId) {
		if (cha instanceof User) {
			SC_PacketBox.send(((User) cha), SC_PacketBox.UNLIMITED_ICON1, 755, false);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offFocusWave(CCreature cha, int skillId) {
		if (cha instanceof User pc) pc.clearFocusWaveFromOwner();
		return offBraveSpeedReset(cha, skillId);
	}

	private static StopResult offBraveSpeedReset(CCreature cha, int skillId) {
		BraveSpeedEffects.onEnd(cha, skillId);
		return StopResult.HANDLED;
	}

	// 크레이 혈흔



	// UI DG표시
	private static StopResult offUncannyDodge(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offBurningWeapon(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		if (cha instanceof User) {
			User pc = (User) cha;
			SC_SkillIconAura.send(pc, 162, 0);
		}
		return StopResult.HANDLED;
	}


	private static StopResult offAquaShot(CCreature cha, int skillId) {
		cha.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offInsight(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			pc.resetBaseMr();
		}
		return StopResult.HANDLED;
	}

	private static StopResult offTamFruitSync(CCreature cha, int skillId) {
		if (cha instanceof User pc) {
			TamFruitUseService.onTamSkillStopped(pc, skillId);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offShapeChange(CCreature cha, int skillId) {
        CTransform.PumpEndTransformSkill(cha, skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offFloatingEye(CCreature cha, int skillId) {
		if (cha instanceof User pc && pc.isBlind() && !pc.hasSkillEffect(skillId)) {
			SC_CurseBlind.send(pc, SC_CurseBlind.BLIND_ON);
			pc.hideBlindToInvis();
		}
		return StopResult.HANDLED;
	}

	private static StopResult offCurseBlindFamily(CCreature cha, int skillId) {
		// The removed timer is already absent. Do not clear client blindness
		// or floating-eye visibility while another independent source remains.
		if (cha instanceof User pc && !pc.isBlind()) {
			SC_CurseBlind.send(pc, 0);
			pc.hideBlindToInvis();
		}
		return StopResult.HANDLED;
	}

	private static StopResult offCurseParalyzeFamily(CCreature cha, int skillId) {
		if (cha instanceof User pc) {
			SC_Poison.send(pc, pc.getId(), 0);
			SC_Poison.broadcastFast(pc, pc.getId(), 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offWeaknessFamily(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offDiseaseFamily(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offHorrorOfDeath(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offPanic(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			pc.resetBaseMr();
		}
		return StopResult.HANDLED;
	}

	private static StopResult offMobBerserkers(CCreature cha, int skillId) {
		if (cha instanceof CNPC) {
			MovementSpeedEffects.endHaste(cha, skillId);
			BraveSpeedEffects.onEnd(cha, skillId);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offFreezeFamily(CCreature target, int skillId) {
		if (CCreatureSkillMod.HasSkillFreeze(target, skillId) || target.getId() == 0)
			return StopResult.HANDLED;
		if (target instanceof User pc) {
			if (pc.isParalyzed()) return StopResult.HANDLED;
			SC_Poison.send(pc, pc.getId(), 0);
			SC_Poison.broadcastFast(pc, pc.getId(), 0);
			if (CCreatureSkillMod.IsSkillFreeze(skillId))
				SC_Paralysis.send(pc, SC_Paralysis.TYPE_FREEZE, false);
		} else if (target instanceof CMonster || target instanceof CSummon
				 || target instanceof CCompanion) {
			SC_Poison.broadcastFast(target, target.getId(), 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offStunFamily(CCreature cha, int skillId) {
		if (cha instanceof User pc && !CCreatureSkillMod.HasStun(pc, skillId)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, false);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offSleepFamily(CCreature cha, int skillId) {
		if (CCreatureSkillMod.HasOtherSleep(cha, skillId)) return StopResult.HANDLED;
		if (cha instanceof User) {
			SC_Paralysis.send(((User) cha), SC_Paralysis.TYPE_SLEEP, false);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offSlowFamily(CCreature cha, int skillId) {
		MovementSpeedEffects.endSlow(cha, skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offStatusFreeze(CCreature cha, int skillId) {
		if (cha instanceof User pc && !pc.hasSkillEffect(CSkillId.NPC_MURYAN_HOLD)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, false);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offStatusIgnition(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.AddFireResist(-30);
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offStatusQuake(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.AddEarthResist(-30);
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offStatusShock(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.AddWindResist(-30);
			SC_OwnCharAttrDef.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offUnderwaterBreath(CCreature cha, int skillId) {
		if (cha instanceof User pc) {
			SC_SkillIconBlessOfEva.send(pc, pc.getId(), pc.getEquipment().evaIconDuration(0));
		}
		return StopResult.HANDLED;
	}

	private static StopResult offWisdomPotion(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			pc.removeSkillModifierFromOwner(skillId);
			SC_SkillIconWisdomPotion.send(pc, 0);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offChatProhibited(CCreature cha, int skillId) {
		if (cha instanceof User) {
			SC_ServerMessage.send(((User) cha), 288);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offCashScroll(CCreature target, int id) {
		if (target instanceof User pc) {
			pc.removeSkillModifierFromOwner(id);
			CSkillEffectActivation.notifyCashScrollStats(pc, id);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offPoison(CCreature cha, int skillId) {
		cha.curePoison();
		return StopResult.HANDLED;
	}

	private static StopResult offSeonghyeolBuff(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			final int handled = pc.RemoveInfectedSkillModifier(skillId);
			SC_InventoryIcon.icoEnd(pc, CSkillId.성혈버프);
			
			pc.SendUserHPInfo(handled);
			pc.SendUserMPInfo(handled);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offComa(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		if (skillId == CSkillId.COMA_B) SC_SPMR.send(pc);
		return StopResult.HANDLED;
	}


	private static StopResult offFeatherBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.HANDLED;
		final int handled = pc.RemoveInfectedSkillModifier(skillId);
		if (skillId == CSkillId.FEATHER_BUFF_A || skillId == CSkillId.FEATHER_BUFF_B) SC_SPMR.send(pc);
		else SC_OwnCharAttrDef.send(pc);
		if (skillId != CSkillId.FEATHER_BUFF_D) {
			pc.SendPartyStatusUpdate(handled);
			pc.SendUserHPInfo(handled);
			pc.SendUserMPInfo(handled);
		}
		return StopResult.HANDLED;
	}



	
	private static StopResult offDragonMaan(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		if (CSkillEffectActivation.hasDragonMaanSpellPower(skillId)) SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}







	private static StopResult offDragonBlood(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		SC_OwnCharStatus.send(pc);
		SC_PacketBox.send(pc, SC_PacketBox.DRAGONBLOOD, CSkillEffectActivation.dragonBloodIcon(skillId), 0);
		return StopResult.HANDLED;
	}



	private static StopResult offDragonPearl(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_Liquor.send(pc, pc.getId(), 0);
	        SC_PacketBox.send(pc, SC_PacketBox.DRAGON_PEARL, 0, 0);
	        SC_ServerMessage.send(pc, 185);
	        pc.setPearl(0);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offBounceAttack(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        cha.removeSkillModifierFromOwner(skillId);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCounterMirror(CCreature cha, int skillId) {
	    if (cha instanceof User pc) {
	    	cha.removeSkillModifierFromOwner(skillId);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offReduceOrDecreaseWeight(CCreature cha, int skillId) {
	    if (cha instanceof User pc) {
	    	cha.removeSkillModifierFromOwner(skillId);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offWindShackleIcon(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_SkillIconWindShackle.send(pc, pc.getId(), 0);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offStormEye(CCreature cha, int skillId) {
	    cha.removeSkillModifierFromOwner(skillId);
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_SkillIconAura.send(pc, 155, 0);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offStormShot(CCreature cha, int skillId) {
	    cha.removeSkillModifierFromOwner(skillId);
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_SkillIconAura.send(pc, 165, 0);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offBerserkers(CCreature cha, int skillId) {
	    cha.removeSkillModifierFromOwner(skillId);
	    return StopResult.HANDLED;
	}
	
	private static StopResult offMajesty(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.MAJESTY, 9518, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offImmuneToHarm(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.IMMUNE_TO_HARM, 1562, 315, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offFocusSpirits(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        cha.removeSkillModifierFromOwner(skillId);
	        sendEndNoti(pc, CSkillId.FOCUS_SPRITS, 4832, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCubeRich(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_SPMR.send(pc);
	        sendEndNoti(pc, CSkillId.CUBE_RICH, 5309, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCubeGolem(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_OwnCharAttrDef.send(pc);
	        sendEndNoti(pc, CSkillId.CUBE_GOLEM, 5314, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCubeOgre(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        sendEndNoti(pc, CSkillId.CUBE_OGRE, 5312, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCubeAvatar(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.CUBE_AVATAR, 5322, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offImpact(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_InventoryIcon.icoEnd(pc, CSkillId.IMPACT);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offLucifer(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.LUCIFER, 4503, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offBlowAttack(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.BLOW_ATTACK, 8843, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offArmorBrake(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.ARMOR_BRAKE, 4473, false);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offGraceAvatar(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);

	        sendEndNoti(pc, CSkillId.GRACE_AVATAR, 7427, 4741, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offDressEvasion(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
	        SC_OwnCharStatus.send(pc);
	        sendEndNotiMsgOnly(pc, CSkillId.DRESS_EVASION, 2203, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offAquaProtecter(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
	        sendEndNotiMsgOnly(pc, CSkillId.AQUA_PROTECTER, 2201, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offSolidCarriage(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        sendEndNotiMsgOnly(pc, CSkillId.SOLID_CARRIAGE, 2203, true);

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
	        SC_OwnCharStatus.send(pc);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offGuardBreak(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_OwnCharAttrDef.send(pc);

	        sendEndNotiMsgOnly(pc, CSkillId.GUARD_BREAK, 5110, false);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offStrikerGale(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNotiMsgOnly(pc, CSkillId.STRIKER_GALE, 2200, false);

	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
	        SC_OwnCharStatus.send(pc);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offClearMind(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);

	        sendEndNoti(pc, CSkillId.CLEAR_MIND, 5279, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offBlessedArmor(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_OwnCharStatus.send(pc);
	        sendEndNotiMsgOnly(pc, CSkillId.BLESSED_ARMOR, 2240, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offCyclone(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.CYCLONE, 5446, 5450, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offShiningArmor(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());

	        sendEndNoti(pc, CSkillId.SHINING_ARMOR, 9483, true);
	    }
	    return StopResult.HANDLED;
	}
	private static StopResult offPersistentPotential(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		switch (skillId) {
		case CSkillId.hp300 -> {
			if (pc.isInParty()) pc.getParty().refreshPartyMemberStatus(pc);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		}
		case CSkillId.콘3 -> {
			pc.setCurrentHp(Math.min(pc.getCurrentHp(), pc.getMaxHp()));
			if (pc.isInParty()) pc.getParty().refreshPartyMemberStatus(pc);
			SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		}
		case CSkillId.mp300 -> SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		case CSkillId.위즈3 -> {
			pc.setCurrentMp(Math.min(pc.getCurrentMp(), pc.getMaxMp()));
			SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
			SC_SPMR.send(pc);
		}
		case CSkillId.mr15, CSkillId.sp5 -> SC_SPMR.send(pc);
		case CSkillId.ac5, CSkillId.모든속성저항20 -> SC_OwnCharAttrDef.send(pc);
		default -> { }
		}
		sendLegacyEndNoti(pc, skillId, 0, true);
		return StopResult.HANDLED;
	}

	private static StopResult offWanted(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		SC_InventoryIcon.icoEnd(pc,
				skillId == CSkillId.USER_WANTED1 ? CSkillId.수배1 : CSkillId.수배);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		SC_OwnCharStatus2.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offWeaponBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		switch (skillId) {
		case CSkillId.BLESS_WEAPON -> sendScalesEndNoti(pc, skillId, 728, 2167, true);
		case CSkillId.HOLY_WEAPON -> sendScalesEndNoti(pc, skillId, 777, 718, true);
		case CSkillId.ENCHANT_WEAPON -> sendScalesEndNoti(pc, skillId, 5265, 2239, true);
		case CSkillId.SHADOW_FANG -> sendScalesEndNoti(pc, skillId, 1128, 2234, true);
		default -> throw new IllegalArgumentException("Unknown weapon buff " + skillId);
		}
		return StopResult.HANDLED;
	}







	private static StopResult offMoebius(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        sendEndNoti(pc, CSkillId.MOEBIUS, 9443, 5551, true);
	        SC_ServerMessage.send(pc, 5551);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offScalesEarthDragon(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_OwnCharAttrDef.send(pc);
	        SC_SPMR.send(pc);

	        sendScalesEndNoti(pc, CSkillId.SCALES_EARTH_DRAGON, 3182, 2420, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offScalesWaterDragon(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());

	        sendScalesEndNoti(pc, CSkillId.SCALES_WATER_DRAGON, 3184, 2424, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offScalesRindviorDragon(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);

	        sendScalesEndNoti(pc, CSkillId.SCALES_RINDVIOR_DRAGON, 8887, 5271, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offScalesFireDragon(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);

	        sendScalesEndNoti(pc, CSkillId.SCALES_FIRE_DRAGON, 3078, 2427, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offIllusionOgre(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        sendEndNoti(pc, CSkillId.IllUSION_OGRE, 3117, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offIllusionLich(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_SPMR.send(pc);
	        sendEndNoti(pc, CSkillId.IllUSION_LICH, 3115, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offIllusionDiamondGolem(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        SC_OwnCharAttrDef.send(pc);
	        sendEndNoti(pc, CSkillId.IllUSION_DIAMONDGOLEM, 3113, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offFreezeengArmor(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        pc.removeSkillModifierFromOwner(skillId);
	        SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());

	        sendEndNoti(pc, CSkillId.FREEZEENG_ARMOR, 9490, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offIllusionAvatar(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        cha.removeSkillModifierFromOwner(skillId);
	        sendEndNoti(pc, CSkillId.IllUSION_AVATAR, 3111, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offEnchantAcurucy(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        pc.removeSkillModifierFromOwner(skillId);
	        sendEndNoti(pc, CSkillId.ENCHANT_ACURUCY, 9487, true);
	    }
	    return StopResult.HANDLED;
	}

	private static StopResult offScaledHp(CCreature cha, int skillId, CSkillEffect.MaxHp effect) {
		if (cha instanceof User pc) {
			sendEndNotiMsgOnly(pc, skillId, effect.stopMessage, true);
			final int handled = pc.RemoveInfectedSkillModifier(skillId);
			pc.SendPartyStatusUpdate(handled);
			pc.SendUserHPInfo(handled);
		}
		return StopResult.HANDLED;
	}

	private static StopResult offEaggleEye(CCreature cha, int skillId) {
	    cha.removeSkillModifierFromOwner(skillId);
	    if (cha instanceof User) {
	        User pc = (User) cha;

	        sendEndNoti(pc, CSkillId.EAGGLE_EYE, 8490, true);
	    }
	    return StopResult.HANDLED;
	}


	

	private static StopResult offNoop(CCreature cha, int skillId) {
		return StopResult.HANDLED;
	}


	private static StopResult offMagicShield2(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		final String msg = "\\fA매직실드: 디버프마법면역이 해제되었습니다.";
		SC_InventoryIcon.icoEnd(pc, CSkillId.매직실드2);
		SC_SystemMessage.send(pc, msg);
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, msg);
		return StopResult.HANDLED;
	}

	private static StopResult offStunControlOverloadDg(CCreature cha, int skillId) {
		return cha instanceof User ? StopResult.HANDLED : StopResult.NOT_HANDLED;
	}

	private static StopResult offImmuneBladeCustom(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		SC_InventoryIcon.icoEnd(pc, CSkillId.이뮨투함블레이드);
		SC_SystemMessage.send(pc, "이뮨 투 함 블레이드가 사라졌습니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offCooldownNotice(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		String msg;
		if (skillId == CSkillId.비전텔레포트) {
			msg = "\\fA비전 텔레포트: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.데몰리션대기) {
			msg = "\\fA데몰리션: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.엘븐스트라이크대기) {
			msg = pc.getType() == 1
					? "\\fA블레이드 스턴: 쿨타임이 종료되었습니다."
					: "\\fA엘븐스트라이크: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.엘리멘탈대기) {
			msg = "\\fA엘리멘탈 가디언: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.어드밴스대기) {
			msg = "\\fA콜 클랜 어드밴스: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.쉐도우대기) {
			msg = "\\fA쉐도우 스탭: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.어벤저대기) {
			msg = "\\fA어벤저: 쿨타임이 종료되었습니다.";
		} else if (skillId == CSkillId.버닝샷대기) {
			msg = "\\fA버닝샷 : 쿨타임이 종료되었습니다.";
		} else {
			return StopResult.NOT_HANDLED;
		}

		SC_SystemMessage.send(pc, msg);
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, msg);
		return StopResult.HANDLED;
	}

	private static StopResult offBattleScroll(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offRudolphBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		pc.removeSkillModifierFromOwner(skillId);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offPrime(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);

		SC_InventoryIcon.icoEnd(pc, CSkillId.프라임);
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		SC_OwnCharStatus.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offPrime1(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		SC_InventoryIcon.icoEnd(pc, CSkillId.프라임);
		pc.removeSkillModifierFromOwner(skillId);

		SC_SPMR.send(pc);
		SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		SC_OwnCharAttrDef.send(pc);
		SC_OwnCharStatus.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offSimpleInventoryIcon(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		SC_InventoryIcon.icoEnd(pc, skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offLiberation(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		SC_InventoryIcon.icoEnd(pc, CSkillId.리버레이션);
		SC_SystemMessage.send(pc, "리버레이션의 효과가 사라집니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offJudgment(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		// The active modifier was already captured by the target owner at
		// first grant. Removing this skill leaves every other source intact.
		pc.removeSkillModifierFromOwner(skillId);
		if (skillId == CSkillId.잠재력저지먼트5) SC_SPMR.send(pc);
		else SC_OwnCharAttrDef.send(pc);
		SC_InventoryIcon.icoEnd(pc, CSkillId.저지먼트);
		SC_SystemMessage.send(pc, "저지먼트의 효과가 사라집니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offHalpas(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		SC_SystemMessage.send(((User) cha), "할파스의 효과가 사라집니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offHalpasGod(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.onHalphasDivineReuseTimerEnd();
		return StopResult.HANDLED;
	}

	private static StopResult offHalpasGodPvp(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.clearHalphasDivinePvpReduction();
		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\f3상승된 PVP대미지리덕션이 원래대로 돌아왔습니다");
		return StopResult.HANDLED;
	}

	private static StopResult offPotentialSoul(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		((User) cha).removeSkillEffect(CSkillId.잠재력소울스킬);
		return StopResult.HANDLED;
	}

	private static StopResult offPotentialSoulSkill(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		SC_InventoryIcon.icoEnd((User) cha, CSkillId.소프);
		return StopResult.HANDLED;
	}

	private static StopResult offGuardFearEffect(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		sendLegacyEndNoti(pc, CSkillId.가드피어효과, 5106, true);
		SC_SystemMessage.send(pc, "디스트로이:피어 효과가 사라집니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offGuardFearHorrorEffect(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.resetBaseMr();

		sendLegacyEndNoti(pc, CSkillId.가드피어호러효과, 5107, true);
		SC_OwnCharStatus.send(pc);
		SC_SystemMessage.send(pc, "디스트로이:호러오브데스 효과가 사라집니다.");
		return StopResult.HANDLED;
	}

	private static StopResult offCombatCommand(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		SC_TrueTargetNew.broadcastFast(cha, cha.getId(), false);
		return StopResult.HANDLED;
	}

	private static StopResult offDelay(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		if (!pc.hasSkillEffect(CSkillId.DELAY)) {
			SC_PacketBox.send(pc, SC_PacketBox.MINIGAME_END);
		}
		return StopResult.HANDLED;
	}


	private static StopResult offPotential(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);

		SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		SC_SPMR.send(pc);
		SC_OwnCharAttrDef.send(pc);
		SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
		SC_SystemMessage.send(pc, "포텐셜의 효과가 사라집니다.");
		return StopResult.HANDLED;
	}
	
	private static StopResult offSpecialBuff(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		if (skillId != CSkillId.BUFF_특별한성장축복) {
			final int handled = pc.RemoveInfectedSkillModifier(skillId);
			if (skillId == CSkillId.BUFF_특별한방어축복) pc.SendUserHPInfo(handled);
			else pc.SendUserMPInfo(handled);
			SC_OwnCharAttrDef.send(pc);
			SC_SPMR.send(pc);
		}
		SC_InventoryIcon.icoEnd(pc, skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offLegacyAdvance(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);

		SC_HpUpdate.send(pc, pc.getCurrentHp(), pc.getMaxHp());
		if (pc.isInParty()) {
			pc.getParty().refreshPartyMemberStatus(pc);
		}
		SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
		return StopResult.HANDLED;
	}

	private static StopResult offMetisBlessScroll(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;
		final int handled = pc.RemoveInfectedSkillModifier(skillId);
		SC_SPMR.send(pc);

		pc.SendUserHPInfo(handled);
		pc.SendUserMPInfo(handled);
		return StopResult.HANDLED;
	}

	private static StopResult offBerserkCustom(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		pc.removeSkillModifierFromOwner(skillId);
		SC_SystemMessage.send(pc, "버서크 효과가 사라집니다.");
		SC_OwnCharAttrDef.send(pc);
		return StopResult.HANDLED;
	}

	private static StopResult offPlayerModifier(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		return StopResult.HANDLED;
	}

	private static StopResult offNormalBlessing(CCreature cha, int skillId) {
		if (!(cha instanceof User pc)) return StopResult.NOT_HANDLED;
		pc.removeSkillModifierFromOwner(skillId);
		SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 12536, 0);
		return StopResult.HANDLED;
	}

	private static StopResult offCounterBarrierLegacy(CCreature cha, int skillId) {
		if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
		User pc = (User) cha;

		// The sprite alone is not proof of an active ring effect. Never grant
		// ring bonuses when only COUNTER_BARRIER is ending.
		if (pc.getCurrentSpriteId() == 21169 && pc.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
			int keepTime = pc.getSkillEffectTimeSec(CSkillId.POLY_RING_MASTER);
			pc.Transform(21140,
					keepTime,
					TransformType.ITEM_MAGIC,
					true);
		}
		return StopResult.HANDLED;
	}

	private static void sendLegacyEndNoti(
			User pc,
			int spellId,
			int endStrId,
			boolean isGood) {

		l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
		int notiWire_spellId = 0;
		int notiWire_duration = 0;
		int notiWire_endStrId = 0;
		boolean notiWire_isGood = false;
		int notiWire_bit = 0;


		{ notiWire_bit |= 1; notiWire_notiType = eNotiType.END; }
		{ notiWire_bit |= 2; notiWire_spellId = spellId; }
		{ notiWire_bit |= 4; notiWire_duration = 0; }
		if (endStrId > 0) {
			{ notiWire_bit |= 512; notiWire_endStrId = endStrId; }
		}
		{ notiWire_bit |= 1024; notiWire_isGood = isGood; }
		SC_SPELL_BUFF_NOTI.sendFields(
		        pc, notiWire_notiType, notiWire_spellId, notiWire_duration, null, 0, 0, 0, 0, 0, notiWire_endStrId,
		        notiWire_isGood, 0, 0, 0, notiWire_bit);
	}


	private static void sendEndNoti(User pc, int spellId, int offIconId, int endStrId, boolean isGood) {
		l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
		int notiWire_spellId = 0;
		int notiWire_duration = 0;
		int notiWire_offIconId = 0;
		int notiWire_endStrId = 0;
		boolean notiWire_isGood = false;
		int notiWire_bit = 0;


	    { notiWire_bit |= 1; notiWire_notiType = eNotiType.END; }
	    { notiWire_bit |= 2; notiWire_spellId = (notiSpellId(spellId)); }
	    { notiWire_bit |= 4; notiWire_duration = 0; }
	    if (offIconId > 0) { notiWire_bit |= 32; notiWire_offIconId = offIconId; }
	    if (endStrId > 0) { notiWire_bit |= 512; notiWire_endStrId = endStrId; }
	    { notiWire_bit |= 1024; notiWire_isGood = isGood; }
	    SC_SPELL_BUFF_NOTI.sendFields(
	            pc, notiWire_notiType, notiWire_spellId, notiWire_duration, null, 0, notiWire_offIconId, 0, 0, 0,
	            notiWire_endStrId, notiWire_isGood, 0, 0, 0, notiWire_bit);
	}
	
	private static void sendScalesEndNoti(User pc, int spellId, int offIconId, int endStrId, boolean isGood) {
		l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
		int notiWire_spellId = 0;
		int notiWire_duration = 0;
		int notiWire_offIconId = 0;
		int notiWire_endStrId = 0;
		boolean notiWire_isGood = false;
		int notiWire_bit = 0;


	    { notiWire_bit |= 1; notiWire_notiType = eNotiType.END; }
	    { notiWire_bit |= 2; notiWire_spellId = spellId; }
	    { notiWire_bit |= 4; notiWire_duration = 0; }
	    if (offIconId > 0) { notiWire_bit |= 32; notiWire_offIconId = offIconId; }
	    if (endStrId > 0) { notiWire_bit |= 512; notiWire_endStrId = endStrId; }
	    { notiWire_bit |= 1024; notiWire_isGood = isGood; }
	    SC_SPELL_BUFF_NOTI.sendFields(
	            pc, notiWire_notiType, notiWire_spellId, notiWire_duration, null, 0, notiWire_offIconId, 0, 0, 0,
	            notiWire_endStrId, notiWire_isGood, 0, 0, 0, notiWire_bit);
	}


	private static void sendEndNoti(User pc, int spellId, int offIconId, boolean isGood) {
	    sendEndNoti(pc, spellId, offIconId, 0, isGood);
	}

	private static void sendEndNotiMsgOnly(User pc, int spellId, int endStrId, boolean isGood) {
	    sendEndNoti(pc, spellId, 0, endStrId, isGood);
	}
	
	private static StopResult offAbsoluteBlade(CCreature cha, int skillId) {
		if (cha instanceof User) {
			User pc = (User) cha;
			sendEndNoti(pc, CSkillId.ABSOLUTE_BLADE, 7432, 4742, true);
		}
		return StopResult.HANDLED;
	}
	
	private static StopResult offReductionArmor(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        sendEndNoti(pc, CSkillId.REDUCTION_ARMOR, 1889, 2197, true);
	    }
	    return StopResult.HANDLED;
	}

	
	private static StopResult offPowerRip(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_Paralysis.send(pc, SC_Paralysis.TYPE_RIP, false);
	        return StopResult.HANDLED;
	    }

	    if (cha instanceof CMonster
	            || cha instanceof CSummon
	            
	            || cha instanceof CCompanion) {
	        return StopResult.HANDLED;
	    }

	    return StopResult.NOT_HANDLED;
	}

	private static StopResult offDesperado(CCreature cha, int skillId) {
	    if (cha instanceof User) {
	        User pc = (User) cha;
	        SC_Paralysis.send(pc, SC_Paralysis.TYPE_PERADO, false);
	    }

	    cha.Desperadolevel = 0;
	    return StopResult.HANDLED;
	}

	private static StopResult offAdvanceSpirit(CCreature cha, int skillId) {
	    if (!(cha instanceof User)) return StopResult.NOT_HANDLED;
	    User pc = (User) cha;

	    final int handled = pc.RemoveInfectedSkillModifier(skillId);

	    pc.SendUserHPInfo(handled);
	    pc.SendPartyStatusUpdate(handled);
	    pc.SendUserMPInfo(handled);

	    l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
	    int notiWire_spellId = 0;
	    int notiWire_duration = 0;
	    int notiWire_offIconId = 0;
	    boolean notiWire_isGood = false;
	    int notiWire_bit = 0;


	    { notiWire_bit |= 1; notiWire_notiType = eNotiType.END; }
	    { notiWire_bit |= 2; notiWire_spellId = (notiSpellId(CSkillId.ADVANCE_SPIRIT)); }
	    { notiWire_bit |= 4; notiWire_duration = 0; }
	    { notiWire_bit |= 32; notiWire_offIconId = 2180; }
	    { notiWire_bit |= 1024; notiWire_isGood = true; }
	    SC_SPELL_BUFF_NOTI.sendFields(
	            pc, notiWire_notiType, notiWire_spellId, notiWire_duration, null, 0, notiWire_offIconId, 0, 0, 0, 0,
	            notiWire_isGood, 0, 0, 0, notiWire_bit);

	    return StopResult.HANDLED;
	}

	private static StopResult offHasteFamily(CCreature cha, int skillId) {
		MovementSpeedEffects.endHaste(cha, skillId);
		return StopResult.HANDLED;
	}
	
	private static int notiSpellId(int spellId) {
	    if (spellId <= 0) return spellId;
	    return spellId - 1;
	}
}
