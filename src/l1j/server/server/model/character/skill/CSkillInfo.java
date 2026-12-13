// 스킬별 즉시 효과와 시전 및 지속 효과를 등록하고 조회한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.AC;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.ALL_PIERCE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.ARMOR_REDUCTION;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.BASE_MAGIC_HIT;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.BOW_DAMAGE_RATE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.BOW_HIT_RATE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.DG;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.ELEMENTAL_RESISTANCE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.ELEMENTAL_WEAKNESS;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.ER;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.HP_REGEN;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.IMPACT_PROBABILITY;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MAGIC_CRITICAL;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MAGIC_HIT;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MAX_HP;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MAX_MP;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MELEE_DAMAGE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MELEE_HIT;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MP_REGEN;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.MR;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.PRIMARY_PENALTY;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.PRIMARY_STATS;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.PVP_DAMAGE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.PVP_MAGIC_REDUCTION;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.PVP_REDUCTION;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.RANGED_CRITICAL;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.RANGED_DAMAGE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.RANGED_HIT;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.SP;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.SPECIAL_PIERCE_FOUR;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.SPECIAL_RESISTANCE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.SPIRIT_PIERCE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.WEAPON_DAMAGE_RATE;
import static l1j.server.server.model.character.skill.CSkillEffect.Bonus.WEAPON_HIT_RATE;
import static l1j.server.server.model.character.skill.CSkillId.ABSOLUTE_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.ABSOLUTE_BLADE;
import static l1j.server.server.model.character.skill.CSkillId.ADVANCE_SPIRIT;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_PROTECTER;
import static l1j.server.server.model.character.skill.CSkillId.AQUA_SHOT;
import static l1j.server.server.model.character.skill.CSkillId.ARMOR_BRAKE;
import static l1j.server.server.model.character.skill.CSkillId.BERSERKERS;
import static l1j.server.server.model.character.skill.CSkillId.BIRTH_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.BLESSED_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.BLESS_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.BLIND_HIDING;
import static l1j.server.server.model.character.skill.CSkillId.BLOOD_LUST;
import static l1j.server.server.model.character.skill.CSkillId.BLOW_ATTACK;
import static l1j.server.server.model.character.skill.CSkillId.BOUNCE_ATTACK;
import static l1j.server.server.model.character.skill.CSkillId.BRAVE_AURA;
import static l1j.server.server.model.character.skill.CSkillId.BRAVE_AVATAR_1ST;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_CRAY;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_GUNTER;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_SAEL;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_Vala;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한공격축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한방어축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한성장축복;
import static l1j.server.server.model.character.skill.CSkillId.BURNING_SPIRIT;
import static l1j.server.server.model.character.skill.CSkillId.BURNING_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.CLAN_BUFF1;
import static l1j.server.server.model.character.skill.CSkillId.CLAN_BUFF2;
import static l1j.server.server.model.character.skill.CSkillId.CLAN_BUFF3;
import static l1j.server.server.model.character.skill.CSkillId.CLAN_BUFF4;
import static l1j.server.server.model.character.skill.CSkillId.CLEAR_MIND;
import static l1j.server.server.model.character.skill.CSkillId.COMA_A;
import static l1j.server.server.model.character.skill.CSkillId.COMA_B;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_MIRROR;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_AVATAR;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_GOLEM;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_OGRE;
import static l1j.server.server.model.character.skill.CSkillId.CUBE_RICH;
import static l1j.server.server.model.character.skill.CSkillId.CURSE_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.CYCLONE;
import static l1j.server.server.model.character.skill.CSkillId.DANCING_BLADES;
import static l1j.server.server.model.character.skill.CSkillId.DARKNESS;
import static l1j.server.server.model.character.skill.CSkillId.DARK_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.DEATH_HEAL;
import static l1j.server.server.model.character.skill.CSkillId.DEATH_HEAL_Mob;
import static l1j.server.server.model.character.skill.CSkillId.DECREASE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.DESPERADO;
import static l1j.server.server.model.character.skill.CSkillId.DISEASE;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_HUNTER_BLESS;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_SET;
import static l1j.server.server.model.character.skill.CSkillId.DRAKE_WIND_SHACKLE;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_DEXTERITY;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_EVASION;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_MIGHTY;
import static l1j.server.server.model.character.skill.CSkillId.EAGGLE_EYE;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_GUARDIAN;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_FALL_DOWN;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_PROTECTION;
import static l1j.server.server.model.character.skill.CSkillId.ENCHANT_ACURUCY;
import static l1j.server.server.model.character.skill.CSkillId.ENCHANT_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.FAUST_SPIRIT_SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.FEAR;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_A;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_B;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_C;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_D;
import static l1j.server.server.model.character.skill.CSkillId.FIRE_SHIELD;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_SPRITS;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_WAVE;
import static l1j.server.server.model.character.skill.CSkillId.FOG_OF_SLEEPING;
import static l1j.server.server.model.character.skill.CSkillId.FREEZEENG_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.GIGANTIC;
import static l1j.server.server.model.character.skill.CSkillId.GLOWING_AURA;
import static l1j.server.server.model.character.skill.CSkillId.GRACE_AVATAR;
import static l1j.server.server.model.character.skill.CSkillId.GUARD_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.God_buff;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WALK;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WEAPON;
import static l1j.server.server.model.character.skill.CSkillId.HORROR_OF_DEATH;
import static l1j.server.server.model.character.skill.CSkillId.HUNTER_BLESS;
import static l1j.server.server.model.character.skill.CSkillId.HUNTER_BLESS2;
import static l1j.server.server.model.character.skill.CSkillId.HURRICANE;
import static l1j.server.server.model.character.skill.CSkillId.IMMUNE_TO_HARM;
import static l1j.server.server.model.character.skill.CSkillId.IMPACT;
import static l1j.server.server.model.character.skill.CSkillId.INSIGHT;
import static l1j.server.server.model.character.skill.CSkillId.INVISIBILITY;
import static l1j.server.server.model.character.skill.CSkillId.IRON_SKIN;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_AVATAR;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_DIAMONDGOLEM;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_LICH;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_OGRE;
import static l1j.server.server.model.character.skill.CSkillId.LIFE_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.LIFE_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.LIND_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.LUCIFER;
import static l1j.server.server.model.character.skill.CSkillId.MAJESTY;
import static l1j.server.server.model.character.skill.CSkillId.MIRROR_IMAGE;
import static l1j.server.server.model.character.skill.CSkillId.MOB_DISEASE_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_DISEASE_30;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGE_STUN_ALT_19;
import static l1j.server.server.model.character.skill.CSkillId.MOB_TIKAL_RANGE_STUN;
import static l1j.server.server.model.character.skill.CSkillId.MOB_WEAKNESS_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_WINDSHACKLE_1;
import static l1j.server.server.model.character.skill.CSkillId.MOEBIUS;
import static l1j.server.server.model.character.skill.CSkillId.MOVING_ACCELERATION;
import static l1j.server.server.model.character.skill.CSkillId.Mob_RANGESTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.NEW_START_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.NPC_DISEASE;
import static l1j.server.server.model.character.skill.CSkillId.NPC_MURYAN_HOLD;
import static l1j.server.server.model.character.skill.CSkillId.NPC_STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_ALL_RESIST;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_DEX;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_EARTH;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_EARTH_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_FIRE;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_FIRE_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_HOLD;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_HPMP;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_INT;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_PVP_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_REDUCT;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_SP;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_STR;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_STUN;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_WATER;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_WATER_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_WIND;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_WIND_DMG;
import static l1j.server.server.model.character.skill.CSkillId.N_BUFF_WIS;
import static l1j.server.server.model.character.skill.CSkillId.PANIC;
import static l1j.server.server.model.character.skill.CSkillId.PATIENCE;
import static l1j.server.server.model.character.skill.CSkillId.PHANTASM;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_DEX;
import static l1j.server.server.model.character.skill.CSkillId.PHYSICAL_ENCHANT_STR;
import static l1j.server.server.model.character.skill.CSkillId.POLY_RING_MASTER;
import static l1j.server.server.model.character.skill.CSkillId.PONOS_SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.POWERRIP;
import static l1j.server.server.model.character.skill.CSkillId.PRIDE;
import static l1j.server.server.model.character.skill.CSkillId.REDUCE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.REDUCTION_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.RESIST_ELEMENTAL;
import static l1j.server.server.model.character.skill.CSkillId.RESIST_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.RE_START_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.RINDVIOR_SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.RINDVIOR_WIND_SHACKLE;
import static l1j.server.server.model.character.skill.CSkillId.RINDVIOR_WIND_SHACKLE_1;
import static l1j.server.server.model.character.skill.CSkillId.RIND_BUFF;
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
import static l1j.server.server.model.character.skill.CSkillId.SHINING_AURA;
import static l1j.server.server.model.character.skill.CSkillId.SIDE_OF_ME_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.SOLID_CARRIAGE;
import static l1j.server.server.model.character.skill.CSkillId.SOUL_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL3;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL4;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL5;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL6;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_WISDOM_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STORM_EYE;
import static l1j.server.server.model.character.skill.CSkillId.STORM_SHOT;
import static l1j.server.server.model.character.skill.CSkillId.STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.THUNDER_GRAB;
import static l1j.server.server.model.character.skill.CSkillId.TITANL_RISING;
import static l1j.server.server.model.character.skill.CSkillId.TOGO_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.TOMAHAWK;
import static l1j.server.server.model.character.skill.CSkillId.UNCANNY_DODGE;
import static l1j.server.server.model.character.skill.CSkillId.USER_WANTED;
import static l1j.server.server.model.character.skill.CSkillId.USER_WANTED1;
import static l1j.server.server.model.character.skill.CSkillId.VALA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.WEAKNESS;
import static l1j.server.server.model.character.skill.CSkillId.WIND_SHACKLE;
import static l1j.server.server.model.character.skill.CSkillId.ac5;
import static l1j.server.server.model.character.skill.CSkillId.hp300;
import static l1j.server.server.model.character.skill.CSkillId.miso1;
import static l1j.server.server.model.character.skill.CSkillId.miso2;
import static l1j.server.server.model.character.skill.CSkillId.miso3;
import static l1j.server.server.model.character.skill.CSkillId.mp300;
import static l1j.server.server.model.character.skill.CSkillId.mr15;
import static l1j.server.server.model.character.skill.CSkillId.pvp감소7;
import static l1j.server.server.model.character.skill.CSkillId.pvp대미지7;
import static l1j.server.server.model.character.skill.CSkillId.sp5;
import static l1j.server.server.model.character.skill.CSkillId.격전의주문서;
import static l1j.server.server.model.character.skill.CSkillId.공포내성3;
import static l1j.server.server.model.character.skill.CSkillId.공포적중5;
import static l1j.server.server.model.character.skill.CSkillId.근거리대미지5;
import static l1j.server.server.model.character.skill.CSkillId.근거리명중5;
import static l1j.server.server.model.character.skill.CSkillId.기술내성8;
import static l1j.server.server.model.character.skill.CSkillId.기술적중5;
import static l1j.server.server.model.character.skill.CSkillId.대미지감소5;
import static l1j.server.server.model.character.skill.CSkillId.덱3;
import static l1j.server.server.model.character.skill.CSkillId.루돌프의버프;
import static l1j.server.server.model.character.skill.CSkillId.마법적중5;
import static l1j.server.server.model.character.skill.CSkillId.메티스축복주문서;
import static l1j.server.server.model.character.skill.CSkillId.모든내성3;
import static l1j.server.server.model.character.skill.CSkillId.모든속성저항20;
import static l1j.server.server.model.character.skill.CSkillId.모든적중3;
import static l1j.server.server.model.character.skill.CSkillId.민첩빙수;
import static l1j.server.server.model.character.skill.CSkillId.버닝샷;
import static l1j.server.server.model.character.skill.CSkillId.버서크;
import static l1j.server.server.model.character.skill.CSkillId.성혈버프;
import static l1j.server.server.model.character.skill.CSkillId.아우라;
import static l1j.server.server.model.character.skill.CSkillId.어드밴스;
import static l1j.server.server.model.character.skill.CSkillId.완력빙수;
import static l1j.server.server.model.character.skill.CSkillId.용언내성3;
import static l1j.server.server.model.character.skill.CSkillId.용언적중5;
import static l1j.server.server.model.character.skill.CSkillId.원거리대미지5;
import static l1j.server.server.model.character.skill.CSkillId.원거리명중5;
import static l1j.server.server.model.character.skill.CSkillId.위즈3;
import static l1j.server.server.model.character.skill.CSkillId.인트3;
import static l1j.server.server.model.character.skill.CSkillId.잠재력저지먼트1;
import static l1j.server.server.model.character.skill.CSkillId.잠재력저지먼트2;
import static l1j.server.server.model.character.skill.CSkillId.잠재력저지먼트3;
import static l1j.server.server.model.character.skill.CSkillId.잠재력저지먼트4;
import static l1j.server.server.model.character.skill.CSkillId.잠재력저지먼트5;
import static l1j.server.server.model.character.skill.CSkillId.정령내성8;
import static l1j.server.server.model.character.skill.CSkillId.정령적중5;
import static l1j.server.server.model.character.skill.CSkillId.정상의가호;
import static l1j.server.server.model.character.skill.CSkillId.지식빙수;
import static l1j.server.server.model.character.skill.CSkillId.천하장사버프;
import static l1j.server.server.model.character.skill.CSkillId.콘3;
import static l1j.server.server.model.character.skill.CSkillId.포텐셜;
import static l1j.server.server.model.character.skill.CSkillId.프라임;
import static l1j.server.server.model.character.skill.CSkillId.프라임1;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프AC;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프HP증가;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프PVP감소;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프PVP추가;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프마방;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프올내성;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프올스텟;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프올적중;
import static l1j.server.server.model.character.skill.CSkillId.혈맹버프회복;
import static l1j.server.server.model.character.skill.CSkillId.힘3;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Iterator;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.PcClanBuffEffects;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.utils.eKind;

public final class CSkillInfo {
    public static final int TOGO_BUFF_SECONDS = 1800;
    public static final int TOP_RANKER_BLESSING_SECONDS = 600;
    public static final int TOP_RANKER_BLESSING_PVP_REDUCTION = 8;
    private static final int PAGED_LIMIT = 32768;
    private static final int PAGE_SHIFT = 5;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private static final CSkillInfo[][] pages = new CSkillInfo[PAGED_LIMIT >>> PAGE_SHIFT][];
    private static final Int2ObjectOpenHashMap<CSkillInfo> sparse = new Int2ObjectOpenHashMap<>(48);

    private static boolean frozen;

    static {
        CSkillEffectActivation.registerEffects();
        CSkillEffectPumpEnd.registerEffects();
        registerManaged(ADVANCE_SPIRIT, CSkillEffectActivation::startAdvanceSpirit, MAX_HP, MAX_MP);
        registerManaged(PRIDE, CSkillEffectActivation::startScaledHp, MAX_HP);
        registerManaged(GIGANTIC, CSkillEffectActivation::startScaledHp, MAX_HP);
        registerManaged(SHINING_AURA, CSkillEffectActivation::startShiningShield, AC);
        registerManaged(SHIELD, CSkillEffectActivation::startShiningShield, AC);
        registerManaged(SHADOW_ARMOR, CSkillEffectActivation::startShadowArmor, MR);
        registerManaged(IllUSION_DIAMONDGOLEM, CSkillEffectActivation::startIllusionDiamondGolem, AC);
        registerManaged(SCALES_EARTH_DRAGON, CSkillEffectActivation::startScalesEarthDragon, AC, MR);
        registerManaged(N_BUFF_STR, CSkillEffectActivation::startInventoryStatBuff, PRIMARY_STATS);
        registerManaged(N_BUFF_DEX, CSkillEffectActivation::startInventoryStatBuff, PRIMARY_STATS);
        registerManaged(N_BUFF_INT, CSkillEffectActivation::startInventoryStatBuff, PRIMARY_STATS);
        registerManaged(N_BUFF_WIS, CSkillEffectActivation::startInventoryStatBuff, PRIMARY_STATS);
        registerManaged(N_BUFF_WATER, CSkillEffectActivation::startInventoryStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(N_BUFF_WIND, CSkillEffectActivation::startInventoryStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(N_BUFF_EARTH, CSkillEffectActivation::startInventoryStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(N_BUFF_FIRE, CSkillEffectActivation::startInventoryStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(N_BUFF_ALL_RESIST, CSkillEffectActivation::startInventoryStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(DRESS_MIGHTY, CSkillEffectActivation::startDressStatBuff, PRIMARY_STATS);
        registerManaged(DRESS_DEXTERITY, CSkillEffectActivation::startDressStatBuff, PRIMARY_STATS);
        registerManaged(DRESS_EVASION, CSkillEffectActivation::startEvasionBuff, ER);
        registerManaged(AQUA_PROTECTER, CSkillEffectActivation::startEvasionBuff, ER);
        registerManaged(SOLID_CARRIAGE, CSkillEffectActivation::startEvasionBuff, ER);
        registerManaged(SCALES_WATER_DRAGON, CSkillEffectActivation::startScalesEvasion, ER);
        registerManaged(SCALES_RINDVIOR_DRAGON, CSkillEffectActivation::startScalesEvasion, DG);
        registerManaged(FREEZEENG_ARMOR, CSkillEffectActivation::startEvasionBuff, ER);
        registerManaged(SHINING_ARMOR, CSkillEffectActivation::startEvasionBuff, ER);
        registerManaged(루돌프의버프, null, fixed(PRIMARY_STATS, 1L << 24));
        registerManaged(USER_WANTED, null,
                fixed(WEAPON_DAMAGE_RATE, 3), fixed(MELEE_HIT, 3),
                fixed(RANGED_DAMAGE, 3), fixed(RANGED_HIT, 3),
                fixed(SP, 3), fixed(ARMOR_REDUCTION, 3), fixed(AC, -3));
        registerManaged(USER_WANTED1, null,
                fixed(WEAPON_DAMAGE_RATE, 5), fixed(MELEE_HIT, 5),
                fixed(RANGED_DAMAGE, 5), fixed(RANGED_HIT, 5),
                fixed(SP, 5), fixed(ARMOR_REDUCTION, 5), fixed(AC, -5));
        registerManaged(hp300, null, fixed(MAX_HP, 300));
        registerManaged(mp300, null, fixed(MAX_MP, 300L << 32));
        registerManaged(대미지감소5, null, fixed(ARMOR_REDUCTION, 5));
        registerManaged(ac5, null, fixed(AC, -5));
        registerManaged(mr15, null, fixed(MR, 15L << 32));
        registerManaged(모든속성저항20, null, fixed(ELEMENTAL_RESISTANCE, 0x14141414L));
        registerManaged(힘3, null, fixed(PRIMARY_STATS, 3));
        registerManaged(덱3, null, fixed(PRIMARY_STATS, 3L << 8));
        registerManaged(콘3, null, fixed(PRIMARY_STATS, 3L << 32));
        registerManaged(위즈3, null, fixed(PRIMARY_STATS, 3L << 24));
        registerManaged(인트3, null, fixed(PRIMARY_STATS, 3L << 16));
        registerManaged(pvp대미지7, null, fixed(PVP_DAMAGE, 7));
        registerManaged(근거리대미지5, null, fixed(MELEE_DAMAGE, 5L << 32));
        registerManaged(원거리대미지5, null, fixed(RANGED_DAMAGE, 5));
        registerManaged(근거리명중5, null, fixed(MELEE_HIT, 5));
        registerManaged(원거리명중5, null, fixed(RANGED_HIT, 5));
        registerManaged(sp5, null, fixed(SP, 5));
        registerManaged(마법적중5, null, fixed(MAGIC_HIT, 5));
        registerManaged(기술내성8, null, specialResistance(eKind.ABILITY, 8));
        registerManaged(정령내성8, null, specialResistance(eKind.SPIRIT, 8));
        registerManaged(용언내성3, null, specialResistance(eKind.DRAGON_SPELL, 3));
        registerManaged(공포내성3, null, specialResistance(eKind.FEAR, 3));
        registerManaged(모든내성3, null, specialResistance(eKind.ALL, 3));
        registerManaged(정령적중5, null, fixed(SPIRIT_PIERCE, 5L << 32));
        registerManaged(모든적중3, null, fixed(ALL_PIERCE, 3));
        registerManaged(pvp감소7, null, fixed(PVP_MAGIC_REDUCTION, 7));
        registerManaged(기술적중5, null, fixed(SPECIAL_PIERCE_FOUR, 5));
        registerManaged(용언적중5, null, fixed(SPECIAL_PIERCE_FOUR, 5L << 16));
        registerManaged(공포적중5, null, fixed(SPECIAL_PIERCE_FOUR, 5L << 24));
        registerManaged(RESIST_MAGIC, CSkillEffectActivation::startResistMagic, MR);
        registerManaged(GLOWING_AURA, CSkillEffectActivation::startMeleeBuff, MELEE_HIT, MELEE_DAMAGE);
        registerManaged(IllUSION_OGRE, CSkillEffectActivation::startMeleeBuff, MELEE_HIT, MELEE_DAMAGE);
        registerManaged(ENCHANT_ACURUCY, CSkillEffectActivation::startMeleeBuff, MELEE_HIT);
        registerManaged(N_BUFF_DMG, CSkillEffectActivation::startInventoryDamageBuff, MELEE_DAMAGE, RANGED_DAMAGE);
        registerManaged(N_BUFF_SP, CSkillEffectActivation::startSpellPowerBuff, SP);
        registerManaged(IllUSION_LICH, CSkillEffectActivation::startSpellPowerBuff, SP);
        registerManaged(N_BUFF_HPMP, CSkillEffectActivation::startInventoryHealthBuff,
                MAX_HP, MAX_MP, new CSkillEffect.CarryLimit(3));
        registerManaged(N_BUFF_REDUCT, CSkillEffectActivation::startInventoryArmorBuff, ARMOR_REDUCTION);
        registerManaged(N_BUFF_PVP_DMG, CSkillEffectActivation::startInventoryResistanceBuff, PVP_DAMAGE, PVP_REDUCTION);
        registerManaged(N_BUFF_STUN, CSkillEffectActivation::startInventoryResistanceBuff, SPECIAL_RESISTANCE);
        registerManaged(N_BUFF_HOLD, CSkillEffectActivation::startInventoryResistanceBuff, SPECIAL_RESISTANCE);
        registerManaged(CLEAR_MIND, CSkillEffectActivation::startClearMind, PRIMARY_STATS);
        registerManaged(PHYSICAL_ENCHANT_STR, CSkillEffectActivation::startPhysicalEnchant, PRIMARY_STATS);
        registerManaged(PHYSICAL_ENCHANT_DEX, CSkillEffectActivation::startPhysicalEnchant, PRIMARY_STATS);
        registerManaged(RESIST_ELEMENTAL, CSkillEffectActivation::startCommonStatBuff, ELEMENTAL_RESISTANCE);
        registerManaged(ELEMENTAL_PROTECTION, CSkillEffectActivation::startCommonStatBuff, ELEMENTAL_RESISTANCE, SPIRIT_PIERCE);
        registerManaged(INSIGHT, CSkillEffectActivation::startCommonStatBuff, PRIMARY_STATS);
        registerManaged(MIRROR_IMAGE, CSkillEffectActivation::startCommonStatBuff, DG);
        registerManaged(UNCANNY_DODGE, CSkillEffectActivation::startCommonStatBuff, DG);
        registerManaged(포텐셜, null, MAX_HP, MAX_MP, CSkillEffect.Potential.MR,
                CSkillEffect.Potential.SP, CSkillEffect.Potential.ER, CSkillEffect.Potential.DG);
        registerManaged(God_buff, CSkillEffectActivation::startGodBuff, MELEE_HIT,
                new CSkillEffect.Fixed(AC, -2), new CSkillEffect.Fixed(MAX_HP, 20),
                new CSkillEffect.Fixed(MAX_MP, 13L << 32), specialResistance(eKind.SPIRIT, 10));
        registerManaged(SCALES_FIRE_DRAGON, CSkillEffectActivation::startScalesFireDragon, MELEE_HIT,
                specialResistance(eKind.ABILITY, 5), specialResistance(eKind.DRAGON_SPELL, 5),
                specialResistance(eKind.FEAR, 5));
        registerManaged(BRAVE_AURA, CSkillEffectActivation::startBraveAura);
        registerManaged(IRON_SKIN, CSkillEffectActivation::startArmorBuff, AC);
        registerManaged(FIRE_SHIELD, CSkillEffectActivation::startArmorBuff, AC);
        registerManaged(BLESSED_ARMOR, CSkillEffectActivation::startArmorBuff, AC);
        registerManaged(BOUNCE_ATTACK, CSkillEffectActivation::startCommonStatBuff, MELEE_HIT);
        registerManaged(PATIENCE, CSkillEffectActivation::startCommonStatBuff, ARMOR_REDUCTION);
        registerManaged(BERSERKERS, CSkillEffectActivation::startBerserkers,
                new CSkillEffect.Fixed(AC, 10), MELEE_HIT, MELEE_DAMAGE);
        registerManagedWithFallback(GUARD_BREAK, CSkillEffectActivation::startGuardBreak,
                CSkillEffectActivation::castGuardBreakOnNpc, AC);
        registerManaged(WEAKNESS, CSkillEffectActivation::startCommonStatBuff, MELEE_HIT, MELEE_DAMAGE);
        registerManaged(MOB_WEAKNESS_1, CSkillEffectActivation::startCommonStatBuff, MELEE_HIT, MELEE_DAMAGE);
        registerManaged(DISEASE, CSkillEffectActivation::startDisease, new CSkillEffect.Fixed(AC, 12), MELEE_HIT, MELEE_DAMAGE);
        registerManaged(MOB_DISEASE_1, CSkillEffectActivation::startDisease, new CSkillEffect.Fixed(AC, 12), MELEE_HIT, MELEE_DAMAGE);
        registerManaged(MOB_DISEASE_30, CSkillEffectActivation::startDisease, new CSkillEffect.Fixed(AC, 12), MELEE_HIT, MELEE_DAMAGE);
        registerManaged(FEAR, CSkillEffectActivation::startCommonStatBuff, DG);
        registerManaged(HORROR_OF_DEATH, CSkillEffectActivation::startCommonStatBuff, PRIMARY_PENALTY);
        registerManaged(PANIC, CSkillEffectActivation::startCommonStatBuff, PRIMARY_PENALTY);
        registerNotifiedTimer(MAJESTY, 9518, 10, 5893, 5893, 0);
        registerManaged(BURNING_SPIRIT, CSkillEffectActivation::applySkillEffectSec);
        registerNotifiedTimer(ABSOLUTE_BARRIER, 717, 10, 700, 700, 2179);
        registerNotifiedTimer(ABSOLUTE_BLADE, 7432, 10, 4735, 4735, 4742);
        registerNotifiedTimer(REDUCTION_ARMOR, 1889, 10, 1043, 1043, 2197);
        registerNotifiedTimer(MOEBIUS, 9443, 10, 5550, 5552, 0);
        registerManaged(N_BUFF_WATER_DMG, CSkillEffectActivation::startInventoryIconTimer);
        registerManaged(N_BUFF_WIND_DMG, CSkillEffectActivation::startInventoryIconTimer);
        registerManaged(N_BUFF_EARTH_DMG, CSkillEffectActivation::startInventoryIconTimer);
        registerManaged(N_BUFF_FIRE_DMG, CSkillEffectActivation::startInventoryIconTimer);
        registerManaged(DECREASE_WEIGHT, CSkillEffectActivation::startFixedCombatBuff, new CSkillEffect.CarryLimit(180));
        registerManaged(REDUCE_WEIGHT, CSkillEffectActivation::startFixedCombatBuff, new CSkillEffect.CarryLimit(480));
        registerManaged(COUNTER_MIRROR, CSkillEffectActivation::startFixedCombatBuff, new CSkillEffect.CarryLimit(300));
        registerManaged(EARTH_WEAPON, CSkillEffectActivation::startFixedCombatBuff, fixed(MELEE_HIT, 4), fixed(MELEE_DAMAGE, 2L << 32));
        registerManaged(BURNING_WEAPON, CSkillEffectActivation::startFixedCombatBuff, fixed(MELEE_HIT, 3), fixed(MELEE_DAMAGE, 6L << 32));
        registerManaged(AQUA_SHOT, CSkillEffectActivation::startFixedCombatBuff, fixed(RANGED_HIT, 4));
        registerManaged(STORM_EYE, CSkillEffectActivation::startFixedCombatBuff, fixed(RANGED_HIT, 2), fixed(RANGED_DAMAGE, 3));
        registerManaged(STORM_SHOT, CSkillEffectActivation::startFixedCombatBuff, fixed(RANGED_HIT, -3), fixed(RANGED_DAMAGE, 5));
        registerManaged(EARTH_GUARDIAN, CSkillEffectActivation::startFixedCombatBuff, fixed(ARMOR_REDUCTION, 2));
        registerNotifiedTimer(EAGGLE_EYE, 8490, 10, 5157, 0, 5158, fixed(RANGED_CRITICAL, 2));
        registerNotifiedTimer(IllUSION_AVATAR, 3111, 10, 1377, 1377, 2215, fixed(MELEE_DAMAGE, 10L << 32));
        registerNotifiedTimer(FOCUS_SPRITS, 4832, 10, 5272, 0, 5273, fixed(MAGIC_CRITICAL, 5));
        registerManaged(CYCLONE, CSkillEffectActivation::startCasterTimer);
        registerManaged(LUCIFER, CSkillEffectActivation::startCasterTimer);
        registerManaged(miso1, CSkillEffectActivation::startMiso);
        registerManaged(miso2, CSkillEffectActivation::startMiso, fixed(MAX_HP, 100), fixed(MR, 10L << 32), fixed(HP_REGEN, 2));
        registerManaged(miso3, CSkillEffectActivation::startMiso, fixed(MELEE_DAMAGE, 3L << 32), fixed(RANGED_DAMAGE, 3),
                fixed(MAX_MP, 50L << 32), fixed(SP, 3), fixed(MP_REGEN, 2));
        registerManagedPlayerBuff(ANTA_MAAN, CSkillEffectActivation::startDragonMaan, specialResistance(eKind.DRAGON_SPELL, 5));
        registerManagedPlayerBuff(FAFU_MAAN, CSkillEffectActivation::startDragonMaan, specialResistance(eKind.SPIRIT, 5));
        registerManagedPlayerBuff(LIND_MAAN, CSkillEffectActivation::startDragonMaan, fixed(SP, 1), specialResistance(eKind.FEAR, 5));
        registerManagedPlayerBuff(VALA_MAAN, CSkillEffectActivation::startDragonMaan,
                fixed(MELEE_DAMAGE, 2L << 32), specialResistance(eKind.ABILITY, 5));
        registerManagedPlayerBuff(BIRTH_MAAN, CSkillEffectActivation::startDragonMaan,
                specialResistance(eKind.SPIRIT, 5), specialResistance(eKind.DRAGON_SPELL, 5));
        registerManagedPlayerBuff(SHAPE_MAAN, CSkillEffectActivation::startDragonMaan, fixed(SP, 1),
                specialResistance(eKind.SPIRIT, 5), specialResistance(eKind.DRAGON_SPELL, 5), specialResistance(eKind.FEAR, 5));
        registerManagedPlayerBuff(LIFE_MAAN, CSkillEffectActivation::startDragonMaan, fixed(SP, 1),
                fixed(MELEE_DAMAGE, 2L << 32), specialResistance(eKind.ALL, 5), fixed(ALL_PIERCE, 3));
        registerManagedPlayerBuff(ANTA_BUFF, CSkillEffectActivation::startDragonBlood, fixed(AC, -2), fixed(ELEMENTAL_RESISTANCE, 50));
        registerManagedPlayerBuff(FAFU_BUFF, CSkillEffectActivation::startDragonBlood,
                fixed(HP_REGEN, 3), fixed(MP_REGEN, 1), fixed(ELEMENTAL_RESISTANCE, 50L << 8));
        registerManagedPlayerBuff(RIND_BUFF, CSkillEffectActivation::startDragonBlood,
                fixed(MELEE_HIT, 3), fixed(RANGED_HIT, 3), fixed(ELEMENTAL_RESISTANCE, 50L << 24));
        final CSkillEffect seasonalHp = fixed(MAX_HP, 50);
        final CSkillEffect seasonalMp = fixed(MAX_MP, 30L << 32);
        registerManagedPlayerBuff(FEATHER_BUFF_A, CSkillEffectActivation::startFeatherBuff, seasonalHp, seasonalMp,
                fixed(HP_REGEN, 3), fixed(MP_REGEN, 3), fixed(MELEE_DAMAGE, 2L << 32), fixed(MELEE_HIT, 2),
                fixed(SP, 2), ARMOR_REDUCTION);
        registerManagedPlayerBuff(FEATHER_BUFF_B, CSkillEffectActivation::startFeatherBuff, seasonalHp, seasonalMp,
                fixed(MELEE_HIT, 2), fixed(SP, 1), ARMOR_REDUCTION);
        registerManagedPlayerBuff(FEATHER_BUFF_C, CSkillEffectActivation::startFeatherBuff, seasonalHp, seasonalMp, fixed(AC, -2));
        registerManagedPlayerBuff(FEATHER_BUFF_D, CSkillEffectActivation::startFeatherBuff, fixed(AC, -1));
        registerManagedPlayerBuff(성혈버프, CSkillEffectActivation::startSeonghyeolBuff, fixed(MAX_HP, 300), fixed(MAX_MP, 150L << 32),
                fixed(MELEE_DAMAGE, 3L << 32), fixed(RANGED_DAMAGE, 3), fixed(SP, 3), fixed(AC, -10), fixed(MR, 15L << 32),
                fixed(PVP_DAMAGE, 5), fixed(PVP_REDUCTION, 5L << 32));
        registerManagedPlayerBuff(메티스축복주문서, CSkillEffectActivation::startMetisBlessScroll, seasonalHp, seasonalMp,
                fixed(MELEE_HIT, 2), fixed(MELEE_DAMAGE, 2L << 32), fixed(RANGED_HIT, 2), fixed(RANGED_DAMAGE, 2),
                fixed(SP, 2), fixed(HP_REGEN, 3), fixed(MP_REGEN, 3));
        registerManagedPlayerBuff(DRAGON_HUNTER_BLESS, CSkillEffectActivation::startEventIconBuff);
        registerManagedPlayerBuff(HUNTER_BLESS, CSkillEffectActivation::startEventIconBuff);
        registerManagedPlayerBuff(HUNTER_BLESS2, CSkillEffectActivation::startEventIconBuff);
        registerManaged(TOGO_BUFF, (pc, id, seconds) -> {
            if (seconds <= 0 || pc.hasSkillEffect(id)) return;
            final int duration = Math.min(seconds, TOGO_BUFF_SECONDS);
            pc.skillEffectSetFromOwner(id, duration * 1000);
            SC_InventoryIcon.icoNew(pc, id, 4992, duration, true);
        });
        registerManagedPlayerBuff(COMA_A, CSkillEffectActivation::startComa, fixed(PRIMARY_STATS, (1L << 32) | 0x0505),
                fixed(WEAPON_HIT_RATE, 3), fixed(AC, -3));
        registerManagedPlayerBuff(COMA_B, CSkillEffectActivation::startComa, fixed(PRIMARY_STATS, (3L << 32) | 0x0505),
                fixed(WEAPON_HIT_RATE, 5), fixed(AC, -8), fixed(SP, 1));
        registerManagedPlayerBuff(CLAN_BUFF1, CSkillEffectActivation::startClanStance, fixed(MELEE_DAMAGE, 2L << 32), fixed(RANGED_DAMAGE, 2));
        registerManagedPlayerBuff(CLAN_BUFF2, CSkillEffectActivation::startClanStance, fixed(AC, -3));
        registerManagedPlayerBuff(CLAN_BUFF3, CSkillEffectActivation::startClanStance);
        registerManagedPlayerBuff(CLAN_BUFF4, CSkillEffectActivation::startClanStance);
        registerManagedPlayerBuff(정상의가호, CSkillEffectActivation::startNormalBlessing,
                fixed(PVP_REDUCTION, (long) TOP_RANKER_BLESSING_PVP_REDUCTION << 32));
        registerManagedPlayerBuff(천하장사버프, CSkillEffectActivation::startStrongmanBuff, fixed(ARMOR_REDUCTION, 5));
        registerBlessing(SIDE_OF_ME_BLESSING, 5);
        registerBlessing(RE_START_BLESSING, 3);
        registerBlessing(NEW_START_BLESSING, 2);
        registerBlessing(LIFE_BLESSING, 1);
        registerManagedPlayerBuff(격전의주문서, CSkillEffectActivation::startBattleScroll, fixed(AC, -5), fixed(MAGIC_HIT, 2),
                fixed(WEAPON_HIT_RATE, 5), fixed(RANGED_HIT, 5), fixed(PVP_DAMAGE, 5), fixed(PVP_REDUCTION, 5L << 32));
        registerManagedPlayerBuff(BUFF_특별한성장축복, CSkillEffectActivation::startSpecialBuff);
        registerManagedPlayerBuff(BUFF_특별한방어축복, CSkillEffectActivation::startSpecialBuff,
                seasonalHp, fixed(ARMOR_REDUCTION, 1), fixed(MR, 5L << 32));
        registerManagedPlayerBuff(BUFF_특별한공격축복, CSkillEffectActivation::startSpecialBuff,
                seasonalMp, fixed(MELEE_DAMAGE, 2L << 32), fixed(RANGED_DAMAGE, 2), fixed(SP, 2));
        registerManagedPlayerBuff(BUFF_SAEL, CSkillEffectActivation::startNpcBloodBuff, fixed(AC, -8),
                fixed(RANGED_HIT, 6), fixed(RANGED_DAMAGE, 3), fixed(MAX_HP, 80), fixed(MAX_MP, 10L << 32),
                fixed(HP_REGEN, 8), fixed(MP_REGEN, 1), fixed(ELEMENTAL_RESISTANCE, 30));
        registerManagedPlayerBuff(BUFF_GUNTER, CSkillEffectActivation::startNpcBloodBuff, fixed(PRIMARY_STATS, 5 << 8),
                fixed(RANGED_HIT, 7), fixed(RANGED_DAMAGE, 5), fixed(MAX_HP, 100), fixed(MAX_MP, 40L << 32),
                fixed(HP_REGEN, 10), fixed(MP_REGEN, 3));
        final CSkillEffect[] crayBlood = { fixed(MELEE_HIT, 5), fixed(MELEE_DAMAGE, 1L << 32),
                fixed(RANGED_HIT, 5), fixed(RANGED_DAMAGE, 1), fixed(MAX_HP, 100), fixed(MAX_MP, 50L << 32),
                fixed(HP_REGEN, 3), fixed(MP_REGEN, 3) };
        registerManagedPlayerBuff(BUFF_CRAY, CSkillEffectActivation::startNpcBloodBuff, crayBlood);
        registerManagedPlayerBuff(BUFF_Vala, CSkillEffectActivation::startNpcBloodBuff, crayBlood);
        registerManagedPlayerBuff(DRAGON_SET, CSkillEffectActivation::startDragonSet, fixed(MELEE_DAMAGE, 3L << 32),
                fixed(RANGED_DAMAGE, 3), fixed(RANGED_HIT, 3), fixed(AC, -3), fixed(SP, 2));
        registerManagedPlayerBuff(SOUL_BARRIER, CSkillEffectActivation::startTimedInventoryIcon);
        registerManagedPlayerBuff(TITANL_RISING, CSkillEffectActivation::startTimedInventoryIcon);
        registerNotifiedTimer(STRIKER_GALE, 2357, 10, 1084, 1084, 2200);
        registerNotifiedTimer(BLOW_ATTACK, 8843, 10, 5266, 5266, 5267);
        registerManagedPlayerBuff(BLESS_WEAPON, CSkillEffectActivation::startWeaponBuff, fixed(MELEE_DAMAGE, 2L << 32), fixed(MELEE_HIT, 2));
        registerManagedPlayerBuff(HOLY_WEAPON, CSkillEffectActivation::startWeaponBuff, fixed(MELEE_DAMAGE, 1L << 32), fixed(MELEE_HIT, 1));
        registerManagedPlayerBuff(ENCHANT_WEAPON, CSkillEffectActivation::startWeaponBuff, fixed(MELEE_DAMAGE, 2L << 32));
        registerManagedPlayerBuff(SHADOW_FANG, CSkillEffectActivation::startWeaponBuff, fixed(MELEE_DAMAGE, 5L << 32));
        registerCube(CUBE_AVATAR, 5322, 3073);
        registerCube(CUBE_RICH, 5309, 1348, fixed(SP, 2));
        registerCube(CUBE_GOLEM, 5314, 3075, fixed(AC, -8));
        registerCube(CUBE_OGRE, 5312, 3074, fixed(MELEE_DAMAGE, 4L << 32), fixed(MELEE_HIT, 4));
        registerContextual(IMPACT, CSkillEffectActivation::castImpact, CSkillEffectActivation::startImpact, ALL_PIERCE, IMPACT_PROBABILITY);
        registerContextual(GRACE_AVATAR, CSkillEffectActivation::castGraceAvatar, CSkillEffectActivation::startGraceAvatar,
                specialResistance(eKind.ALL, 5));
        registerContextual(IMMUNE_TO_HARM, CSkillEffectActivation::castImmuneToHarm, CSkillEffectActivation::startImmuneToHarm);
        registerContextual(ELEMENTAL_FALL_DOWN, CSkillEffectActivation::castElementalFallDown, CSkillEffectActivation::startElementalFallDown,
                ELEMENTAL_WEAKNESS);
        registerContextual(FOG_OF_SLEEPING, CSkillEffectActivation::castSleep, CSkillEffectActivation::startSleep);
        registerContextual(DARK_BLIND, CSkillEffectActivation::castSleep, CSkillEffectActivation::startSleep);
        registerContextual(PHANTASM, CSkillEffectActivation::castSleep, CSkillEffectActivation::startSleep);
        registerContextual(CURSE_BLIND, CSkillEffectActivation::castBlind, CSkillEffectActivation::startBlind);
        registerContextual(DARKNESS, CSkillEffectActivation::castBlind, CSkillEffectActivation::startBlind);
        registerClanBuff(혈맹버프AC, fixed(AC, -5));
        registerClanBuff(혈맹버프마방, fixed(MR, 10L << 32));
        registerClanBuff(혈맹버프PVP추가, fixed(PVP_DAMAGE, 3));
        registerClanBuff(혈맹버프PVP감소, fixed(PVP_REDUCTION, 3L << 32));
        registerClanBuff(혈맹버프HP증가, fixed(MAX_HP, 150));
        registerClanBuff(혈맹버프올내성, specialResistance(eKind.ALL, 3));
        registerClanBuff(혈맹버프올적중, fixed(ALL_PIERCE, 3));
        registerClanBuff(혈맹버프올스텟, fixed(PRIMARY_STATS, 0x030303030303L));
        registerClanBuff(혈맹버프회복);
        registerManaged(HOLY_WALK, CSkillEffectActivation::startBraveSpeed);
        registerManaged(MOVING_ACCELERATION, CSkillEffectActivation::startBraveSpeed);
        registerManaged(BLOOD_LUST, CSkillEffectActivation::startBraveSpeed);
        registerManagedPlayerBuff(HURRICANE, CSkillEffectActivation::startBraveVisual);
        registerManagedPlayerBuff(FOCUS_WAVE, CSkillEffectActivation::startFocusWave);
        registerManagedPlayerBuff(SAND_STORM, CSkillEffectActivation::startBraveVisual);
        registerManagedPlayerBuff(DANCING_BLADES, CSkillEffectActivation::startBraveVisual);
        registerContextual(WIND_SHACKLE, CSkillEffectActivation::castWindShackle, CSkillEffectActivation::startWindShackle);
        registerContextual(MOB_WINDSHACKLE_1, CSkillEffectActivation::castWindShackle, CSkillEffectActivation::startWindShackle);
        registerContextual(RINDVIOR_WIND_SHACKLE, CSkillEffectActivation::castWindShackle, CSkillEffectActivation::startWindShackle);
        registerContextual(RINDVIOR_WIND_SHACKLE_1, CSkillEffectActivation::castWindShackle, CSkillEffectActivation::startWindShackle);
        registerContextual(DRAKE_WIND_SHACKLE, CSkillEffectActivation::castWindShackle, CSkillEffectActivation::startWindShackle);
        registerContextual(DEATH_HEAL, CSkillEffectActivation::castDeathHeal, CSkillEffectActivation::startDeathHeal);
        registerContextual(DEATH_HEAL_Mob, CSkillEffectActivation::castDeathHeal, CSkillEffectActivation::startDeathHeal);
        registerContextual(NPC_DISEASE, CSkillEffectActivation::castNpcDisease, CSkillEffectActivation::startNpcDiseaseFromOwner);
        registerContextual(NPC_STRIKER_GALE, CSkillEffectActivation::castNpcStrikerGale, CSkillEffectActivation::startNpcStrikerGaleFromOwner);
        registerContextual(NPC_MURYAN_HOLD, CNpcMuryanHold::cast, CNpcMuryanHold::startFromOwner);
        registerContextual(STATUS_FREEZE, CSkillEffectActivation::castStatusFreeze, CSkillEffectActivation::startStatusFreeze);
        registerContextual(INVISIBILITY, CSkillEffectActivation::castInvisibility, CSkillEffectActivation::startInvisibility);
        registerContextual(BLIND_HIDING, CSkillEffectActivation::castInvisibility, CSkillEffectActivation::startInvisibility);
        registerContextual(RINDVIOR_SILENCE, CSkillEffectActivation::castRindviorSilence, CSkillEffectActivation::startRindviorSilence);
        registerContextual(SHAPE_CHANGE, CSkillEffectActivation::onShapeChange, CSkillEffectActivation::PumpStartTransformSkill);
        registerContextual(TOMAHAWK, CSkillEffectActivation::onTomahawk, CSkillEffectActivation::startTomahawkFromOwner);
        registerContextual(ARMOR_BRAKE, CSkillEffectActivation::castArmorBreak, CSkillEffectActivation::startArmorBreakFromOwner);
        registerContextual(POWERRIP, CSkillEffectActivation::onPowerRip, CSkillEffectActivation::startPowerRipFromOwner);
        registerContextual(DESPERADO, CSkillEffectActivation::onDesperado, CSkillEffectActivation::startDesperadoFromOwner);
        registerContextual(THUNDER_GRAB, CSkillEffectActivation::onThunderGrab, CSkillEffectActivation::startThunderGrabFromOwner);
        for (int id : new int[] {MOB_TIKAL_RANGE_STUN, MOB_RANGE_STUN_ALT_19, Mob_RANGESTUN_30,
                PONOS_SHOCK_STUN, FAUST_SPIRIT_SHOCK_STUN}) {
            registerContextual(id, CSkillEffectActivation::castNpcStun, CSkillEffectActivation::startNpcStunFromOwner);
        }
        registerContextual(프라임, null, CSkillEffectActivation::startPrimeFromOwner,
                fixed(BOW_HIT_RATE, 3), fixed(BOW_DAMAGE_RATE, 3),
                fixed(WEAPON_HIT_RATE, 3), fixed(WEAPON_DAMAGE_RATE, 3),
                fixed(SP, 2), fixed(MAGIC_HIT, 2));
        registerContextual(프라임1, null, CSkillEffectActivation::startPrimeFromOwner,
                fixed(BOW_HIT_RATE, 9), fixed(BOW_DAMAGE_RATE, 9),
                fixed(WEAPON_HIT_RATE, 9), fixed(WEAPON_DAMAGE_RATE, 9),
                fixed(SP, 6), fixed(MAGIC_HIT, 6), fixed(MAX_HP, 500));
        registerManaged(잠재력저지먼트1, null, new CSkillEffect.SpecialPenalty(eKind.ABILITY.value(), -15));
        registerManaged(잠재력저지먼트2, null, new CSkillEffect.SpecialPenalty(eKind.SPIRIT.value(), -15));
        registerManaged(잠재력저지먼트3, null, new CSkillEffect.SpecialPenalty(eKind.DRAGON_SPELL.value(), -15));
        registerManaged(잠재력저지먼트4, null, new CSkillEffect.SpecialPenalty(eKind.FEAR.value(), -15));
        registerManaged(잠재력저지먼트5, null, fixed(MR, -15L << 32));
        registerManaged(어드밴스, null, MAX_HP, MAX_MP);
        registerManaged(STATUS_WISDOM_POTION, null, fixed(SP, 2), fixed(MP_REGEN, 2));
        registerManaged(POLY_RING_MASTER, null, fixed(MAX_HP, 200),
                fixed(PRIMARY_STATS, 0x010101010101L));
        registerManaged(BRAVE_AVATAR_1ST, null, fixed(MR, 10L << 32),
                fixed(PRIMARY_STATS, 0x010101L), specialResistance(eKind.ALL, 2));
        registerManaged(버서크, null, specialResistance(eKind.ALL, 20));
        registerManaged(버닝샷, null, specialResistance(eKind.ALL, 3));
        registerManaged(STATUS_CASHSCROLL, null, fixed(MAX_HP, 50));
        registerManaged(STATUS_CASHSCROLL2, null, fixed(MAX_MP, 40L << 32));
        registerManaged(STATUS_CASHSCROLL3, null, fixed(MELEE_DAMAGE, 3L << 32), fixed(MELEE_HIT, 3), fixed(SP, 3));
        registerManaged(STATUS_CASHSCROLL4, null, fixed(SP, 3), fixed(BASE_MAGIC_HIT, 5), fixed(PVP_REDUCTION, 3L << 32));
        registerManaged(STATUS_CASHSCROLL5, null, fixed(RANGED_DAMAGE, 3), fixed(RANGED_HIT, 5), fixed(PVP_REDUCTION, 3L << 32));
        registerManaged(STATUS_CASHSCROLL6, null, fixed(WEAPON_DAMAGE_RATE, 3), fixed(MELEE_HIT, 5), fixed(PVP_REDUCTION, 3L << 32));
        registerManaged(완력빙수, null, fixed(PRIMARY_STATS, 1), fixed(MELEE_DAMAGE, 3L << 32), fixed(MELEE_HIT, 5));
        registerManaged(민첩빙수, null, fixed(PRIMARY_STATS, 1 << 8), fixed(RANGED_DAMAGE, 3), fixed(RANGED_HIT, 5));
        registerManaged(지식빙수, null, fixed(PRIMARY_STATS, 1 << 16), fixed(MAX_MP, 50L << 32),
                SP, new CSkillEffect.UpperWord(MAGIC_HIT));
        frozen = true;
    }

    private final CSkillEffectActivation.SkillHandler cast;
    private final CSkillEffectPumpEnd.StopHandler stop;
    private final PumpStartEffect start;
    private final CSkillEffect[] effects;
    private final boolean instant;

    @FunctionalInterface
    interface PumpStartEffect extends CSkillEffect {
        void apply(User target, int skillId, int duration);

        @Override default void pumpStart(User target, int skillId, int duration) {
            apply(target, skillId, duration);
        }
    }

    @FunctionalInterface
    private interface ContextStartEffect {
        void apply(User target, int skillId, int duration, int option, int gfx, boolean partyMember);
    }

    private record ContextualCast(CSkillEffectActivation.SkillHandler cast, ContextStartEffect start)
            implements CSkillEffectActivation.SkillHandler {
        @Override public CSkillEffectActivation.HandlerResult handle(CSkillUse su, CCreature target,
                int undeadType, Iterator<?> targets) {
            return cast != null ? cast.handle(su, target, undeadType, targets)
                    : CSkillEffectActivation.HandlerResult.NOT_HANDLED;
        }
    }

    private CSkillInfo(CSkillEffectActivation.SkillHandler cast, CSkillEffectPumpEnd.StopHandler stop,
            PumpStartEffect start, CSkillEffect[] effects, boolean instant) {
        this.cast = cast;
        this.stop = stop;
        this.start = start;
        this.effects = effects;
        this.instant = instant;
    }

    static CSkillInfo get(int skillId) {
        if (skillId < 0) return null;
        if (skillId >= PAGED_LIMIT) return sparse.get(skillId);
        final CSkillInfo[] page = pages[skillId >>> PAGE_SHIFT];
        return page == null ? null : page[skillId & (PAGE_SIZE - 1)];
    }

    private static void put(int skillId, CSkillInfo info) {
        if (skillId >= PAGED_LIMIT) {
            sparse.put(skillId, info);
        } else {
            final int index = skillId >>> PAGE_SHIFT;
            CSkillInfo[] page = pages[index];
            if (page == null) pages[index] = page = new CSkillInfo[PAGE_SIZE];
            page[skillId & (PAGE_SIZE - 1)] = info;
        }
    }

    static void registerInstant(int skillId, CSkillEffectActivation.SkillHandler cast) {
        registerCast(skillId, cast, true);
    }

    static void registerCast(int skillId, CSkillEffectActivation.SkillHandler cast, boolean instant) {
        if (frozen || skillId < 0 || cast == null) return;
        if (get(skillId) != null) throw new IllegalStateException("Duplicate skill cast " + skillId);
        put(skillId, new CSkillInfo(cast, null, null, null, instant));
    }

    static void registerPumpEnd(int skillId, CSkillEffectPumpEnd.StopHandler stop) {
        if (frozen || skillId < 0 || stop == null) return;
        CSkillInfo prior = get(skillId);
        if (prior != null && prior.stop != null) throw new IllegalStateException("Duplicate skill end " + skillId);
        put(skillId, new CSkillInfo(prior == null ? null : prior.cast, stop, null, null,
                prior != null && prior.instant));
    }

    private static void registerManaged(int skillId, PumpStartEffect start, CSkillEffect... effects) {
        registerManagedWithFallback(skillId, start, null, effects);
    }

    private static void registerCube(int id, int icon, int tooltip, CSkillEffect... effects) {
        registerContextual(id, CSkillEffectActivation::castCubeBuff,
                (pc, skillId, duration, iconDuration, gfx, partyMember) ->
                        CSkillEffectActivation.startCubeBuff(pc, skillId, duration, iconDuration, gfx, partyMember, icon, tooltip),
                effects);
    }

    private static void registerContextual(int id, CSkillEffectActivation.SkillHandler cast, ContextStartEffect start,
            CSkillEffect... effects) {
        final CSkillInfo prior = get(id);
        if (prior != null && (prior.cast != null || prior.start != null || prior.effects != null))
            throw new IllegalStateException("Duplicate contextual skill definition " + id);
        put(id, new CSkillInfo(new ContextualCast(cast, start), prior == null ? null : prior.stop, null, effects, false));
    }

    private static void registerClanBuff(int id, CSkillEffect... effects) {
        registerContextual(id, null, PcClanBuffEffects::startScrollFromOwner, effects);
    }

    private static void registerBlessing(int skillId, int amount) {
        registerManagedPlayerBuff(skillId, CSkillEffectActivation::startLegacyBlessing,
                fixed(ARMOR_REDUCTION, amount), fixed(MELEE_DAMAGE, (long) amount << 32), fixed(RANGED_DAMAGE, amount));
    }

    private static void registerManagedPlayerBuff(int skillId, PumpStartEffect start, CSkillEffect... effects) {
        registerManagedWithFallback(skillId, start, CSkillEffectActivation::ignoreNonPlayerBuff, effects);
    }

    private static void registerNotifiedTimer(int skillId, int icon, int priority, int tooltip, int start, int end,
            CSkillEffect... effects) {
        final boolean statModifier = effects.length != 0;
        registerManaged(skillId, (pc, id, duration) ->
                CSkillEffectActivation.startNoticeTimer(pc, id, duration, icon, priority, tooltip, start, end, statModifier), effects);
    }

    private static void registerManagedWithFallback(int skillId, PumpStartEffect start,
            CSkillEffectActivation.SkillHandler fallback, CSkillEffect... effects) {
        CSkillInfo prior = get(skillId);
        if (prior == null || prior.stop == null || prior.cast != null)
            throw new IllegalStateException("Invalid managed skill definition " + skillId);
        put(skillId, new CSkillInfo(fallback, prior.stop, start, effects, false));
    }

    private static CSkillEffect specialResistance(eKind kind, int amount) {
        final int shift = (kind.value() - 1) << 3;
        return fixed(SPECIAL_RESISTANCE, (long) amount << shift);
    }

    private static CSkillEffect fixed(CSkillEffect.Bonus effect, long captured) {
        return new CSkillEffect.Fixed(effect, captured);
    }

    public static void ActivateAuraSkill(User pc, CSkillEffect_p_aura source) {
        if (source == null) {
            if (pc.hasSkillEffect(BRAVE_AVATAR_1ST)) pc.skillEffectRemoveFromOwner(BRAVE_AVATAR_1ST, true);
            else pc.setReceivedAuraFromOwner(null);
            return;
        }
        pc.setReceivedAuraFromOwner(source);
        if (pc.hasSkillEffect(BRAVE_AVATAR_1ST)) return;
        pc.skillEffectSetFromOwner(BRAVE_AVATAR_1ST, -1);
        pc.applySkillModifierFromOwner(BRAVE_AVATAR_1ST, 0L);
        SC_InventoryIcon.iconNewUnLimit(pc, 아우라, 3432, true);
        SC_OwnCharStatus2.send(pc);
    }

    CSkillEffectActivation.HandlerResult activateSkillEffects(CSkillUse su, CCreature target,
            int undeadType, Iterator<?> targets) {
        if (start != null) {
            final int skillId = su.hdSkillId();
            final CCreature recipient = switch (skillId) {
                case CYCLONE, FOCUS_SPRITS -> su.hdUser();
                case LUCIFER, BLOW_ATTACK -> su.hdPlayer();
                case HUNTER_BLESS, 성혈버프 -> target != null ? target : su.hdTarget();
                default -> target;
            };
            if (!(recipient instanceof User pc))
                return cast == null ? CSkillEffectActivation.HandlerResult.NOT_HANDLED
                        : cast.handle(su, target, undeadType, targets);
            int duration = skillId == SHINING_AURA || skillId == SHIELD
                    || skillId == DRESS_DEXTERITY || skillId == DRESS_MIGHTY || skillId == GLOWING_AURA
                    || skillId == PHYSICAL_ENCHANT_STR || skillId == PHYSICAL_ENCHANT_DEX || skillId == BRAVE_AURA
                    || skillId == BLESSED_ARMOR || skillId == IRON_SKIN || skillId == FIRE_SHIELD
                    || skillId == BURNING_WEAPON || skillId == STORM_EYE || skillId == STORM_SHOT
                    || skillId == HURRICANE || skillId == FOCUS_WAVE || skillId == SAND_STORM || skillId == DANCING_BLADES
                    || skillId == EARTH_GUARDIAN || skillId == 격전의주문서
                    || skillId == BLESS_WEAPON || skillId == HOLY_WEAPON || skillId == ENCHANT_WEAPON || skillId == SHADOW_FANG
                    || skillId == BUFF_특별한성장축복 || skillId == BUFF_특별한방어축복 || skillId == BUFF_특별한공격축복
                    ? su.hdGetBuffIconDuration() : CSkillEffectActivation.durationSecForBuff(su, skillId);
            return pc.submitSkillPumpStart(skillId, duration)
                    ? CSkillEffectActivation.HandlerResult.HANDLED : CSkillEffectActivation.HandlerResult.CONTINUE;
        }
        if (cast == null) return CSkillEffectActivation.HandlerResult.NOT_HANDLED;
        return instant ? cast.instant(su, target, undeadType, targets)
                : cast.handle(su, target, undeadType, targets);
    }

    public static void contextStartFromOwner(User target, int skillId, int duration, int option,
            int gfx, boolean partyMember) {
        final CSkillInfo info = get(skillId);
        if (info == null || !(info.cast instanceof ContextualCast contextual)) return;
        final var session = target.BeginParamChange();
        try {
            contextual.start().apply(target, skillId, duration, option, gfx, partyMember);
        } catch (RuntimeException | Error failure) {
            if (!target.hasSkillEffect(skillId)) target.removeSkillModifierFromOwner(skillId);
            throw failure;
        } finally {
            target.EndParamChange(session);
        }
    }

    public static void pumpStartFromOwner(User target, int skillId, int duration) {
        CSkillInfo info = get(skillId);
        if (info == null || info.start == null) return;
        final var session = target.BeginParamChange();
        try {
            info.start.pumpStart(target, skillId, duration);
        } catch (RuntimeException | Error failure) {
            if (!target.hasSkillEffect(skillId)) target.removeSkillModifierFromOwner(skillId);
            throw failure;
        } finally {
            target.EndParamChange(session);
        }
    }

    public static boolean hasDiseaseEffect(CCreature target) {
        return target.hasSkillEffect(DISEASE) || target.hasSkillEffect(MOB_DISEASE_1)
                || target.hasSkillEffect(MOB_DISEASE_30);
    }

    public static boolean isManaged(int skillId) {
        CSkillInfo info = get(skillId);
        return info != null && info.effects != null;
    }

    public static final int BERSERKERS_SUPPORT_VARIANT = 1;

    public static long berserkersModifier(boolean support) {
        return support ? (5L << 32) | 2L : (2L << 32) | 8L;
    }

    public static boolean submitSupportBerserkers(User target) {
        return target.submitSkillPumpStart(BERSERKERS, -320);
    }

    public static void applyFixedModifierFromOwner(User target, int skillId) {
        final long captured = switch (skillId) {
            case AQUA_PROTECTER, FREEZEENG_ARMOR -> 5;
            case SHINING_ARMOR -> 10;
            case SOLID_CARRIAGE -> 15;
            case DRESS_EVASION -> 18;
            case RESIST_MAGIC -> 10L << 32;
            case GLOWING_AURA -> (5L << 32) | 5;
            case IllUSION_OGRE -> (4L << 32) | 4;
            case ENCHANT_ACURUCY -> 5;
            case BOUNCE_ATTACK -> 6;
            case PATIENCE -> 2;
            case GUARD_BREAK -> 10;
            case BERSERKERS -> berserkersModifier(false);
            case WEAKNESS, MOB_WEAKNESS_1 -> (-5L << 32) | Integer.toUnsignedLong(-1);
            case DISEASE, MOB_DISEASE_1, MOB_DISEASE_30 -> Integer.toUnsignedLong(-6);
            case FEAR -> -25;
            case HORROR_OF_DEATH -> 0x030003L;
            case PANIC -> 0x010101010101L;
            case CLEAR_MIND -> 0x00010101;
            case PHYSICAL_ENCHANT_STR -> 5;
            case PHYSICAL_ENCHANT_DEX -> 5 << 8;
            case RESIST_ELEMENTAL -> 0x0a0a0a0a;
            case ELEMENTAL_PROTECTION -> (3L << 32) | switch (target.getElfAttr()) {
                case 1 -> 50L << 16;
                case 2 -> 50L << 24;
                case 4 -> 50L;
                case 8 -> 50L << 8;
                default -> 0L;
            };
            case INSIGHT -> 0x0101010101L;
            case MIRROR_IMAGE, UNCANNY_DODGE -> 30;
            default -> throw new IllegalArgumentException("No fixed modifier for " + skillId);
        };
        target.applySkillModifierFromOwner(skillId, captured);
    }

    void pump(CCreature target, long captured, SkillEffectContainer.CCreatureSkillMod modifiers) {
        for (CSkillEffect effect : effects) {
            if (effect.checkPumpCondition(target)) effect.pump(captured, modifiers);
        }
    }

    public record FixedItemBonuses(int hp, int mp, int meleeDamage, int meleeHit,
            int rangedDamage, int rangedHit, int sp, int magicHit, int pvpReduction,
            int ac, int mr, int pvpDamage, int allResistance, int allPierce, long primaryStats) {}

    public static FixedItemBonuses fixedItemBonuses(int skillId) {
        final CSkillInfo info = get(skillId);
        if (info == null || info.effects == null) {
            throw new IllegalArgumentException("Missing fixed item skill " + skillId);
        }
        final var stats = new SkillEffectContainer.CCreatureSkillMod();
        for (CSkillEffect effect : info.effects) {
            if (!(effect instanceof CSkillEffect.Fixed fixed)) {
                throw new IllegalArgumentException("Non-fixed effect in item skill " + skillId);
            }
            fixed.pump(0, stats);
        }
        return new FixedItemBonuses(stats.hp, stats.mp, stats.meleeDamage + stats.weaponDamageRate,
                stats.meleeHit + stats.weaponHitRate, stats.rangedDamage + stats.bowDamageRate,
                stats.rangedHit + stats.bowHitRate, stats.sp, stats.magicHit + stats.baseMagicHit,
                stats.pvpReduction, stats.ac, stats.mr, stats.pvpDamage,
                (int) ((stats.specialResistance >>> ((eKind.ALL.value() - 1) << 3)) & 0xffL),
                (int) ((stats.specialResistance >>> 48) & 0xffL), stats.effectivePrimaryStats());
    }

    boolean hasCast() {
        return start != null || (cast != null && (!(cast instanceof ContextualCast contextual) || contextual.cast() != null));
    }

    CSkillEffectPumpEnd.StopHandler stopHandler() { return stop; }

    public static boolean grantSupportAdvance(User target, int seconds) {
        return CIOThreadCallback.getInstance().submitSupportAdvance(target, seconds);
    }
}
