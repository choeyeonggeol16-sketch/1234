// 스킬 종류별 예외와 중복 버프 해제 규칙을 처리한다.
package l1j.server.server.model.character.skill.helper;

import static l1j.server.server.model.character.skill.CSkillId.ABSOLUTE_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.ADDITIONAL_FIRE;
import static l1j.server.server.model.character.skill.CSkillId.ADVANCE_SPIRIT;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_1;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_10;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_2;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_3;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_4;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_5;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_6;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_7;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_8;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_9;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_SHOCKSTUN;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_PROTECTER;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_SHOT;
import static l1j.server.server.model.character.skill.CSkillId.AREA_OF_SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.ARMOR_BRAKE;
import static l1j.server.server.model.character.skill.CSkillId.BIRTH_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.BLESSED_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.BLESS_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.BLOOD_LUST;
import static l1j.server.server.model.character.skill.CSkillId.BLOW_ATTACK;
import static l1j.server.server.model.character.skill.CSkillId.BONE_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.BOUNCE_ATTACK;
import static l1j.server.server.model.character.skill.CSkillId.BURNING_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.CANCELLATION;
import static l1j.server.server.model.character.skill.CSkillId.CLANBUFF_YES;
import static l1j.server.server.model.character.skill.CSkillId.CLEAR_MIND;
import static l1j.server.server.model.character.skill.CSkillId.COMA_A;
import static l1j.server.server.model.character.skill.CSkillId.COMA_B;
import static l1j.server.server.model.character.skill.CSkillId.CONFUSION;
import static l1j.server.server.model.character.skill.CSkillId.COOK_DEX;
import static l1j.server.server.model.character.skill.CSkillId.COOK_DEX_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_GROW;
import static l1j.server.server.model.character.skill.CSkillId.COOK_GROW_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_INT;
import static l1j.server.server.model.character.skill.CSkillId.COOK_INT_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR_12;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_DETECTION;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_MIRROR;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_AVATAR;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_GOLEM;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_OGRE;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_RICH;
import static l1j.server.server.model.character.skill.CSkillId.CURSE_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.CURSE_PARALYZE;
import static l1j.server.server.model.character.skill.CSkillId.CYCLONE;
import static l1j.server.server.model.character.skill.CSkillId.DANCING_BLADES;
import static l1j.server.server.model.character.skill.CSkillId.DARKNESS;
import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.DECREASE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.DESPERADO;
import static l1j.server.server.model.character.skill.CSkillId.DETECTION;
import static l1j.server.server.model.character.skill.CSkillId.DISEASE;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_HUNTER_BLESS;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_SET;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_SKIN;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_DEXTERITY;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_EVASION;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_MIGHTY;
import static l1j.server.server.model.character.skill.CSkillId.EAGGLE_EYE;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_BIND;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_FALL_DOWN;
import static l1j.server.server.model.character.skill.CSkillId.EMPIRE;
import static l1j.server.server.model.character.skill.CSkillId.ENCHANT_ACURUCY;
import static l1j.server.server.model.character.skill.CSkillId.ENCHANT_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.ERASE_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.EXP_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.EXP_POTION;
import static l1j.server.server.model.character.skill.CSkillId.EXTRA_HEAL;
import static l1j.server.server.model.character.skill.CSkillId.EYE_OF_DRAGON;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.FEAR;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_A;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_B;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_C;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_D;
import static l1j.server.server.model.character.skill.CSkillId.FIRE_SHIELD;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_SPRITS;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_WAVE;
import static l1j.server.server.model.character.skill.CSkillId.FOG_OF_SLEEPING;
import static l1j.server.server.model.character.skill.CSkillId.FOU_SLAYER;
import static l1j.server.server.model.character.skill.CSkillId.FREEZEENG_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.FULL_HEAL;
import static l1j.server.server.model.character.skill.CSkillId.GIGANTIC;
import static l1j.server.server.model.character.skill.CSkillId.GREATER_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.GREATER_HEAL;
import static l1j.server.server.model.character.skill.CSkillId.GUARD_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.God_buff;
import static l1j.server.server.model.character.skill.CSkillId.HASTE;
import static l1j.server.server.model.character.skill.CSkillId.HEAL;
import static l1j.server.server.model.character.skill.CSkillId.HEAL_ALL;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WALK;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.HORROR_OF_DEATH;
import static l1j.server.server.model.character.skill.CSkillId.HUNTER_BLESS;
import static l1j.server.server.model.character.skill.CSkillId.HUNTER_BLESS1;
import static l1j.server.server.model.character.skill.CSkillId.HURRICANE;
import static l1j.server.server.model.character.skill.CSkillId.ICE_LANCE;
import static l1j.server.server.model.character.skill.CSkillId.IMMUNE_TO_HARM;
import static l1j.server.server.model.character.skill.CSkillId.INFERNO;
import static l1j.server.server.model.character.skill.CSkillId.INSIGHT;
import static l1j.server.server.model.character.skill.CSkillId.IRON_SKIN;
import static l1j.server.server.model.character.skill.CSkillId.IZE_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_AVATAR;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_DIAMONDGOLEM;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_LICH;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_OGRE;
import static l1j.server.server.model.character.skill.CSkillId.LIFE_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.LIND_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.LUCIFER;
import static l1j.server.server.model.character.skill.CSkillId.MAJESTY;
import static l1j.server.server.model.character.skill.CSkillId.MANA_DRAIN;
import static l1j.server.server.model.character.skill.CSkillId.MASS_TELEPORT;
import static l1j.server.server.model.character.skill.CSkillId.MIRROR_IMAGE;
import static l1j.server.server.model.character.skill.CSkillId.MOB_BASILL;
import static l1j.server.server.model.character.skill.CSkillId.MOB_COCA;
import static l1j.server.server.model.character.skill.CSkillId.MOB_CURSEPARALYZ1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_CURSEPARALYZ_18;
import static l1j.server.server.model.character.skill.CSkillId.MOB_CURSEPARALYZ_19;
import static l1j.server.server.model.character.skill.CSkillId.MOB_DISEASE_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_DISEASE_30;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_18;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_19;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_20;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SHOCKSTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SLOW_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SLOW_18;
import static l1j.server.server.model.character.skill.CSkillId.MOB_WEAKNESS_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_WINDSHACKLE_1;
import static l1j.server.server.model.character.skill.CSkillId.MOVING_ACCELERATION;
import static l1j.server.server.model.character.skill.CSkillId.Maeno_STUN;
import static l1j.server.server.model.character.skill.CSkillId.Mob_RANGESTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.NATURES_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.NPC_MURYAN_HOLD;
import static l1j.server.server.model.character.skill.CSkillId.NPC_STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.OMAN_CANCELLATION;
import static l1j.server.server.model.character.skill.CSkillId.OMAN_STUN;
import static l1j.server.server.model.character.skill.CSkillId.PANIC;
import static l1j.server.server.model.character.skill.CSkillId.PAP_DEATH_HELL;
import static l1j.server.server.model.character.skill.CSkillId.PAP_DEATH_PORTION;
import static l1j.server.server.model.character.skill.CSkillId.PAP_FIVEPEARLBUFF;
import static l1j.server.server.model.character.skill.CSkillId.PAP_MAGICALPEARLBUFF;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE1;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE11;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE12;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE3;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE5;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE6;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE7;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE8;
import static l1j.server.server.model.character.skill.CSkillId.PAP_PREDICATE9;
import static l1j.server.server.model.character.skill.CSkillId.PAP_REDUCE_HELL;
import static l1j.server.server.model.character.skill.CSkillId.PATIENCE;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_DEX;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_STR;
import static l1j.server.server.model.character.skill.CSkillId.POLLUTE_WATER;
import static l1j.server.server.model.character.skill.CSkillId.POLY_RING_MASTER;
import static l1j.server.server.model.character.skill.CSkillId.POWERRIP;
import static l1j.server.server.model.character.skill.CSkillId.PREDICATEDELAY;
import static l1j.server.server.model.character.skill.CSkillId.PRIDE;
import static l1j.server.server.model.character.skill.CSkillId.QUAKE;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_1;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_10_DEX;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_10_INT;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_10_STR;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_11_DEX;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_11_INT;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_11_STR;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_2;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_3;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_4;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_5;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_6;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_7;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_8;
import static l1j.server.server.model.character.skill.CSkillId.RANK_BUFF_9;
import static l1j.server.server.model.character.skill.CSkillId.REDUCE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.REDUCTION_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.REMOVE_CURSE;
import static l1j.server.server.model.character.skill.CSkillId.RETURN_TO_NATURE;
import static l1j.server.server.model.character.skill.CSkillId.SAND_STORM;
import static l1j.server.server.model.character.skill.CSkillId.SCALES_EARTH_DRAGON;
import static l1j.server.server.model.character.skill.CSkillId.SCALES_FIRE_DRAGON;
import static l1j.server.server.model.character.skill.CSkillId.SCALES_RINDVIOR_DRAGON;
import static l1j.server.server.model.character.skill.CSkillId.SCALES_WATER_DRAGON;
import static l1j.server.server.model.character.skill.CSkillId.SHADOW_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.SHADOW_FANG;
import static l1j.server.server.model.character.skill.CSkillId.SHAPE_CHANGE;
import static l1j.server.server.model.character.skill.CSkillId.SHAPE_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.SHIELD;
import static l1j.server.server.model.character.skill.CSkillId.SHINING_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.SLOW;
import static l1j.server.server.model.character.skill.CSkillId.SOLID_CARRIAGE;
import static l1j.server.server.model.character.skill.CSkillId.SOUL_OF_FLAME;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_DRAGON_PEARL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_ELFBRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.STORM_EYE;
import static l1j.server.server.model.character.skill.CSkillId.STORM_SHOT;
import static l1j.server.server.model.character.skill.CSkillId.STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.Sand_worms;
import static l1j.server.server.model.character.skill.CSkillId.Sand_worms1;
import static l1j.server.server.model.character.skill.CSkillId.Sand_worms2;
import static l1j.server.server.model.character.skill.CSkillId.Sand_worms3;
import static l1j.server.server.model.character.skill.CSkillId.THUNDER_GRAB;
import static l1j.server.server.model.character.skill.CSkillId.TOMAHAWK;
import static l1j.server.server.model.character.skill.CSkillId.TOP_RANKER;
import static l1j.server.server.model.character.skill.CSkillId.TRIPLE_ARROW;
import static l1j.server.server.model.character.skill.CSkillId.UNCANNY_DODGE;
import static l1j.server.server.model.character.skill.CSkillId.VALA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.WEAKNESS;
import static l1j.server.server.model.character.skill.CSkillId.WEAPON_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.WIND_SHACKLE;
import static l1j.server.server.model.character.skill.CSkillId.miso1;
import static l1j.server.server.model.character.skill.CSkillId.miso2;
import static l1j.server.server.model.character.skill.CSkillId.miso3;
import static l1j.server.server.model.character.skill.CSkillId.메티스정성스프;
import static l1j.server.server.model.character.skill.CSkillId.메티스정성요리;
import static l1j.server.server.model.character.skill.CSkillId.메티스축복주문서;
import static l1j.server.server.model.character.skill.CSkillId.성혈버프;
import static l1j.server.server.model.character.skill.CSkillId.정상의가호;

import java.util.BitSet;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CBuffUtil;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.world.trap.CWorldTrapDB;
import l1j.server.server.shared.CObjectHash;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CSkillData;

public final class SkillUseHelper {
	private SkillUseHelper() {}

	private static final int LOW_MAX = 8192;

	private static final SkillIdSet S_EXCEPT_COUNTER_MAGIC = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_ICE_LANCE_BLOCK = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_ABSOLUTE_BARRIER_ALLOW = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_NPC_SINK_ALLOW = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_ERASE_ATK_EXCEPT = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_RECAST_SKIP_REFRESH = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_RECAST_EXCEPTION = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_BLOCKED_CASTLE_WAR = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_BLOCKED_SAFETY_ZONE = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_NOT_CANCELABLE = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet GROUPED_STUN_SKILLS = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet SHOCK_STUN_DURATION_SKILLS = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet STUN_LIKE_SKILLS = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_BLOCKED_ZONE_TYPE1 = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_USE_SKILL_SILENCE = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_COMMIT_SKIP_SKILLS = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_MAGIC_STACK_EXCEPT = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_SKILL_BLOCK = new SkillIdSet(LOW_MAX);

	private static final SkillIdSet S_EARTH_BIND_PC_ALLOW = new SkillIdSet(LOW_MAX);
	private static final SkillIdSet S_BOSS_BLOCKED_SKILL = new SkillIdSet(LOW_MAX);

	private static final int[] SCALE_SKILLS = {
			SCALES_EARTH_DRAGON,
			SCALES_WATER_DRAGON,
			SCALES_FIRE_DRAGON,
			SCALES_RINDVIOR_DRAGON,
	};

	private static final int[][] REPEAT_GROUPS = {
			{ EARTH_WEAPON, AQUA_SHOT, STORM_EYE, BURNING_WEAPON, STORM_SHOT },
			{ SHIELD, FIRE_SHIELD, IRON_SKIN },
			{ HOLY_WALK, BLOOD_LUST, MOVING_ACCELERATION, STATUS_BRAVE, STATUS_ELFBRAVE,
			  FOCUS_WAVE, HURRICANE, SAND_STORM, DANCING_BLADES },
			{ HASTE, GREATER_HASTE, STATUS_HASTE },
			{ PHYSICAL_ENCHANT_DEX, DRESS_DEXTERITY },
			{ PHYSICAL_ENCHANT_STR, DRESS_MIGHTY },
			{ COUNTER_MIRROR, DECREASE_WEIGHT, REDUCE_WEIGHT },
			{ FAFU_MAAN, ANTA_MAAN, LIND_MAAN, VALA_MAAN, LIFE_MAAN, BIRTH_MAAN, SHAPE_MAAN },
			{ PAP_FIVEPEARLBUFF, PAP_MAGICALPEARLBUFF },
			{ DRAGON_HUNTER_BLESS, HUNTER_BLESS, HUNTER_BLESS1},
			{ EXP_BUFF, EXP_POTION },
			{ ADVANCE_SPIRIT, GIGANTIC, PRIDE },
			{ DRAGON_SET },
			{ CUBE_OGRE, IllUSION_OGRE },
			{ CUBE_AVATAR, IllUSION_AVATAR },
			{ CUBE_GOLEM, IllUSION_DIAMONDGOLEM },
			{ CUBE_RICH, IllUSION_LICH },
	};

	static {
		int[] exceptCounter = {
				1,2,3,5,8,9,12,13,14,19,21,26,31,32,35,37,42,43,44,48,49,52,54,55,57,60,61,
				63,67,68,69,72,73,75,78,79, EMPIRE,SHOCK_STUN, ARMOR_BRAKE,REDUCTION_ARMOR, BOUNCE_ATTACK, SOLID_CARRIAGE, COUNTER_BARRIER, 97,98,99,100,101,102,104,
				105,106,107,109,110,111,113,114,115,116,117,118,129,130,131,132,134,137,138,146,147,148,149,150,151,155,156,158,159,
				161,163,164,165,166,168,169,170,171,181, SOUL_OF_FLAME, ADDITIONAL_FIRE, FOU_SLAYER, SCALES_EARTH_DRAGON, SCALES_FIRE_DRAGON, DRAGON_SKIN,
				SCALES_WATER_DRAGON, MIRROR_IMAGE, IllUSION_OGRE, SCALES_RINDVIOR_DRAGON, PATIENCE, IllUSION_DIAMONDGOLEM, IllUSION_LICH, IllUSION_AVATAR, INSIGHT,
				SHAPE_CHANGE, 10026,10027,10028,10029, 30060,30000,30078,30079,30011,30081,30082,30083,30080,30084,30010,30002,30086,
				OMAN_CANCELLATION, ANTA_MESSAGE_2, ANTA_MESSAGE_3, ANTA_MESSAGE_4, ANTA_MESSAGE_5, ANTA_MESSAGE_6, ANTA_MESSAGE_7, ANTA_MESSAGE_8, ANTA_MESSAGE_10,
				22034, OMAN_STUN, Maeno_STUN, PAP_PREDICATE1, PAP_PREDICATE3, PAP_PREDICATE5, PAP_PREDICATE6, PAP_PREDICATE7, PAP_PREDICATE8, PAP_PREDICATE9,
				PAP_PREDICATE11, PAP_PREDICATE12, DESPERADO, POWERRIP, INFERNO, MAJESTY
		};
		S_EXCEPT_COUNTER_MAGIC.addAll(exceptCounter);

		int[] iceBlock = {
				SHOCK_STUN, EMPIRE, DECAY_POTION, WEAPON_BREAK, SLOW, CURSE_PARALYZE,
				MANA_DRAIN, DARKNESS, FOG_OF_SLEEPING, ARMOR_BRAKE, EARTH_BIND,
				WIND_SHACKLE, POLLUTE_WATER, STRIKER_GALE, NPC_STRIKER_GALE, NPC_MURYAN_HOLD, GUARD_BREAK, FEAR,
				HORROR_OF_DEATH, PANIC, IllUSION_AVATAR, DESPERADO, POWERRIP
		};
		S_ICE_LANCE_BLOCK.addAll(iceBlock);

		int[] abAllow = {
				CURSE_BLIND, WEAPON_BREAK, DARKNESS, WEAKNESS, DISEASE,
				FOG_OF_SLEEPING, SLOW, CANCELLATION, SILENCE, DECAY_POTION,
				MASS_TELEPORT, DETECTION, IZE_BREAK, HORROR_OF_DEATH,
				COUNTER_DETECTION, GUARD_BREAK, ERASE_MAGIC, FEAR,
				PHYSICAL_ENCHANT_DEX, PHYSICAL_ENCHANT_STR, BLESS_WEAPON, IMMUNE_TO_HARM,
				REMOVE_CURSE, CONFUSION,

				Sand_worms, Sand_worms1, Sand_worms2, Sand_worms3,

				MOB_SLOW_1, MOB_SLOW_18, MOB_WEAKNESS_1, MOB_DISEASE_1,
				MOB_BASILL, MOB_SHOCKSTUN_30, MOB_RANGESTUN_19, MOB_RANGESTUN_18,
				MOB_DISEASE_30, MOB_WINDSHACKLE_1, MOB_COCA,
				MOB_CURSEPARALYZ_19, MOB_CURSEPARALYZ_18, MOB_CURSEPARALYZ1,
				Mob_RANGESTUN_30,

				ANTA_MESSAGE_1, ANTA_MESSAGE_2, ANTA_MESSAGE_3, ANTA_MESSAGE_4, ANTA_MESSAGE_5,
				ANTA_MESSAGE_6, ANTA_MESSAGE_7, ANTA_MESSAGE_8, ANTA_MESSAGE_9, ANTA_MESSAGE_10,

				OMAN_STUN, Maeno_STUN, OMAN_CANCELLATION
		};
		S_ABSOLUTE_BARRIER_ALLOW.addAll(abAllow);

		int[] sinkAllow = { DETECTION, IZE_BREAK, EYE_OF_DRAGON, COUNTER_DETECTION };
		S_NPC_SINK_ALLOW.addAll(sinkAllow);

		S_ERASE_ATK_EXCEPT.addAll(SHOCK_STUN, TRIPLE_ARROW, FOU_SLAYER, EMPIRE, DESPERADO);

		int[] skipRefresh = {
				STRIKER_GALE, GUARD_BREAK, EAGGLE_EYE, FOCUS_SPRITS, LUCIFER, CUBE_OGRE, CUBE_GOLEM, CYCLONE,
				CUBE_RICH, CUBE_AVATAR, IllUSION_OGRE, IllUSION_LICH, GIGANTIC,
				IllUSION_DIAMONDGOLEM, IllUSION_AVATAR, IMMUNE_TO_HARM,
				BLOW_ATTACK, PRIDE, MAJESTY, CLEAR_MIND, FREEZEENG_ARMOR,
				SHINING_ARMOR, ENCHANT_ACURUCY, SOLID_CARRIAGE, REDUCTION_ARMOR,
				DRESS_EVASION, ADVANCE_SPIRIT, SHADOW_FANG,
				HOLY_WEAPON, AQUA_PROTECTER, BLESS_WEAPON, ENCHANT_WEAPON, BLESSED_ARMOR
		};
		S_RECAST_SKIP_REFRESH.addAll(skipRefresh);

		int[] recastExcept = {
				SHOCK_STUN, BONE_BREAK, THUNDER_GRAB, EMPIRE, OMAN_STUN, Maeno_STUN,
				ANTA_MESSAGE_6, ANTA_MESSAGE_7, ANTA_MESSAGE_8,
				DRAGON_HUNTER_BLESS, miso1, miso2, DRAGON_SET, HUNTER_BLESS, HUNTER_BLESS1, miso3,
				ELEMENTAL_FALL_DOWN, FOCUS_WAVE, 성혈버프, DESPERADO
		};
		S_RECAST_EXCEPTION.addAll(recastExcept);

		S_BLOCKED_CASTLE_WAR.addAll(50, 69, 157, 66, 78, 116);

		S_BLOCKED_SAFETY_ZONE.addAll(69, 73, 66, 11, 123, 208, 67, 112);

		int[] notCancelable = {
				ABSOLUTE_BARRIER, ADVANCE_SPIRIT, SHOCK_STUN, REDUCTION_ARMOR, SOLID_CARRIAGE,
				COUNTER_BARRIER, COMA_A, COMA_B, ANTA_MAAN, FAFU_MAAN, MAJESTY,
				EXP_BUFF, LIND_MAAN, VALA_MAAN, BIRTH_MAAN, SHAPE_MAAN, IllUSION_LICH, IllUSION_DIAMONDGOLEM,
				LIFE_MAAN, ANTA_BUFF, FAFU_BUFF, ANTA_MESSAGE_6, ANTA_MESSAGE_7,
				ANTA_MESSAGE_8, PREDICATEDELAY, FEATHER_BUFF_A, FEATHER_BUFF_B,
				FEATHER_BUFF_C, FEATHER_BUFF_D, PAP_DEATH_PORTION, PAP_DEATH_HELL,
				PAP_REDUCE_HELL, STATUS_DRAGON_PEARL, UNCANNY_DODGE, DRESS_EVASION,
				SHADOW_ARMOR, OMAN_STUN, Maeno_STUN, SCALES_EARTH_DRAGON,
				SCALES_WATER_DRAGON, SCALES_FIRE_DRAGON, SCALES_RINDVIOR_DRAGON,
				COOK_STR, COOK_DEX, COOK_INT, COOK_GROW,
				COOK_STR_12, COOK_STR_1, COOK_DEX_1, COOK_INT_1, COOK_GROW_1,
				ARMOR_BRAKE, SHADOW_FANG, CLANBUFF_YES,
				God_buff, DESPERADO, MIRROR_IMAGE, TOP_RANKER,
				정상의가호, GIGANTIC, 메티스정성스프, 메티스정성요리, 메티스축복주문서,
				POLY_RING_MASTER, RANK_BUFF_1, RANK_BUFF_2, RANK_BUFF_3, RANK_BUFF_4,
				RANK_BUFF_5, RANK_BUFF_6, RANK_BUFF_7, RANK_BUFF_8, RANK_BUFF_9,
				RANK_BUFF_10_STR, RANK_BUFF_10_DEX, RANK_BUFF_10_INT, RANK_BUFF_11_STR,
				RANK_BUFF_11_DEX, RANK_BUFF_11_INT
		};
		S_NOT_CANCELABLE.addAll(notCancelable);

		int[] useSkillSilence = {
		        CSkillId.SHOCK_STUN,
		        CSkillId.REDUCTION_ARMOR,
		        CSkillId.BOUNCE_ATTACK,
		        CSkillId.SOLID_CARRIAGE,
		        CSkillId.COUNTER_BARRIER,
		        CSkillId.PRIDE,
		        CSkillId.BLOW_ATTACK,
		        CSkillId.HOWL,
		        CSkillId.POWERRIP,
		        CSkillId.DESPERADO,
		        CSkillId.TOMAHAWK,
		        CSkillId.GIGANTIC,
		        CSkillId.TITANL_RISING,
		        CSkillId.ABSOLUTE_BLADE,
		        CSkillId.BURNING_SLASH,
		        CSkillId.FOU_SLAYER
		};
		S_USE_SKILL_SILENCE.addAll(useSkillSilence);

		GROUPED_STUN_SKILLS.addAll(
				MOB_SHOCKSTUN_30,
				MOB_RANGESTUN_20,
				MOB_RANGESTUN_19,
				MOB_RANGESTUN_18,
				Mob_RANGESTUN_30,
				ANTA_MESSAGE_6,
				ANTA_MESSAGE_7,
				ANTA_MESSAGE_8,
				OMAN_STUN,
				Maeno_STUN
		);

		SHOCK_STUN_DURATION_SKILLS.addAll(
				DESPERADO,
				SHOCK_STUN,
				ANTA_MESSAGE_6,
				ANTA_MESSAGE_7,
				ANTA_MESSAGE_8,
				ANTA_SHOCKSTUN,
				OMAN_STUN,
				Maeno_STUN,
				EMPIRE,
				BONE_BREAK
		);

		STUN_LIKE_SKILLS.addAll(
				DESPERADO,
				SHOCK_STUN,
				EMPIRE,
				BONE_BREAK,
				EARTH_BIND,
				ANTA_MESSAGE_6,
				ANTA_MESSAGE_7,
				ANTA_MESSAGE_8,
				ANTA_SHOCKSTUN,
				OMAN_STUN,
				Maeno_STUN
		);

		S_COMMIT_SKIP_SKILLS.addAll(
				FOU_SLAYER,
				TOMAHAWK,
				SHOCK_STUN,
				TRIPLE_ARROW,
				DESPERADO,
				BONE_BREAK,
				EMPIRE
		);

		S_MAGIC_STACK_EXCEPT.addAll(
				FOU_SLAYER,
				TOMAHAWK,
				SHOCK_STUN,
				TRIPLE_ARROW,
				DESPERADO,
				BONE_BREAK,
				EMPIRE
		);

		S_SKILL_BLOCK.addAll(
				EARTH_BIND,
				ICE_LANCE,
				MOB_BASILL,
				MOB_COCA,
				BONE_BREAK,
				SHOCK_STUN,
				EMPIRE,
				MOB_SHOCKSTUN_30,
				Mob_RANGESTUN_30,
				MOB_RANGESTUN_20,
				MOB_RANGESTUN_19,
				MOB_RANGESTUN_18,
				ANTA_SHOCKSTUN,
				OMAN_STUN,
				Maeno_STUN
		);

		S_EARTH_BIND_PC_ALLOW.addAll(
				WEAPON_BREAK,
				CANCELLATION,
				EXTRA_HEAL,
				HEAL,
				GREATER_HEAL,
				HEAL_ALL,
				FULL_HEAL,
				NATURES_BLESSING,
				MANA_DRAIN,
				CURSE_PARALYZE,
				THUNDER_GRAB,
				ERASE_MAGIC,
				SHOCK_STUN,
				EARTH_BIND,
				BONE_BREAK,
				EMPIRE
		);

		S_BOSS_BLOCKED_SKILL.addAll(
				WEAPON_BREAK,
				SLOW,
				CURSE_PARALYZE,
				MANA_DRAIN,
				WEAKNESS,
				DISEASE,
				DECAY_POTION,
				DESPERADO,
				QUAKE,
				ERASE_MAGIC,
				AREA_OF_SILENCE,
				EMPIRE,
				WIND_SHACKLE,
				STRIKER_GALE,
				SHOCK_STUN,
				FOG_OF_SLEEPING,
				ICE_LANCE,
				POLLUTE_WATER,
				ELEMENTAL_FALL_DOWN,
				RETURN_TO_NATURE,
				THUNDER_GRAB,
				ARMOR_BRAKE,
				DARKNESS
		);

	}

	public static boolean isEmpireSkill(int skillId) {
		return skillId == EMPIRE;
	}

	public static boolean isGroupedStunSkill(int skillId) {
		return GROUPED_STUN_SKILLS.contains(skillId);
	}

	public static boolean isShockStunDurationSkill(int skillId) {
		return SHOCK_STUN_DURATION_SKILLS.contains(skillId);
	}

	public static boolean isStunLikeSkill(int skillId) {
		return STUN_LIKE_SKILLS.contains(skillId);
	}

	public static boolean isBlockedInZoneType1(int skillId) {
		return S_BLOCKED_ZONE_TYPE1.contains(skillId);
	}
	private static final int[] INVIS_EQUIP_ITEM_IDS = {
			20077, 20062, 120077
		};

	public static void unequipInvisItemsIfAny(User pc) {
		if (pc == null) {
			return;
		}

		final CUserInventory inv = pc.getInventory();
		if (inv == null) {
			return;
		}

		for (int i = 0; i < INVIS_EQUIP_ITEM_IDS.length; i++) {
			final CItem item =
					inv.GetFirstEquippedItemByClassID(INVIS_EQUIP_ITEM_IDS[i]);

			if (item != null) {
				pc.UnequipItem(item);
			}
		}
	}

	public static void detectionSelf(User pc) {
		if (pc == null) {
			return;
		}

		if (pc.isInvisble() && !pc.isGhost()) {
			unequipInvisItemsIfAny(pc);

			pc.delInvis();

			pc.beginInvisTimer();
		}
	}

	public static void detectionAround(User pc) {
		if (pc == null) return;

		final CWorld world = CWorld.getInstance();

        try (var neighbors = world.GetNeighborUsers(pc, -1)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User tgt = neighbors.get(index);
                if (tgt == null) continue;

                if (tgt.getId() == pc.getId()) continue;

                if (!tgt.isGmInvis()
                        && tgt.isInvisble()
                        && !tgt.isGhost()) {

                    unequipInvisItemsIfAny(tgt);
                    tgt.delInvis();
                    tgt.clearInvisDelay();
                }
            }
        }

		CWorldTrapDB.getInstance().OnDetected(pc);
	}
	public static void detection(User pc, boolean detectAll) {
		if (pc == null) return;

		detectionSelf(pc);
		if (detectAll) detectionAround(pc);
	}

	public static boolean isNotCancelable(int skillNum) { return S_NOT_CANCELABLE.contains(skillNum); }

    public static boolean isInvisibilityRevealSkill(int skillId) {
        return skillId == DETECTION || skillId == IZE_BREAK || skillId == EYE_OF_DRAGON;
    }

    public static boolean isInvisibilityBlockingSpell(User pc, int skillId) {
        if (pc.isInvisble()) return !isInvisibilityRevealSkill(skillId);
        if (!pc.isInvisDelay()) return false;
        return isHostileDuringInvisibilityRecovery(CSkillDB.getInstance().getTemplate(skillId));
    }

    public static boolean isHostileDuringInvisibilityRecovery(CSkillData skill) {
        if (skill == null) return true;
        final int id = skill.getSkillId();
        if (id == FREEZEENG_ARMOR || id == ENCHANT_ACURUCY) return false;
        final int type = skill.getType();
        return id == COUNTER_DETECTION || "attack".equals(skill.getTarget())
                || type == CSkillData.TYPE_ATTACK || type == CSkillData.TYPE_CURSE
                || type == CSkillData.TYPE_PROBABILITY || type == CSkillData.TYPE_DEATH;
    }
	public static boolean isExceptCounterMagic(int skillId) { return S_EXCEPT_COUNTER_MAGIC.contains(skillId); }

	public static boolean isIceLanceBlockedDebuff(int skillId) { return S_ICE_LANCE_BLOCK.contains(skillId); }
	public static boolean isAbsoluteBarrierAllowed(int skillId) { return S_ABSOLUTE_BARRIER_ALLOW.contains(skillId); }
	public static boolean isNpcSinkAllowed(int skillId) { return S_NPC_SINK_ALLOW.contains(skillId); }

	public static boolean shouldRemoveEraseOnAttack(int skillId) { return !S_ERASE_ATK_EXCEPT.contains(skillId); }
	public static boolean isRecastSkipRefresh(int skillId) { return S_RECAST_SKIP_REFRESH.contains(skillId); }
	public static boolean isRecastException(int skillId) { return S_RECAST_EXCEPTION.contains(skillId); }

	public static boolean isBlockedInCastleWar(int skillId) { return S_BLOCKED_CASTLE_WAR.contains(skillId); }
	public static boolean isBlockedInSafetyZone(int skillId) { return S_BLOCKED_SAFETY_ZONE.contains(skillId); }

	public static void removeEraseMagicIfPresent(CCreature cha) {
		if (cha == null || !cha.claimEraseMagicWard(false)) return;
		if (cha instanceof User targetPc) {
			SC_PacketBox.send(targetPc, SC_PacketBox.ICON_AURA);
		}
	}

	public static void deleteRepeatedSkills(CCreature cha, int skillId) {
		if (cha == null) return;

		if(handleScaleSkillBeforeApply(cha, skillId)) {
			return;
		}

		int[] group = null;
		for (int g = 0; g < REPEAT_GROUPS.length; g++) {
			int[] cand = REPEAT_GROUPS[g];
			for (int i = 0; i < cand.length; i++) {
				if (cand[i] == skillId) { group = cand; break; }
			}
			if (group != null) break;
		}
		if (group == null) return;

		for (int i = 0; i < group.length; i++) {
			final int other = group[i];
			if (other == skillId) continue;

			if (cha.hasSkillEffect(other)) {
				cha.removeSkillEffect(other);
			}
		}
	}
	public static boolean handleScaleSkillBeforeApply(CCreature cha, int applyingSkillId) {
	    if (cha == null) return false;
	    if (!isScaleSkill(applyingSkillId)) return false;

	    final boolean aurakia = cha.isPassive(PassiveID.AURAKIA.toInt());

	    if (!aurakia) {
	        for (int sid : SCALE_SKILLS) {
	            if (sid == applyingSkillId) continue;
	            if (cha.hasSkillEffect(sid)) cha.removeSkillEffect(sid);
	        }
	        return true;
	    }

	    int activeOthers = 0;
	    int removeSid = 0;
	    int minRemain = Integer.MAX_VALUE;

	    for (int sid : SCALE_SKILLS) {
	        if (sid == applyingSkillId) continue;

	        final int remain = cha.getSkillEffectTimeSec(sid);
	        if (remain > 0) {
	            activeOthers++;
	            if (remain < minRemain) { minRemain = remain; removeSid = sid; }
	        }
	    }
	    if (activeOthers >= 2 && removeSid != 0) cha.removeSkillEffect(removeSid);
	    return true;
	}

	private static boolean isScaleSkill(int skillId) {
		for (int i = 0; i < SCALE_SKILLS.length; i++) {
			if (SCALE_SKILLS[i] == skillId) return true;
		}
		return false;
	}

	public static boolean weaponTypeIs(CItem weapon, int type) {
	    if (weapon == null || weapon.getItem() == null) return false;
	    return weapon.getItem().getType() == type;
	}

	public static boolean isSpecialOrderSkill(int skillId) {
		return (skillId == CSkillId.DANCING_BLADES
				|| skillId == CSkillId.SOLID_CARRIAGE
				|| skillId == CSkillId.SAND_STORM
				|| skillId == CSkillId.HURRICANE
                || skillId == CSkillId.FOCUS_WAVE
                || skillId == CSkillId.NPC_MURYAN_HOLD);
	}

	public static boolean isCommonDamageBlocked(CCreature target) {
		if (target == null) return true;

		if (target.hasSkillEffect(CSkillId.ICE_LANCE)) return true;
		if (target.hasSkillEffect(CSkillId.EARTH_BIND)) return true;
		if (target.hasSkillEffect(CSkillId.MOB_BASILL)) return true;
		if (target.hasSkillEffect(CSkillId.MOB_COCA)) return true;
		return false;
	}

	public static boolean isPcExtraDamageBlocked(User pc) {
		if (pc == null) return true;
		return pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER);
	}

	public static boolean shouldZeroCommitPc(User targetPc) {
		if (targetPc == null) return true;
		return isPcExtraDamageBlocked(targetPc) || isCommonDamageBlocked(targetPc);
	}

	public static boolean shouldZeroCommitNpc(CNPC targetNpc) {
		if (targetNpc == null) return true;
		return isCommonDamageBlocked(targetNpc);
	}

	public static boolean shouldZeroFireWallPc(User targetPc) {
		if (targetPc == null) return true;
		if (targetPc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) return true;
		return isCommonDamageBlocked(targetPc);
	}

	public static boolean shouldZeroFireWallNpc(CNPC targetNpc) {
		if (targetNpc == null) return true;
		return isCommonDamageBlocked(targetNpc);
	}

	public static boolean isCommitSkipSkill(final int skillId) {
		return S_COMMIT_SKIP_SKILLS.contains(skillId);
	}

	public static boolean isMagicStackableAttack(final int skillId, final int skillType) {
		if (skillType != CSkillData.TYPE_ATTACK) return false;
		return !S_MAGIC_STACK_EXCEPT.contains(skillId);
	}

	public static boolean isSkillBlock(CCreature body) {
		if (body == null) return true;
		return hasAnyEffect(body, S_SKILL_BLOCK);
	}

	private static boolean hasAnyEffect(CCreature cha, SkillIdSet set) {
		final int[] ids = set.idsUnsafe();
		for (int i = 0; i < ids.length; i++) {
			if (cha.hasSkillEffect(ids[i])) return true;
		}
		return false;
	}

	public static void cancelAbsoluteBarrier(User pc) {
		CBuffUtil.cancelBarrier(pc);
	}

	public static void cancelMoebius(User pc) {
		if (pc.hasSkillEffect(CSkillId.MOEBIUS)) {
			pc.removeSkillEffect(CSkillId.MOEBIUS);
		}
	}

	public static void cancelMeditation(User pc) {
		if (pc.hasSkillEffect(CSkillId.MEDITATION)) {
			pc.removeSkillEffect(CSkillId.MEDITATION);
		}
	}

	public static boolean isAllowedWhileEarthBindPc(int skillId) {
		return S_EARTH_BIND_PC_ALLOW.contains(skillId);
	}

	public static boolean isBlockedSkillOnBoss(int skillId) {
		return S_BOSS_BLOCKED_SKILL.contains(skillId);
	}

	public static final int[] STUN_OFFICIAL = buildWeighted(
			5,  500,
			10, 1000,
			35, 2000,
			35, 3000,
			15, 4000
			);

	public static final int[] DEPE_OFFICIAL = buildWeighted(
			10,  1000,
			20, 2000,
			40, 3000,
			30, 4000
			);

	public static final int[] GRIP_OFFICIAL = buildWeighted(
			25,  2000,
			35,  3000,
			20, 4000,
			20, 5000
			);

	public static final int[] EARTH_BIND_DUR = {
			1000,2000,3000,4000,5000,6000,7000,8000
	};

	public static final int[] BOUNS = { 1000, 2000, 1000, 2000, 1000, 2000 };

	public static final int[] BONE_BREAK_DUR = { 500, 1000, 1500, 2000 };

	private static int[] buildWeighted(int... pairs) {
	    int total = 0;
	    for (int i = 0; i < pairs.length; i += 2) total += pairs[i];

	    int[] out = new int[total];
	    int idx = 0;

	    for (int i = 0; i < pairs.length; i += 2) {
	        int cnt = pairs[i];
	        int val = pairs[i + 1];
	        for (int k = 0; k < cnt; k++) out[idx++] = val;
	    }
	    return out;
	}

	public static int pickMillis(int[] arr) {
        if (arr == null || arr.length == 0) return 0;
        return arr[GameRandom.nextInt(arr.length)];
    }

	private static boolean isPolyRingMaster(final CCreature target) {
        if (!(target instanceof User)) return false;
        return ((User) target).hasSkillEffect(CSkillId.POLY_RING_MASTER);
    }

	private static boolean isCancellationSkill(final int skillId) {
        return (skillId == CSkillId.CANCELLATION)
                || (skillId == CSkillId.OMAN_CANCELLATION)
                || (skillId == CSkillId.ANTA_CANCELLATION)
                || (skillId == CSkillId.PHOENIX_CANCELLATION);
    }

	public static boolean shouldHideCancellationEffect(final int skillId, final CCreature target) {
        return isCancellationSkill(skillId) && isPolyRingMaster(target);
    }

	public static boolean canUseWhileSilenced(int skillId) {
	    return S_USE_SKILL_SILENCE.contains(skillId);
	}

	private static final int[] POLY_ARRAY = {
	    945, 979, 1037, 1039, 3860, 3863, 3864, 3865, 3904, 3906, 95, 146,
	    2374, 2376, 2377, 2378, 3866, 3867, 3868, 3869, 3870, 3871, 3872,
	    3873, 3874, 3875, 3876, 3882, 3883, 3884, 3885, 11358, 11396,
	    11397, 12225, 12226, 11399, 11398, 12227, 15638, 15635, 15636
	};

	public static int pickRandomPolyId() {
	    final int[] arr = POLY_ARRAY;
	    if (arr == null || arr.length == 0) return 0;
	    return arr[GameRandom.nextInt(arr.length)];
	}

	private static final class SkillIdSet {
		private final int lowMax;
		private final BitSet low;
		private final IntHashSet high;
		private int[] ids;
		private int size;

		SkillIdSet(int lowMax) {
			this.lowMax = (lowMax > 0 ? lowMax : 0);
			this.low = new BitSet(this.lowMax + 1);
			this.high = new IntHashSet(64);
			this.ids = new int[64];
			this.size = 0;
		}

		void addAll(int... arr) {
			if (arr == null) return;
			for (int i = 0; i < arr.length; i++) add(arr[i]);
		}

		void add(int id) {
			if (id < 0) return;

			boolean newlyAdded;
			if (id <= lowMax) {
				if (low.get(id)) return;
				low.set(id);
				newlyAdded = true;
			} else {
				newlyAdded = high.add(id);
			}

			if (newlyAdded) {
				ensureCap(size + 1);
				ids[size++] = id;
			}
		}

		boolean contains(int id) {
			if (id < 0) return false;
			if (id <= lowMax) return low.get(id);
			return high.contains(id);
		}

		int[] idsUnsafe() {
			if (size == 0) return EMPTY_INT;
			if (size == ids.length) return ids;
			int[] out = new int[size];
			System.arraycopy(ids, 0, out, 0, size);
			return out;
		}

		private void ensureCap(int need) {
			if (need <= ids.length) return;
			int n = ids.length;
			while (n < need) n <<= 1;
			int[] nn = new int[n];
			System.arraycopy(ids, 0, nn, 0, size);
			ids = nn;
		}
	}

	private static final int[] EMPTY_INT = new int[0];

	private static final class IntHashSet {
		private static final float LOAD = 0.70f;

		private int[] table;
		private int mask;
		private int size;
		private int threshold;
		private boolean hasZero;

		IntHashSet(int initialCap) {
			int cap = 1;
			while (cap < initialCap) cap <<= 1;
			table = new int[cap];
			mask = cap - 1;
			threshold = (int) (cap * LOAD);
			size = 0;
			hasZero = false;
		}

		boolean add(int k) {
			if (k == 0) {
				if (hasZero) return false;
				hasZero = true;
				size++;
				if (size >= threshold) rehash(table.length << 1);
				return true;
			}

			if (size >= threshold) rehash(table.length << 1);

			int idx = CObjectHash.mix32(k) & mask;
			while (true) {
				int cur = table[idx];
				if (cur == 0) {
					table[idx] = k;
					size++;
					return true;
				}
				if (cur == k) return false;
				idx = (idx + 1) & mask;
			}
		}

		boolean contains(int k) {
			if (k == 0) return hasZero;

			int idx = CObjectHash.mix32(k) & mask;
			while (true) {
				int cur = table[idx];
				if (cur == 0) return false;
				if (cur == k) return true;
				idx = (idx + 1) & mask;
			}
		}

		private void rehash(int newCap) {
			int cap = 1;
			while (cap < newCap) cap <<= 1;

			int[] old = table;
			table = new int[cap];
			mask = cap - 1;
			threshold = (int) (cap * LOAD);

			size = hasZero ? 1 : 0;

			for (int i = 0; i < old.length; i++) {
				int v = old[i];
				if (v == 0) continue;
				int idx = CObjectHash.mix32(v) & mask;
				while (table[idx] != 0) idx = (idx + 1) & mask;
				table[idx] = v;
				size++;
			}
		}

	}
}
