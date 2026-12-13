// 캐릭터의 버프 상태를 저장하고 복원한다.
package l1j.server.server.datatables;

import static l1j.server.server.model.character.skill.CSkillId.ADDITIONAL_FIRE;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.BERSERKERS;
import static l1j.server.server.model.character.skill.CSkillId.BIRTH_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.BLOW_ATTACK;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한공격축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한방어축복;
import static l1j.server.server.model.character.skill.CSkillId.BUFF_특별한성장축복;
import static l1j.server.server.model.character.skill.CSkillId.BURNING_SPIRIT;
import static l1j.server.server.model.character.skill.CSkillId.BUYER_COOLTIME;
import static l1j.server.server.model.character.skill.CSkillId.CLEAR_MIND;
import static l1j.server.server.model.character.skill.CSkillId.COMA_A;
import static l1j.server.server.model.character.skill.CSkillId.COMA_B;
import static l1j.server.server.model.character.skill.CSkillId.CONCENTRATION;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_0_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_0_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_10_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_10_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_11_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_11_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_12_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_12_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_13_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_13_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_14_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_14_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_15_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_15_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_16_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_16_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_17_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_17_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_18_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_18_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_19_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_19_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_1_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_1_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_20_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_20_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_21_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_21_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_22_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_22_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_23_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_23_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_2_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_2_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_3_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_3_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_4_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_4_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_5_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_5_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_6_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_6_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_7_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_7_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_8_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_8_S;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_9_N;
import static l1j.server.server.model.character.skill.CSkillId.COOKING_1_9_S;
import static l1j.server.server.model.character.skill.CSkillId.COOK_DEX;
import static l1j.server.server.model.character.skill.CSkillId.COOK_DEX_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_GROW;
import static l1j.server.server.model.character.skill.CSkillId.COOK_GROW_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_INT;
import static l1j.server.server.model.character.skill.CSkillId.COOK_INT_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR_1;
import static l1j.server.server.model.character.skill.CSkillId.COOK_STR_12;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_MIRROR;
import static l1j.server.server.model.character.skill.CSkillId.CYCLONE;
import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.DECREASE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.DISEASE;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_PUPLE;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_SKIN;
import static l1j.server.server.model.character.skill.CSkillId.DRAGON_TOPAZ;
import static l1j.server.server.model.character.skill.CSkillId.DRESS_EVASION;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_FIRE;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_PROTECTION;
import static l1j.server.server.model.character.skill.CSkillId.EMERALD_NO;
import static l1j.server.server.model.character.skill.CSkillId.EMERALD_YES;
import static l1j.server.server.model.character.skill.CSkillId.ENCHANT_ACURUCY;
import static l1j.server.server.model.character.skill.CSkillId.ERASE_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.EXP_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.EXP_POTION;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.FAFU_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.FEAR;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_A;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_B;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_C;
import static l1j.server.server.model.character.skill.CSkillId.FEATHER_BUFF_D;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_WAVE;
import static l1j.server.server.model.character.skill.CSkillId.FREEZEENG_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.GIGANTIC;
import static l1j.server.server.model.character.skill.CSkillId.GUARD_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.HORROR_OF_DEATH;
import static l1j.server.server.model.character.skill.CSkillId.HURRICANE;
import static l1j.server.server.model.character.skill.CSkillId.INSIGHT;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_DIAMONDGOLEM;
import static l1j.server.server.model.character.skill.CSkillId.IllUSION_LICH;
import static l1j.server.server.model.character.skill.CSkillId.LIFE_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.LIFE_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.LIND_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.MAJESTY;
import static l1j.server.server.model.character.skill.CSkillId.MORTAL_BODY;
import static l1j.server.server.model.character.skill.CSkillId.NATURES_TOUCH;
import static l1j.server.server.model.character.skill.CSkillId.NEW_START_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.PANIC;
import static l1j.server.server.model.character.skill.CSkillId.PATIENCE;
import static l1j.server.server.model.character.skill.CSkillId.POLLUTE_WATER;
import static l1j.server.server.model.character.skill.CSkillId.POLY_RING_MASTER;
import static l1j.server.server.model.character.skill.CSkillId.PRIDE;
import static l1j.server.server.model.character.skill.CSkillId.QUAKE;
import static l1j.server.server.model.character.skill.CSkillId.REDUCE_WEIGHT;
import static l1j.server.server.model.character.skill.CSkillId.RESIST_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.RE_START_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.RIND_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.SAND_STORM;
import static l1j.server.server.model.character.skill.CSkillId.SHAPE_CHANGE;
import static l1j.server.server.model.character.skill.CSkillId.SHAPE_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.SHINING_ARMOR;
import static l1j.server.server.model.character.skill.CSkillId.SIDE_OF_ME_BLESSING;
import static l1j.server.server.model.character.skill.CSkillId.SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.SOLID_CARRIAGE;
import static l1j.server.server.model.character.skill.CSkillId.SOUL_OF_FLAME;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL3;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL4;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL5;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CASHSCROLL6;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CHAT_PROHIBITED;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_DRAGON_PEARL;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_ELFBRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FRUIT;
import static l1j.server.server.model.character.skill.CSkillId.STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.SetBuff;
import static l1j.server.server.model.character.skill.CSkillId.TOGO_BUFF;
import static l1j.server.server.model.character.skill.CSkillId.USER_WANTED;
import static l1j.server.server.model.character.skill.CSkillId.USER_WANTED1;
import static l1j.server.server.model.character.skill.CSkillId.VALA_MAAN;
import static l1j.server.server.model.character.skill.CSkillId.VENOM_RESIST;
import static l1j.server.server.model.character.skill.CSkillId.WEAKNESS;
import static l1j.server.server.model.character.skill.CSkillId.WIND_SHACKLE;
import static l1j.server.server.model.character.skill.CSkillId.WITCH_MANA_POTION;
import static l1j.server.server.model.character.skill.CSkillId.ac5;
import static l1j.server.server.model.character.skill.CSkillId.hp300;
import static l1j.server.server.model.character.skill.CSkillId.mp300;
import static l1j.server.server.model.character.skill.CSkillId.mr15;
import static l1j.server.server.model.character.skill.CSkillId.pvp감소7;
import static l1j.server.server.model.character.skill.CSkillId.pvp대미지7;
import static l1j.server.server.model.character.skill.CSkillId.sp5;
import static l1j.server.server.model.character.skill.CSkillId.가드피어;
import static l1j.server.server.model.character.skill.CSkillId.가드피어호러;
import static l1j.server.server.model.character.skill.CSkillId.게일샷;
import static l1j.server.server.model.character.skill.CSkillId.경험치10;
import static l1j.server.server.model.character.skill.CSkillId.경험치보너스20;
import static l1j.server.server.model.character.skill.CSkillId.공포내성3;
import static l1j.server.server.model.character.skill.CSkillId.공포적중5;
import static l1j.server.server.model.character.skill.CSkillId.근거리대미지5;
import static l1j.server.server.model.character.skill.CSkillId.기술내성8;
import static l1j.server.server.model.character.skill.CSkillId.기술적중5;
import static l1j.server.server.model.character.skill.CSkillId.나루토감사캔디;
import static l1j.server.server.model.character.skill.CSkillId.네메시스;
import static l1j.server.server.model.character.skill.CSkillId.대미지감소5;
import static l1j.server.server.model.character.skill.CSkillId.덱3;
import static l1j.server.server.model.character.skill.CSkillId.래스트;
import static l1j.server.server.model.character.skill.CSkillId.램페이지;
import static l1j.server.server.model.character.skill.CSkillId.레벨업보너스;
import static l1j.server.server.model.character.skill.CSkillId.레이징포스;
import static l1j.server.server.model.character.skill.CSkillId.리덕션베테랑;
import static l1j.server.server.model.character.skill.CSkillId.마법적중5;
import static l1j.server.server.model.character.skill.CSkillId.맥시멈;
import static l1j.server.server.model.character.skill.CSkillId.메티스정성스프;
import static l1j.server.server.model.character.skill.CSkillId.메티스정성요리;
import static l1j.server.server.model.character.skill.CSkillId.메티스축복주문서;
import static l1j.server.server.model.character.skill.CSkillId.모든내성3;
import static l1j.server.server.model.character.skill.CSkillId.모든속성저항20;
import static l1j.server.server.model.character.skill.CSkillId.모든적중3;
import static l1j.server.server.model.character.skill.CSkillId.무인혈맹;
import static l1j.server.server.model.character.skill.CSkillId.버서크대기;
import static l1j.server.server.model.character.skill.CSkillId.비욘드;
import static l1j.server.server.model.character.skill.CSkillId.세인트;
import static l1j.server.server.model.character.skill.CSkillId.어드밴스;
import static l1j.server.server.model.character.skill.CSkillId.에볼루션;
import static l1j.server.server.model.character.skill.CSkillId.에테리얼;
import static l1j.server.server.model.character.skill.CSkillId.엘리멘탈대기;
import static l1j.server.server.model.character.skill.CSkillId.엠파이어오버로드;
import static l1j.server.server.model.character.skill.CSkillId.용언내성3;
import static l1j.server.server.model.character.skill.CSkillId.용언적중5;
import static l1j.server.server.model.character.skill.CSkillId.원거리대미지5;
import static l1j.server.server.model.character.skill.CSkillId.위즈3;
import static l1j.server.server.model.character.skill.CSkillId.인트3;
import static l1j.server.server.model.character.skill.CSkillId.정령내성8;
import static l1j.server.server.model.character.skill.CSkillId.정령적중5;
import static l1j.server.server.model.character.skill.CSkillId.정상의가호;
import static l1j.server.server.model.character.skill.CSkillId.천하장사버프;
import static l1j.server.server.model.character.skill.CSkillId.카배마스터;
import static l1j.server.server.model.character.skill.CSkillId.콘3;
import static l1j.server.server.model.character.skill.CSkillId.킬1;
import static l1j.server.server.model.character.skill.CSkillId.킬2;
import static l1j.server.server.model.character.skill.CSkillId.킬3;
import static l1j.server.server.model.character.skill.CSkillId.킬4;
import static l1j.server.server.model.character.skill.CSkillId.킬5;
import static l1j.server.server.model.character.skill.CSkillId.포스스턴;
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

import gnu.trove.list.array.TIntArrayList;
import gnu.trove.map.hash.TIntIntHashMap;
import gnu.trove.set.hash.TIntHashSet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.function.IntPredicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.SkillEffectContainer.ActiveSnapshot;
import l1j.server.server.storage.CacheD;

public class CharBuffTable {

	private CharBuffTable() { }

	private static final Logger _log = Logger.getLogger(CharBuffTable.class.getName());

	public static final int[] buffSkill = { 2, 67,
			3, 151, 168,
			43, 54, 1000, 1001, STATUS_ELFBRAVE,
			52, 101, 150,
			26, 42, 109, 110,
			114, 115, 117,
			148, 155, 163,
			149, 156, 166,
			1002,
			STATUS_CHAT_PROHIBITED,
			4914, 천하장사버프,
			POLY_RING_MASTER, 8135, 8136, 8137,

			SIDE_OF_ME_BLESSING, RE_START_BLESSING, NEW_START_BLESSING, LIFE_BLESSING, 혈맹버프AC, 혈맹버프마방, 혈맹버프PVP추가, 혈맹버프PVP감소, 혈맹버프HP증가, 혈맹버프올내성, 혈맹버프올적중, 혈맹버프올스텟, 혈맹버프회복,

			DECREASE_WEIGHT, REDUCE_WEIGHT, DECAY_POTION, SILENCE, VENOM_RESIST, WEAKNESS, DISEASE,
			IllUSION_LICH, IllUSION_DIAMONDGOLEM, BURNING_SPIRIT, DRESS_EVASION, 비욘드, 무인혈맹,
			BERSERKERS, NATURES_TOUCH, WIND_SHACKLE, CYCLONE,
			ERASE_MAGIC, ADDITIONAL_FIRE, ELEMENTAL_FIRE, QUAKE, BLOW_ATTACK,
			STRIKER_GALE, SOUL_OF_FLAME, POLLUTE_WATER,
			CONCENTRATION, INSIGHT, PANIC, COUNTER_MIRROR,
			MORTAL_BODY, HORROR_OF_DEATH, FEAR, 램페이지, 래스트, 맥시멈, 에볼루션, 버서크대기, 포스스턴, 레이징포스, 네메시스, 세인트, 가드피어, 가드피어호러, SOLID_CARRIAGE, PRIDE, 리덕션베테랑, 에테리얼, 어드밴스,
			PATIENCE, GUARD_BREAK, DRAGON_SKIN, 엠파이어오버로드, SHINING_ARMOR, MAJESTY, GIGANTIC, 카배마스터, 게일샷, hp300, mp300, ac5, mr15, 경험치10, 모든속성저항20, 힘3, 덱3, 콘3,
			위즈3, 인트3, pvp대미지7, pvp감소7, 근거리대미지5, 원거리대미지5, sp5, 마법적중5, 기술내성8, 정령내성8, 용언내성3, 공포내성3, 모든내성3, 정령적중5, 용언적중5, 공포적중5, 기술적중5, 모든적중3, 경험치보너스20, 대미지감소5, 킬1, 킬2, 킬3, 킬4, 킬5, 엘리멘탈대기,
			ANTA_BUFF, FAFU_BUFF, RIND_BUFF,

			RESIST_MAGIC, CLEAR_MIND, ELEMENTAL_PROTECTION,

			EXP_POTION, EXP_BUFF,
			STATUS_BLUE_POTION2, STATUS_FRUIT,
			STATUS_CASHSCROLL, STATUS_CASHSCROLL2, STATUS_CASHSCROLL3, STATUS_CASHSCROLL4, STATUS_CASHSCROLL5, STATUS_CASHSCROLL6, STATUS_DRAGON_PEARL,

			COOKING_1_0_N, COOKING_1_0_S, COOKING_1_1_N, COOKING_1_1_S,
			COOKING_1_2_N, COOKING_1_2_S, COOKING_1_3_N, COOKING_1_3_S,
			COOKING_1_4_N, COOKING_1_4_S, COOKING_1_5_N, COOKING_1_5_S,
			COOKING_1_6_N, COOKING_1_6_S, COOKING_1_7_N, COOKING_1_7_S,

			COOKING_1_8_N, COOKING_1_8_S, COOKING_1_9_N, COOKING_1_9_S,
			COOKING_1_10_N, COOKING_1_10_S, COOKING_1_11_N, COOKING_1_11_S,
			COOKING_1_12_N, COOKING_1_12_S, COOKING_1_13_N, COOKING_1_13_S,
			COOKING_1_14_N, COOKING_1_14_S, COOKING_1_15_N, COOKING_1_15_S,

			COOKING_1_16_N, COOKING_1_16_S, COOKING_1_17_N, COOKING_1_17_S,
			COOKING_1_18_N, COOKING_1_18_S, COOKING_1_19_N, COOKING_1_19_S,
			COOKING_1_20_N, COOKING_1_20_S, COOKING_1_21_N, COOKING_1_21_S,
			COOKING_1_22_N, COOKING_1_22_S, COOKING_1_23_N, COOKING_1_23_S,
			메티스축복주문서, 메티스정성스프, 메티스정성요리,

			COMA_A, COMA_B, SetBuff, 나루토감사캔디,
			COOK_STR, COOK_DEX, COOK_INT, COOK_GROW,
			COOK_DEX_1, COOK_GROW_1, COOK_STR_1, COOK_INT_1, COOK_STR_12,

			레벨업보너스,

			EMERALD_NO, EMERALD_YES, DRAGON_TOPAZ, DRAGON_PUPLE, 정상의가호,
			ANTA_MAAN, FAFU_MAAN, VALA_MAAN, LIND_MAAN, BIRTH_MAAN, SHAPE_MAAN, LIFE_MAAN,
			FEATHER_BUFF_A, FEATHER_BUFF_B, FEATHER_BUFF_C, FEATHER_BUFF_D,
			WITCH_MANA_POTION, BUYER_COOLTIME,
			FOCUS_WAVE, HURRICANE, SAND_STORM,
			USER_WANTED, USER_WANTED1,
			BUFF_특별한성장축복, BUFF_특별한방어축복, BUFF_특별한공격축복,
			FREEZEENG_ARMOR, ENCHANT_ACURUCY, TOGO_BUFF
	};

    private static final int[] EMPTY_SNAPSHOT = new int[0];
    private static final TIntIntHashMap SAVE_ORDER = new TIntIntHashMap(buffSkill.length);
    private static final int[] NEXT = new int[buffSkill.length];
    static {
        for (int i = buffSkill.length - 1; i >= 0; i--) NEXT[i] = SAVE_ORDER.put(buffSkill[i], i + 1);
    }
    private static final IntPredicate SAVED = SAVE_ORDER::containsKey;

    private static final class SaveSlots {
        final int[] seconds = new int[buffSkill.length];
        final long[] present = new long[(buffSkill.length + 63) >>> 6];
    }
    private static final ThreadLocal<SaveSlots> SAVE_SLOTS = ThreadLocal.withInitial(SaveSlots::new);

    static int[] GetInfectedSkillsToDBSave(User pc) {
        return orderBuffRows(pc.snapshotSkillEffects(SAVED, SHAPE_CHANGE, POLY_RING_MASTER));
    }

    static int[] orderBuffRows(ActiveSnapshot active) {
        if (active.effects().length == 0) return EMPTY_SNAPSHOT;
        if (Thread.currentThread().isVirtual()) return orderBySorting(active);
        final var slots = SAVE_SLOTS.get();
        Arrays.fill(slots.present, 0L);
        int size = 0;
        for (long effect : active.effects()) {
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) {
                final int index = link - 1;
                final int word = index >>> 6;
                final long bit = 1L << index;
                if ((slots.present[word] & bit) != 0) return orderBySorting(active);
                slots.present[word] |= bit;
                slots.seconds[index] = (int) effect;
                size++;
            }
        }
        if (size == 0) return EMPTY_SNAPSHOT;
        final int[] rows = new int[size * 3];
        int position = 0;
        for (int word = 0; word < slots.present.length; word++) {
            for (long bits = slots.present[word]; bits != 0; bits &= bits - 1) {
                final int index = (word << 6) + Long.numberOfTrailingZeros(bits);
                writeRow(rows, position, active, buffSkill[index], slots.seconds[index]);
                position += 3;
            }
        }
        return rows;
    }

    private static int[] orderBySorting(ActiveSnapshot active) {
        int size = 0;
        for (long effect : active.effects())
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) size++;
        final long[] ordered = new long[size];
        int position = 0;
        for (long effect : active.effects()) {
            for (int link = SAVE_ORDER.get((int) (effect >>> 32)); link != 0; link = NEXT[link - 1]) {
                ordered[position++] = ((long) (link - 1) << 32) | Integer.toUnsignedLong((int) effect);
            }
        }
        Arrays.sort(ordered);
        final int[] rows = new int[size * 3];
        for (int i = 0; i < size; i++)
            writeRow(rows, i * 3, active, buffSkill[(int) (ordered[i] >>> 32)], (int) ordered[i]);
        return rows;
    }

    private static void writeRow(int[] rows, int position, ActiveSnapshot active, int id, int seconds) {
        rows[position] = id;
        rows[position + 1] = seconds;
        rows[position + 2] = id == BERSERKERS
                ? (active.supportBerserkers() ? CSkillInfo.BERSERKERS_SUPPORT_VARIANT : 0)
                : (id == SHAPE_CHANGE || id == POLY_RING_MASTER) ? active.spriteId() : 0;
    }

	public static void DeleteBuff(User pc) {
		String sql = "DELETE FROM character_buff WHERE char_obj_id = ?";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql)) {
			pstm.setInt(1, pc.getId());
			pstm.execute();
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "CharBuffTable DeleteBuff error", e);
		}
	}

    public static void SaveBuff(User pc) {
        if (pc == null) return;
        final int charId = pc.getId();
        CacheD.getInstance().submitSessionDbJobOrdered(charId, pc.getCacheDSessionEpoch(), () -> {
            final int[] snapshot = GetInfectedSkillsToDBSave(pc);
            return () -> {
                try (Connection con = DatabaseFactory.getInstance().getConnection()) {
                    con.setAutoCommit(false);
                    try {
                        persistRows(con, charId, snapshot);
                        con.commit();
                    } catch (SQLException | RuntimeException e) {
                        try { con.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                        throw e;
                    }
                } catch (SQLException e) {
                    _log.log(Level.SEVERE, "CharBuffTable SaveBuff error: " + charId, e);
                    throw new IllegalStateException("Character buffs DB save failed: " + charId, e);
                }
            };
        });
    }

    static void persistRows(Connection con, int charId, int[] snapshot) throws SQLException {
        final var stored = new TIntArrayList(snapshot.length);
        try (PreparedStatement select = con.prepareStatement(
                "SELECT skill_id,remaining_time,poly_id FROM character_buff WHERE char_obj_id=? FOR UPDATE")) {
            select.setInt(1, charId);
            try (var rows = select.executeQuery()) {
                while (rows.next()) {
                    final int skill = rows.getInt(1);
                    final int duration = rows.getInt(2);
                    final boolean nullDuration = rows.wasNull();
                    final int sprite = rows.getInt(3);
                    if (nullDuration || rows.wasNull()) {
                        stored.clear();
                        stored.add(Integer.MIN_VALUE);
                        break;
                    }
                    stored.add(skill);
                    stored.add(duration);
                    stored.add(sprite);
                }
            }
        }
        if (sameImage(stored, snapshot)) return;
        if (sameUniqueOrder(stored, snapshot)) {
            try (PreparedStatement update = con.prepareStatement(
                    "UPDATE character_buff SET remaining_time=?,poly_id=? WHERE char_obj_id=? AND skill_id=?")) {
                for (int i = 0; i < snapshot.length; i += 3) {
                    if (stored.getQuick(i + 1) == snapshot[i + 1] && stored.getQuick(i + 2) == snapshot[i + 2]) continue;
                    update.setInt(1, snapshot[i + 1]);
                    update.setInt(2, snapshot[i + 2]);
                    update.setInt(3, charId);
                    update.setInt(4, snapshot[i]);
                    update.addBatch();
                }
                for (int count : update.executeBatch()) {
                    if (count != 1 && count != Statement.SUCCESS_NO_INFO)
                        throw new SQLException("Character buff row changed during save");
                }
            }
            return;
        }

        if (!stored.isEmpty()) {
            try (PreparedStatement delete = con.prepareStatement("DELETE FROM character_buff WHERE char_obj_id=?")) {
                delete.setInt(1, charId);
                delete.executeUpdate();
            }
        }
        if (snapshot.length == 0) return;
        try (PreparedStatement insert = con.prepareStatement(
                "INSERT INTO character_buff (char_obj_id,skill_id,remaining_time,poly_id) VALUES (?,?,?,?)")) {
            for (int i = 0; i < snapshot.length; i += 3) {
                insert.setInt(1, charId);
                insert.setInt(2, snapshot[i]);
                insert.setInt(3, snapshot[i + 1]);
                insert.setInt(4, snapshot[i + 2]);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static boolean sameImage(TIntArrayList stored, int[] snapshot) {
        if (stored.size() != snapshot.length) return false;
        for (int i = 0; i < snapshot.length; i++) if (stored.getQuick(i) != snapshot[i]) return false;
        return true;
    }

    private static boolean sameUniqueOrder(TIntArrayList stored, int[] snapshot) {
        if (stored.size() != snapshot.length) return false;
        final var seen = new TIntHashSet(snapshot.length / 3);
        for (int i = 0; i < snapshot.length; i += 3) {
            if (stored.getQuick(i) != snapshot[i] || !seen.add(snapshot[i])) return false;
        }
        return true;
    }

}
