package l1j.server;

import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.util.Calendar;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.world.instance.inn.InnHelper;
import l1j.server.server.shared.PropertyReader;
import l1j.server.server.shared.arrangement.ArrangeParseeFactory;
import l1j.server.server.shared.arrangement.ArrangeParser;
import l1j.server.server.utils.HexHelper;
import l1j.server.server.utils.IntRange;

public final class Config {
 
	public static boolean USE_ATTENDANCE_SYSTEM;
	public static String 랭킹멘트;
	public static boolean 멘트온오프;
	public static boolean USE_ACTION_TIME_LOGGING;
	public static int 랭킹순위;
	public static int 몹레벨; 
	public static boolean 봉인템삭제;
	
	public static boolean BOSS_DROP_GROUND_ENABLE;
	public static int PARTY_LOOT_ELIGIBILITY;
	public static int PARTY_LOOT_RANGE;
	public static int PARTY_LOOT_MODE;
	public static boolean PARTY_LOOT_ENABLE;
	
	/** 캐릭정보 자동저장 시스템 **/ 
	public static int 혈맹포인트최소;
	public static int 혈맹포인트최대;
	public static int 혈맹버프지속시간;
	public static int 혈맹버프회복;
	public static int 방어구비법서확률;
	public static int AUTOSAVE_INTERVAL;
	public static int AUTOSAVE_INTERVAL_INVENTORY;
	/** 캐릭정보 자동저장 시스템 **/

	public static boolean 인형소환유무;
	public static int 매직실드대기;
	
	//해상전 배 액션
	public static int seadunship;
	public static int seadunshippass;
	
	//로테던전

	public static int 배알림;
	public static int 하이네낚시;
	public static int 네쥬던전초기화;
	public static int 네쥬던전체킹;
	public static int DungeonResetHour;   // [던전초기화 시각 외부화] altsettings: DungeonResetHour
	public static int DungeonResetMinute; // [던전초기화 시각 외부화] altsettings: DungeonResetMinute
	
	public static int 매직실드지속;
	public static int 매직실드확률;
	public static boolean AUTO_GM_SHOP;
	
	public static int 네쥬스턴최소;
	public static int 네쥬스턴최대;
	public static int 데페최소;
	public static int \uC9C0\uAE09\uC728;
	public static int 본브최소;
	public static int 라우풀1;
	public static int 라우풀2;
	public static int 라우풀3;
	public static int 라우풀4;
	public static int 라우풀5;
	public static int 라우풀6;
	public static int 라우풀7;
	public static int 라우풀8;
	public static int 투견최소랜덤데미지;
	public static int 투견최대랜덤데미지;
	public static double 카배회복량;
	public static double 투견공속;
	public static double 버닝샷대미지;
	public static int 버닝샷대기;
	public static int 버닝샷;
	public static int 버닝샷칸;
	public static double 게일디버프;
	public static int 이뮨투함블레이드군주피;
	public static int 이뮨투함블레이드기사피;
	public static int 이뮨투함블레이드요정피;
	public static int 이뮨투함블레이드법사피;
	public static int 이뮨투함블레이드다엘피;
	public static int 이뮨투함블레이드용기사피;
	public static int 이뮨투함블레이드환술피;
	public static int 이뮨투함블레이드전사피;
	
	
	public static double 부여주문서1단;
	public static double 부여주문서2단;
	public static double 부여주문서3단;
	

	public static String clanraidmob;
	public static String clanraidmob2;
	public static String clanraidmob3;
	public static String clanraidmob4;
	public static String clanraidmob5;
	public static String clanraidmobboss;
	public static String mobboss;
	public static int boss1;
	public static int boss2;
	public static int boss3;
	public static int boss4;
	public static int boss5;
	public static int boss6;
	public static int boss7;
	public static int boss8;
	public static int boss9;
	public static int boss10;

	
	public static int 이뮨투함블레이드지속;
	public static int 이뮨투함블레이드대기;
	public static int 이뮨투함블레이드레벨;
	public static int 메디테이션엠피;
	public static int 메디테이션엠피1;
	public static int 매스이뮨대기시간;
	public static int 매스이뮨엠피;
	public static int 매스이뮨마돌;
	public static int 비전대기시간;
	public static int 비전엠피;
	public static double 리버레이션절감;
	public static int 리버레이션대기;
	public static int 리버레이션지속;
	public static String STUN_SKILL_RND_TIME11;
	public static String STUN_SKILL_RND_TIME111;
	public static int 데몰리션대미지;
	public static int 데몰리션대기;
	public static int 데몰리션엠피;
	public static double 데페기본확률;
	public static int 어벤저확률;
	public static int 어벤저대기;
	public static int 어벤저배율;
	public static int 어드밴스레벨;
	public static int 어드밴스대기;
	public static int 쉐도우대기;
	public static int 이터니티대기;
	public static int 이터니티배율; 
	public static int 이터기본;
	public static int 이터양;
	public static int 이터음;
	public static int 쉐도우기본;
	public static int 쉐도우양;
	public static int 쉐도우음;
	public static int 엘븐스트라이크몬스터;
	public static int 엘븐스트라이크대기;
	public static int 엘븐스트라이크기본;
	public static int 엘븐스트라이크양;
	public static int 엘븐스트라이크음;
	public static int 엘븐스트라이크배율;
	
	public static int 할파스근뎀;
	public static int 할파스근명;
	public static int 할파스원뎀;
	public static int 할파스원명;
	public static int 할파스pvp뎀;
	public static int 할파스pvp리덕;
	public static int 할파스맥스피;
	public static int 할파스맥스엠피;
	public static int 할파스스펠;
	public static int 할파스추방;
	public static int 할파스올적중;
	public static int 할파스올레즈;
	public static int 할파스축복효율;
	public static int 할파스추가경험치;
	public static int 할파스마법명중;
	
	public static int 아우라근뎀;
	public static int 아우라근명;
	public static int 아우라원뎀;
	public static int 아우라원명;
	public static int 아우라pvp뎀;
	public static int 아우라pvp리덕;
	public static int 아우라맥스피;
	public static int 아우라맥스엠피;
	public static int 아우라스펠;
	public static int 아우라추방;
	public static int 아우라올적중;
	public static int 아우라올레즈;
	public static int 아우라축복효율;
	public static int 아우라추가경험치;
	public static int 아우라마법명중;
	public static int 드슬근뎀;
	public static int 드슬근명;
	public static int 드슬원뎀;
	public static int 드슬원명;
	public static int 드슬pvp뎀;
	public static int 드슬pvp리덕;
	public static int 드슬맥스피;
	public static int 드슬맥스엠피;
	public static int 드슬스펠;
	public static int 드슬추방;
	public static int 드슬올적중;
	public static int 드슬올레즈;
	public static int 드슬축복효율;
	public static int 드슬추가경험치;
	public static int 드슬마법명중;
	public static int 베히근뎀;
	public static int 베히근명;
	public static int 베히원뎀;
	public static int 베히원명;
	public static int 베히pvp뎀;
	public static int 베히pvp리덕;
	public static int 베히맥스피;
	public static int 베히맥스엠피;
	public static int 베히스펠;
	public static int 베히추방;
	public static int 베히올적중;
	public static int 베히올레즈;
	public static int 베히축복효율;
	public static int 베히추가경험치;
	public static int 베히마법명중;
	
	public static int 이터이차최소;
	public static int 이터이차최대;
	public static int 이터몬스터;
	public static int 쉐도우몬스터;
	public static int 이터제약;
	public static int 쉐도우제약;
	public static int 포텐셜대기시간;
	public static int 버서크시간;
	public static int 버서크대기시간;
	public static int 프라임대기시간;
	public static boolean 낚시이펙트;
	public static boolean 보라채팅1;
	public static boolean 바포시스템;
	public static boolean 혈맹포인트여부;
	public static boolean 혈맹포인트여부2;
	public static boolean 혈맹포인트상점;
	public static boolean 혈맹포인트조회;
	public static String 혈맹포인트맵번호;
	public static int 혈맹포인트카운트;
	public static int 혈맹포인트카운트22;
	public static int 보스한입상자번호;
	public static double 혈맹버프퍼센트;
	public static int 고통최소;
	public static int 고통최대;
	public static int 고통인챈트;
	public static int 고통인챈트트;
	public static int 고통데미지인챈트;
	
	public static int 결심최소;
	public static int 결심최대;
	public static int 결심인챈트;
	public static int 결심인챈트트;
	public static int 결심데미지인챈트;
	
	public static int 환상최소;
	public static int 환상최대;
	public static int 환상인챈트;
	public static int 환상인챈트트;
	public static int 환상데미지인챈트;
	
	public static int 고독최소;
	public static int 고독최대;
	public static int 고독인챈트;
	public static int 고독데미지인챈트;
	
	public static int 수성시간;
	public static int 일반갯수;
	public static int 고급갯수;
	public static int 희귀갯수;
	public static int 영웅갯수;
	public static int 전설갯수;
	public static boolean 영자마크;
	public static int 인형디케이;
	public static int 인형pvp감소;
	public static int 인형올스탯;
	public static int 인형피;
	public static int 인형엠피;
	public static int 인형소울;
	public static int 인형이뮨;
	public static int 인형저지먼트;
	public static boolean 클랜이름;
	public static boolean ALT_FISHEVENT;
	public static boolean 마일리지지급여부;
	public static boolean 공성수배;
	public static int 마일리지값;
	
	public static int 불멸가호아덴;
	public static int 불멸가호아덴1;
	public static int 불멸가호아덴2;
	public static int 불멸가호아덴22;
	public static String 마일리지엔피씨;
	public static int Neige_Count_Pass;
	public static int Neige_Myth_Skill;
	
	public static String STUN_SKILL_RND_TIME;
	/**환술사 생성 불가**/
	public static int cantblack;
	/** 캐릭 생성시 시작 레벨 **/
	public static int Start_Char_Level;
	public static boolean FISH_COMS;
	public static int Fishchance;
	public static boolean 캐릭터시작점;
	public static int Fishchance1;
	public static int 할파스쿨타임;
	public static int 할파스PVP쿨타임;
	public static int 할파스가호;
	public static int 할파스신의;
	public static int 아인하사드인챈트;
	public static int 아인하사드인챈트트;
	public static int 아인하사드인챈트트1;
	public static int 아인데미지인챈트;
	public static int 아인데미지인챈트1;
	public static int 그랑데미지인챈트1;
	public static int 아인최소;
	public static int 아인최대;
	public static int 아인하사드인챈트1;
	public static int 아인최소1;
	public static int 아인최대1;
	
	public static int 그랑카인인챈트;
	public static int 그랑카인인챈트트;
	public static int 그랑카인인챈트트1;
	public static int 그랑최소;
	public static int 그랑최대;
	public static int 에바인챈트;
	public static int 에바최소;
	public static int 에바최대;
	public static int 에바데미지인챈트;
	
	public static int 에바인챈트1;
	
	
	public static int 그랑카인인챈트1;
	public static int 그랑최소1;
	public static int 그랑최대1;
	public static int PER_DODGE;
	public static boolean ItemDrops;
	public static boolean 잠재력활성화 = true;
	public static double 잠재력이뮨;
	public static boolean 잠재력성공;
	public static boolean 잠재력성공1;
	public static boolean 영웅등급멘트;
	public static boolean 전설등급멘트;
	public static int 잠재력없음일반확률;
	public static int 잠재력없음고급확률;
	public static int 잠재력없음희귀확률;
	public static int 잠재력없음영웅확률;
	public static int 잠재력영웅될확률;
	public static int 잠재력영웅영웅확률;
	public static int 잠재력고급될확률;
	public static int 잠재력희귀될확률;
	
	public static int 잠재력희귀희귀확률;
	
	public static int 잠재력영웅확률;
	
	public static int 인형PVP감소수치;
	//TODO 경험치 보호 버프
	public static int Start_Char_Boho;
	
	public static int FISH_TIME1;
	public static int FISH_TIME2;
	public static int FISH_EXP1;
	public static int FISH_EXP2;
	
	
	/** 서버관리 스레드 **/
	public static double STUNHIT_TO_LEVELL;
	public static double STUNHIT_TO_LEVEL11;
	public static double 가드확률;
	public static boolean PRISONTEL;
	public static boolean PRISONTELS;
	private static final Logger _log = Logger.getLogger(Config.class.getName());
	public static boolean IS_CHECKBOX_RULES_USE;
	public static double CHARACTER_MAGICHIT_RATE;
	public static double CHARACTER_MAGICCRI_RATE;

	public static boolean IS_VALIDSHOP;
	public static boolean IS_VALIDITEMID;
	
	/** 로봇시스템 **/
	/** 로봇시스템 **/

	/** 랭킹진입물약 외부화 **/
	public static boolean METICE_CLAN_ATTACK_CUTTER;
	/** 11이상 인챈아이템을 무조건 증발되게할것인가 **/
	public static boolean MASTERENCHANTMESS;
	

	public static int 약점노출;

	
	public static int New_Cha;
	public static int New_Cha1;
	public static int Npc_Location;
	public static int Boss_Location;
	public static int 아덴상점타입;
	public static double 아덴상점엔샵아덴샵설정;
	
	/** 행운의상점 이벤트 **/

	// 룸티스 검은빛 귀걸이 데미지추가 추가확률
	public static int FEATHER_SHOP_NUM; // 깃털 상점 사용갯수제한
	public static int FEATHERTIME; // 깃털지급시간

	// 강화버프(활력,공격,마법,홀드,스턴,방어)시간외부화
	// 강화버프_활력, 강화버프_공격, 강화버프_방어, 강화버프_마법, 강화버프_스턴, 강화버프_홀드
	public static boolean ACCOUNT_N_BUFF;
	public static int LIMIT_N_BUFF;
	public static int TIME_N_BUFF;

	/** NPC 물리데미지/ 마법데미지 **/
	public static int YN_pclevel;
	public static int 수배금액;
	public static int pcnpcmagicdmg;
	public static int SCARELEVEL;
	public static int Characters_CharSlot;

	/** 고대무기류 **/


	public static int Tam_Time;
	
	public static String 맵번호;
	
	public static String BossAreaAttrBossIds;
	public static String ItemListId;

	public static String BossAreaDropBossIds2;
	public static String BossAreaDropBossIds3;
	/** 서버매니저 **/
	public static boolean shutdownCheck = false;
	/** 서버매니저 **/

	/** Debug/release mode */
	public static boolean STANDBY_SERVER = false;
	public static boolean TARGETGFX = false;

	/** Thread pools size */

	/** Server control */
	public static String 수배멘트;
	public static String 수배멘트1;
	public static int 수배번호;
	public static int 수배번호1;
	public static int 수배2단확률;
	public static boolean 수배온오프;
	public static String GAME_SERVER_MENT;
	public static String GAME_SERVER_NAME;
	public static int GAME_SERVER_PORT;
	public static String TIME_ZONE;
	public static boolean AUTO_CREATE_ACCOUNTS;
	public static short MAX_ONLINE_USERS;
	public static boolean CACHE_MAP_FILES;
	public static boolean CHAR_PASSWORD;
	public static int CHAR_PASSWORD_MAXIMUM_FAILCOUNT;

	public static String PRIVATE_SHOP_CHAT;

	public static int PC_RECOGNIZE_RANGE;
	
	public static boolean CHARACTER_CONFIG_IN_SERVER_SIDE;
	public static boolean ALLOW_2PC;
	public static int LEVEL_DOWN_RANGE;

	/** Rate control */
	public static double RATE_XP;
	public static double RATE_XP_CLAUDIA;
	public static double RATE_LAWFUL;
	public static double RATE_KARMA;
	public static double RATE_DROP_ADENA;
	public static double RATE_DROP_ITEMS;
	public static double RATE_WEIGHT_LIMIT;
	public static double RATE_WEIGHT_LIMIT_PET;
	public static double RATE_SHOP_SELLING_PRICE;
	public static double RATE_SHOP_PURCHASING_PRICE;
	public static int CREATE_CHANCE_DIARY;
	public static int CREATE_CHANCE_RECOLLECTION;
	public static int CREATE_CHANCE_MYSTERIOUS;
	public static int CREATE_CHANCE_PROCESSING;
	public static int CREATE_CHANCE_PROCESSING_DIAMOND;
	public static int CREATE_CHANCE_DANTES;
	public static int CREATE_CHANCE_HISTORY_BOOK;
	public static int FEATHER_NUM;
	public static int FEATHER_NUM1;
	public static int FEATHER_NUM2;
	public static int 탐갯수;
//	public static int 탐혈맹갯수;
	//public static int 탐성혈갯수;

	/** 이벤트양말 지급 **/
	//public static boolean 탐지급;
	public static boolean 깃털지급;
	public static int 깃털번호;
	public static int 내성배율;
	/** AltSettings control */
	public static short GLOBAL_CHAT_LEVEL;
	public static short WHISPER_CHAT_LEVEL;
	public static short To_ChatLevel;
	public static int BoardLevel;
	public static byte AUTO_LOOT;
	public static boolean ALT_NONPVP;
	public static boolean ALT_ATKMSG;
	public static boolean CHANGE_TITLE_BY_ONESELF;
	public static int MAX_CLAN_MEMBER;
	public static boolean CLAN_ALLIANCE;
	public static int MAX_PT;
	public static int MAX_CHAT_PT;
	public static boolean SIM_WAR_PENALTY;
	public static String ALT_ITEM_DELETION_TYPE;
	public static int ALT_ITEM_DELETION_TIME;
	public static int ALT_ITEM_DELETION_RANGE;
	public static boolean ALT_GMSHOP;
	public static int ALT_GMSHOP_MIN_ID;
	public static int ALT_GMSHOP_MAX_ID;
	public static boolean ALT_BASETOWN;
	public static int ALT_BASETOWN_MIN_ID;
	public static int ALT_BASETOWN_MAX_ID;
	public static boolean ALT_BEGINNER_BONUS;
	public static int CLAN_COUNT; // 혈맹버프 인원
	public static int Crown_Level;
	public static double 성혈경험치;
	public static int 라던입장레벨;
	public static double 마법사마법대미지; // 마법사추타

	/** 새로추가 **/
	public static int 경험치지급단;
	public static int 키링크;
	public static String ChangeItemList1;
	public static String ChangeItemList2;
	public static String ChangeItemList3;
	public static String ChangeItemList4;
	public static String ChangeItemList5;
	public static String ChangeItemList6;
	public static String ChangeItemList7;
	public static String ChangeItemList8;
	public static String ChangeItemList9;
	public static String ChangeItemList10;
	public static String ChangeItemList11;
	public static String ChangeItemList12;
	public static String ChangeItemList13;
	public static String ChangeItemList14;
	public static String ChangeItemList15;
	public static String ChangeItemList16;
	public static String ChangeItemList17;
	public static String ChangeItemList18;
	public static String ChangeItemList19;
	public static String ChangeItemList20;
	/** 기운류 아이템 세부화 **/
	public static int 신규혈맹보호레벨;
	public static int 신규혈맹클랜;
	public static int 신규혈맹엠블런;
	public static String 신규혈맹이름;
	public static boolean SysMsg;
	public static boolean SysMsg1;
	public static boolean POLY_EVENT1;
	public static boolean POLY_EVENT;
	public static int 선포레벨; // 선포레벨
	public static int 혈맹접속인원; // 혈맹접속인원
	public static boolean Arden = false;// 아덴상점 점검 유무
	public static int ALT_WAR_TIME;
	public static int ALT_WAR_TIME_UNIT;
	public static int ALT_WAR_INTERVAL;
	public static int ALT_WAR_INTERVAL_UNIT;
	public static boolean SPAWN_HOME_POINT;
	public static int SPAWN_HOME_POINT_RANGE;
	public static int SPAWN_HOME_POINT_COUNT;
	public static int SPAWN_HOME_POINT_DELAY;
	public static int HOUSE_TAX_INTERVAL;
	public static int MAX_DOLL_COUNT;
	public static int MAX_NPC_ITEM;
	public static int MAX_PERSONAL_WAREHOUSE_ITEM;
	public static int MAX_CLAN_WAREHOUSE_ITEM;
	public static boolean DELETE_CHARACTER_AFTER_7DAYS;
	public static int GMCODE;
	public static int SUB_GMCODE;
	public static int NEW_PLAYER;
	public static int PC_SHOP; 
	public static boolean Use_Show_Announcecycle; // 추가
	public static int Show_Announcecycle_Time; // 추가

	//카드 
	public static int hero_cost;
	public static int legend_cost;
	public static int myth_cost;
	public static int legend_per;
	public static int myth_per;
	public static int sole_per;
	
	public static int legend_per_potion;
	public static int myth_per_potion;
	public static int sole_per_potion;
	//합성 제한
	
	public static int myth_possible;
	public static int sole_possible;
	
	/** CharSettings control */
	public static double MAGIC_REDUCTION_RATION;
	
	public static volatile int LIMITLEVEL;
	
	/*
	 * public static int MAX_LEVEL; public static int MAX_LEVEL_EXP = -1;
	 */
	public static int ACLEVEL;
	
	public static int LV50_EXP;
	public static int LV51_EXP;
	public static int LV52_EXP;
	public static int LV53_EXP;
	public static int LV54_EXP;
	public static int LV55_EXP;
	public static int LV56_EXP;
	public static int LV57_EXP;
	public static int LV58_EXP;
	public static int LV59_EXP;
	public static int LV60_EXP;
	public static int LV61_EXP;
	public static int LV62_EXP;
	public static int LV63_EXP;
	public static int LV64_EXP;
	public static int LV65_EXP;
	public static int LV66_EXP;
	public static int LV67_EXP;
	public static int LV68_EXP;
	public static int LV69_EXP;
	public static int LV70_EXP;
	public static int LV71_EXP;
	public static int LV72_EXP;
	public static int LV73_EXP;
	public static int LV74_EXP;
	public static int LV75_EXP;
	public static int LV76_EXP;
	public static int LV77_EXP;
	public static int LV78_EXP;
	public static int LV79_EXP;
	public static int LV80_EXP;
	public static int LV81_EXP;
	public static int LV82_EXP;
	public static int LV83_EXP;
	public static int LV84_EXP;
	public static int LV85_EXP;
	public static int LV86_EXP;
	public static int LV87_EXP;
	public static int LV88_EXP;
	public static int LV89_EXP;
	public static int LV90_EXP;
	public static int LV91_EXP;
	public static int LV92_EXP;
	public static int LV93_EXP;
	public static int LV94_EXP;
	public static int LV95_EXP;
	public static int LV96_EXP;
	public static int LV97_EXP;
	public static int LV98_EXP;
	public static int LV99_EXP;
	public static int 영웅유물;
	/** ServerCodes.properties 설정 **/ // TODO
	public static boolean IS_PARTY_EXP;
	public static double ADD_PARTY_EXP;
	public static int Tax_Rate;
	public static int Tax_RateMin;
	public static int Tax_RateMax;
	public static int Lineage_Buff;
	public static int ExpPo;
	public static int ExpPo1;
	public static int ExpPo2;
	
	// TODO Magic.properties
	public static long SPELL_NETWORK_TOLERANCE;
	
	public static boolean WALK_POSITION_CHECK;
	public static long WALK_NETWORK_TOLERANCE;
	public static int WALK_DELAY_OVER_PENDING;
	
	//TODO 새로운 스킬 공식 변경
	
	public static double WIND_SHACKLET;
	public static double 아머기본;
	public static double 아머곱연산확률;
	public static double FEAR_T; 
	public static double HORROR_OF_DEATHT;
	public static double CONFUSION_PHANTASMT;
	 public static double ngstunpoint;
	 public static double ngmgpoint;
	 public static int ngsdefault;
	 public static int nggdefault;
	 public static int ngslvpoint;
	 public static double ngmtunpoint;
	 public static int ngmdefault;
	 public static int ngmlvpoint;
	public static double BONE_BREAK;
	public static int DISINT_CHAOTIC_WEIGHT;
	public static int DISINT_LAWFUL_WEIGHT;
	public static int TurnChant80UP;
	public static int TurnChant75UP;
	public static int TurnChant65UP;
	public static int TurnChant64UP;
	
	public static double Counter;
	

	/** 특수 인챈트 시스템 **/

	/**
	 * 서포터 명령어 설정
	 */
	public static int SEASON_REWARD_LEVEL;          // 보상 수령 가능 레벨
	public static int SEASON_REWARD_EFFECT;         // 수령 시 출력될 이펙트 번호
	
	public static int STARTER_REWARD_LEVEL;         // 보급품상자 시작 레벨
	
	/** 특수 인챈트 시스템 **/

	/** Configuration files */
	public static final String SERVER_CONFIG_FILE = "./config/server.properties";
	public static final String RATES_CONFIG_FILE = "./config/rates.properties";
	public static final String ALT_SETTINGS_FILE = "./config/altsettings.properties";
	public static final String CHAR_SETTINGS_CONFIG_FILE = "./config/charsettings.properties";
	public static final String ServerCodes_SETTINGS_CONFIG_FILE = "./config/ServerCodes.properties";
	public static final String Magic_SETTINGS_CONFIG_FILE = "./config/Magic.properties";
	/** 특수 인챈트 시스템 **/
	public static final String MAGIC_ENCHANT_SETTINGS_CONFIG_FILE = "./config/magicenchant.properties";
	public static final String DOLL_SETTINGS_CONFIG_FILE = "./config/Dollenchant.properties";
	
	/** 그 외의 설정 */

	// NPC로부터 들이마실 수 있는 MP한계
	public static final int MANA_DRAIN_LIMIT_PER_NPC = 40;


	public static double CRAFT_INCREASE_PROB_BYMILLION;

	public static int CRAFT_TRANSMIT_SAFELINE;
	public static int CRAFT_FLAGMENTATION_SIZE;
	public static int[] ALCHEMY_VERSION_HASH;
	public static int ALCHEMY_HYPERSUCCESS_PROB_BYMILLION;
	public static int ALCHEMY_NOTIFY_LEVEL;
	public static int[] CRAFT_VERSION_HASH;

	//
	public static void loadCraftConfig() {
		PropertyReader reader = new PropertyReader("./config/mj_craftinfo.properties");
		CRAFT_INCREASE_PROB_BYMILLION = reader.readDouble("CraftIncreaseProbByMillionPercent", "1.00");
		CRAFT_VERSION_HASH = HexHelper.parseHexStringToInt32Array(
				reader.readString("CraftVersionHashVal", "C4 C3 E9 D0 DC 18 04 24 DB A5 CD AD E0 0D 31 27 4C EE 48 28"),
				" ");
		CRAFT_TRANSMIT_SAFELINE = reader.readInt("CraftTransmitSafeLine", "500");
		CRAFT_FLAGMENTATION_SIZE = reader.readInt("CraftFlagmentationSize", "20");

		ALCHEMY_VERSION_HASH = HexHelper.parseHexStringToInt32Array(reader.readString("AlchemyVersionHashVal",
				"C4 C3 E9 D0 DC 18 04 24 DB A5 CD AD E0 0D 31 27 4C EE 48 28"), " ");

		ALCHEMY_HYPERSUCCESS_PROB_BYMILLION = reader.readInt("AlchemyHyperSuccessProbability_by_million", "100000");

		ALCHEMY_NOTIFY_LEVEL = reader.readInt("AlchemyNotifyLevel", "4");
		reader.dispose();
	}

	private static Properties loadProperties(String path) throws IOException {
		Properties settings = new Properties();
		try (InputStream input = new FileInputStream(path)) {
			settings.load(input);
		}
		return settings;
	}

	public static void load() {
		// TODO server.properties 셋팅
		try {
			loadCraftConfig();

			Properties serverSettings = loadProperties(SERVER_CONFIG_FILE);

			/** 캐릭정보 자동저장 시스템 **/
			AUTOSAVE_INTERVAL = Integer.parseInt(serverSettings.getProperty("AutosaveInterval", "1200"), 10);

			\u0041\u0055\u0054\u004F\u0053\u0041\u0056\u0045\u005F\u0049\u004E\u0054\u0045\u0052\u0056\u0041\u004C\u005F\u0049\u004E\u0056\u0045\u004E\u0054\u004F\u0052Y = Integer
					.parseInt(serverSettings.getProperty("AutosaveIntervalOfInventory", "300"), 10);
			/** 캐릭정보 자동저장 시스템 **/

			
			TARGETGFX = Boolean.parseBoolean(serverSettings.getProperty("Targetgfx", "true"));
			STANDBY_SERVER = Boolean.parseBoolean(serverSettings.getProperty("StandbyServer", "true"));
			GAME_SERVER_MENT = new String(serverSettings.getProperty("GAMESERVERMENT", "서버").getBytes("ISO-8859-1"),
					"euc-kr");
			GAME_SERVER_NAME = new String(serverSettings.getProperty("GameServerName", "서버").getBytes("ISO-8859-1"),
					"euc-kr");
			GAME_SERVER_PORT = Integer.parseInt(serverSettings.getProperty("GameserverPort", "2000"));
			TIME_ZONE = serverSettings.getProperty("TimeZone", "JST");
			AUTO_CREATE_ACCOUNTS = Boolean.parseBoolean(serverSettings.getProperty("AutoCreateAccounts", "true"));
			MAX_ONLINE_USERS = Short.parseShort(serverSettings.getProperty("MaximumOnlineUsers", "30"));
			CACHE_MAP_FILES = Boolean.parseBoolean(serverSettings.getProperty("CacheMapFiles", "false"));
			PC_RECOGNIZE_RANGE = Integer.parseInt(serverSettings.getProperty("PcRecognizeRange", "20"));
			PRIVATE_SHOP_CHAT = new String(serverSettings.getProperty("PrivateShopChat").getBytes("ISO-8859-1"),
					"MS949");
			CHAR_PASSWORD = Boolean.parseBoolean(serverSettings.getProperty("CharPassword", "true"));
			CHAR_PASSWORD_MAXIMUM_FAILCOUNT = Integer.parseInt(serverSettings.getProperty("CharPasswordMaximumFailureCount", "5"));
			CHARACTER_CONFIG_IN_SERVER_SIDE = Boolean
					.parseBoolean(serverSettings.getProperty("CharacterConfigInServerSide", "true"));
			ALLOW_2PC = Boolean.parseBoolean(serverSettings.getProperty("Allow2PC", "true"));
			LEVEL_DOWN_RANGE = Integer.parseInt(serverSettings.getProperty("LevelDownRange", "0"));

			USE_ATTENDANCE_SYSTEM = Boolean.parseBoolean(serverSettings.getProperty("UseAttendanceSystem", "false"));
			
			
		} catch (Exception e) {
			e.printStackTrace();
			throw new Error("Failed to Load " + SERVER_CONFIG_FILE + " File.");
		}

		// TODO rate.properties 셋팅
		try {
			Properties rateSettings = new Properties();
			try (FileReader reader = new FileReader(RATES_CONFIG_FILE)) {
				rateSettings.load(reader);
			}
			Show_Announcecycle_Time = Integer.parseInt(rateSettings.getProperty("Show_Announcecycle_Time", "10"));
			Use_Show_Announcecycle = Boolean.parseBoolean(rateSettings.getProperty("Use_Show_Announcecycle", "false"));

			RATE_XP = Double.parseDouble(rateSettings.getProperty("RateXp", "1.0"));
			RATE_XP_CLAUDIA = Double.parseDouble(rateSettings.getProperty("RateXpClaudia", "1.0"));
			성혈경험치 = Double.parseDouble(rateSettings.getProperty("BloodBonus", "1.0"));
			RATE_LAWFUL = Double.parseDouble(rateSettings.getProperty("RateLawful", "1.0"));
			RATE_KARMA = Double.parseDouble(rateSettings.getProperty("RateKarma", "1.0"));
			RATE_DROP_ADENA = Double.parseDouble(rateSettings.getProperty("RateDropAdena", "1.0"));
			
			RATE_DROP_ITEMS = Double.parseDouble(rateSettings.getProperty("RateDropItems", "1.0"));
			RATE_WEIGHT_LIMIT = Double.parseDouble(rateSettings.getProperty("RateWeightLimit", "1"));
			RATE_WEIGHT_LIMIT_PET = Double.parseDouble(rateSettings.getProperty("RateWeightLimitforPet", "1"));
			RATE_SHOP_SELLING_PRICE = Double.parseDouble(rateSettings.getProperty("RateShopSellingPrice", "1.0"));
			RATE_SHOP_PURCHASING_PRICE = Double.parseDouble(rateSettings.getProperty("RateShopPurchasingPrice", "1.0"));
			CREATE_CHANCE_DIARY = Integer.parseInt(rateSettings.getProperty("CreateChanceDiary", "33"));
			CREATE_CHANCE_RECOLLECTION = Integer.parseInt(rateSettings.getProperty("CreateChanceRecollection", "90"));
			CREATE_CHANCE_MYSTERIOUS = Integer.parseInt(rateSettings.getProperty("CreateChanceMysterious", "90"));
			CREATE_CHANCE_PROCESSING = Integer.parseInt(rateSettings.getProperty("CreateChanceProcessing", "90"));
			CREATE_CHANCE_PROCESSING_DIAMOND = Integer
					.parseInt(rateSettings.getProperty("CreateChanceProcessingDiamond", "90"));
			CREATE_CHANCE_DANTES = Integer.parseInt(rateSettings.getProperty("CreateChanceDantes", "90"));
			CREATE_CHANCE_HISTORY_BOOK = Integer.parseInt(rateSettings.getProperty("CreateChanceHistoryBook", "10"));
			FEATHER_NUM = Integer.parseInt(rateSettings.getProperty("FeatherNum", "6"));
			FEATHER_NUM1 = Integer.parseInt(rateSettings.getProperty("FeatherNum1", "2"));
			FEATHER_NUM2 = Integer.parseInt(rateSettings.getProperty("FeatherNum2", "3"));

			FEATHERTIME = Integer.parseInt(rateSettings.getProperty("featherTime", "15"));
			Tam_Time = Integer.parseInt(rateSettings.getProperty("TamTime", "15"));
			PRISONTEL = Boolean.parseBoolean(rateSettings.getProperty("Prisontels", "true"));
		      PRISONTELS = Boolean.parseBoolean(rateSettings.getProperty("Prisontelsa", "true"));
			탐갯수 = Integer.parseInt(rateSettings.getProperty("TamNum", "6"));
		//	탐혈맹갯수 = Integer.parseInt(rateSettings.getProperty("TamNum1", "6"));
		//	탐성혈갯수 = Integer.parseInt(rateSettings.getProperty("TamNum2", "6"));
		//	탐지급 = Boolean.parseBoolean(rateSettings.getProperty("Tamonoff", "false"));
			깃털지급 = Boolean.parseBoolean(rateSettings.getProperty("Featheronoff", "false"));
			깃털번호 = Integer.parseInt(rateSettings.getProperty("Featheritem", "1"));
			
			
			// TODO 경험치 세부화

		} catch (Exception e) {
			e.printStackTrace();
			throw new Error("Failed to Load " + RATES_CONFIG_FILE + " File.");
		}

		// TODO altsettings.properties 셋팅
		try {
			Properties altSettings = loadProperties(ALT_SETTINGS_FILE);
			ChangeItemList1 = altSettings.getProperty("ChangeItem1", "");
			ChangeItemList2 = altSettings.getProperty("ChangeItem2", "");
			ChangeItemList3 = altSettings.getProperty("ChangeItem3", "");
			ChangeItemList4 = altSettings.getProperty("ChangeItem4", "");
			ChangeItemList5 = altSettings.getProperty("ChangeItem5", "");
			ChangeItemList6 = altSettings.getProperty("ChangeItem6", "");
			ChangeItemList7 = altSettings.getProperty("ChangeItem7", "");
			ChangeItemList8 = altSettings.getProperty("ChangeItem8", "");
			ChangeItemList9 = altSettings.getProperty("ChangeItem9", "");
			ChangeItemList10 = altSettings.getProperty("ChangeItem10", "");

			ChangeItemList11 = altSettings.getProperty("ChangeItem11", "");
			ChangeItemList12 = altSettings.getProperty("ChangeItem12", "");
			ChangeItemList13 = altSettings.getProperty("ChangeItem13", "");
			ChangeItemList14 = altSettings.getProperty("ChangeItem14", "");
			ChangeItemList15 = altSettings.getProperty("ChangeItem15", "");
			ChangeItemList16 = altSettings.getProperty("ChangeItem16", "");
			ChangeItemList17 = altSettings.getProperty("ChangeItem17", "");
			ChangeItemList18 = altSettings.getProperty("ChangeItem18", "");
			ChangeItemList19 = altSettings.getProperty("ChangeItem19", "");
			ChangeItemList20 = altSettings.getProperty("ChangeItem20", "");
			
			AUTO_GM_SHOP = Boolean.parseBoolean(altSettings.getProperty("AutoGMShop", "false"));

			SysMsg = Boolean.parseBoolean(altSettings.getProperty("Sys_Msg", "false"));
			SysMsg1 = Boolean.parseBoolean(altSettings.getProperty("Sys_Msg1", "false"));
			METICE_CLAN_ATTACK_CUTTER = Boolean
					.parseBoolean(altSettings.getProperty("MeticeClanAttackCutter", "false"));
			BossAreaAttrBossIds = altSettings.getProperty("BossAreaAttrBossIds", "");
			ItemListId = altSettings.getProperty("Item_Listid", "");
			맵번호 = altSettings.getProperty("Mapnum", "");
			
			ItemDrops = Boolean.parseBoolean(altSettings.getProperty("ItemDrop", "false"));
			
			BOSS_DROP_GROUND_ENABLE = Boolean.parseBoolean(altSettings.getProperty("BossDropGroundEnable", "true"));
			PARTY_LOOT_ELIGIBILITY = Integer.parseInt(altSettings.getProperty("PartyLootEligibility", "0"));
			PARTY_LOOT_RANGE = Integer.parseInt(altSettings.getProperty("PartyLootRange", "14"));
			PARTY_LOOT_MODE = Integer.parseInt(altSettings.getProperty("PartyLootMode", "1"));
			PARTY_LOOT_ENABLE = Boolean.parseBoolean(altSettings.getProperty("PartyLootEnable", "true"));
			
			랭킹순위 = Integer.parseInt(altSettings.getProperty("RK", "8"));
			BossAreaDropBossIds3 = altSettings.getProperty("BoxList", "");
			BossAreaDropBossIds2 = altSettings.getProperty("BoxItemList", "");
			InnHelper.USAGECOUNT = Integer.parseInt(altSettings.getProperty("InnMaximumCount", "20"));
			

			USE_ACTION_TIME_LOGGING = Boolean.parseBoolean(altSettings.getProperty("UseActionTimeLogging", "false"));
			Neige_Count_Pass = Short.parseShort(altSettings.getProperty("NegieCount", "1"));
			Neige_Myth_Skill = Short.parseShort(altSettings.getProperty("NegieMyth", "1"));
			Start_Char_Level = Short.parseShort(altSettings.getProperty("StartCharLevel", "1"));
			cantblack = Short.parseShort(altSettings.getProperty("cantblack", "1"));
			GLOBAL_CHAT_LEVEL = Short.parseShort(altSettings.getProperty("GlobalChatLevel", "30"));
			WHISPER_CHAT_LEVEL = Short.parseShort(altSettings.getProperty("WhisperChatLevel", "7"));
			To_ChatLevel = Short.parseShort(altSettings.getProperty("ToChatLevel", "1"));
			BoardLevel = Integer.parseInt(altSettings.getProperty("BoardLevel", "70"));
			
			AUTO_LOOT = Byte.parseByte(altSettings.getProperty("AutoLoot", "2"));
			
			CLAN_COUNT = Integer.parseInt(altSettings.getProperty("Clancount", "5"));
			혈맹버프퍼센트 = Double.parseDouble(altSettings.getProperty("Clanexp", "5"));
			Crown_Level = Integer.parseInt(altSettings.getProperty("CrownLevel", "1"));
			ALT_NONPVP = Boolean.parseBoolean(altSettings.getProperty("NonPvP", "true"));
			ALT_ATKMSG = Boolean.parseBoolean(altSettings.getProperty("AttackMessageOn", "true"));
			CHANGE_TITLE_BY_ONESELF = Boolean.parseBoolean(altSettings.getProperty("ChangeTitleByOneself", "false"));
			MAX_CLAN_MEMBER = Integer.parseInt(altSettings.getProperty("MaxClanMember", "0"));
			CLAN_ALLIANCE = Boolean.parseBoolean(altSettings.getProperty("ClanAlliance", "true"));
			MAX_PT = Integer.parseInt(altSettings.getProperty("MaxPT", "8"));
			MAX_CHAT_PT = Integer.parseInt(altSettings.getProperty("MaxChatPT", "8"));
			SIM_WAR_PENALTY = Boolean.parseBoolean(altSettings.getProperty("SimWarPenalty", "true"));
			ALT_ITEM_DELETION_TYPE = altSettings.getProperty("ItemDeletionType", "auto");
			ALT_ITEM_DELETION_TIME = Integer.parseInt(altSettings.getProperty("ItemDeletionTime", "10"));
			ALT_ITEM_DELETION_RANGE = Integer.parseInt(altSettings.getProperty("ItemDeletionRange", "5"));
			ALT_GMSHOP = Boolean.parseBoolean(altSettings.getProperty("GMshop", "false"));
			ALT_GMSHOP_MIN_ID = Integer.parseInt(altSettings.getProperty("GMshopMinID", "0xffffffff"));
			ALT_GMSHOP_MAX_ID = Integer.parseInt(altSettings.getProperty("GMshopMaxID", "0xffffffff"));
			ALT_BASETOWN = Boolean.parseBoolean(altSettings.getProperty("BaseTown", "false"));
			ALT_BASETOWN_MIN_ID = Integer.parseInt(altSettings.getProperty("BaseTownMinID", "0xffffffff"));
			ALT_BASETOWN_MAX_ID = Integer.parseInt(altSettings.getProperty("BaseTownMaxID", "0xffffffff"));
			ALT_BEGINNER_BONUS = Boolean.parseBoolean(altSettings.getProperty("BeginnerEvent", "false"));
			라던입장레벨 = Integer.parseInt(altSettings.getProperty("LarvaLevel", "70"));
			마법사마법대미지 = Double.parseDouble(altSettings.getProperty("Wizdmg", "1.0"));
			신규혈맹보호레벨 = Integer.parseInt(altSettings.getProperty("NewClanLevel", "50"));
			신규혈맹클랜 = Integer.parseInt(altSettings.getProperty("NewClanid", "1"));
			신규혈맹엠블런 = Integer.parseInt(altSettings.getProperty("NewClanEMB", "1"));
			신규혈맹이름 = altSettings.getProperty("NewClanName", "중립");
			FISH_COMS = Boolean.parseBoolean(altSettings.getProperty("FishSys", "false"));
			
			\uC9C0\uAE09\uC728 =  Integer.parseInt(altSettings.getProperty("\u0067\u0069\u0076\u0065\u0031", "900075"));

			boss1 = Integer.parseInt(altSettings.getProperty("boss1", "1"));
			boss2 = Integer.parseInt(altSettings.getProperty("boss2", "1"));
			boss3 = Integer.parseInt(altSettings.getProperty("boss3", "1"));
			boss4 = Integer.parseInt(altSettings.getProperty("boss4", "1"));
			boss5 = Integer.parseInt(altSettings.getProperty("boss5", "1"));
			boss6 = Integer.parseInt(altSettings.getProperty("boss6", "1"));
			boss7 = Integer.parseInt(altSettings.getProperty("boss7", "1"));
			boss8 = Integer.parseInt(altSettings.getProperty("boss8", "1"));
			boss9 = Integer.parseInt(altSettings.getProperty("boss9", "1"));
			boss10 = Integer.parseInt(altSettings.getProperty("boss10", "1"));
			
			hero_cost = Integer.parseInt(altSettings.getProperty("hero_cost", "1"));
			legend_cost = Integer.parseInt(altSettings.getProperty("legend_cost", "1"));
			myth_cost = Integer.parseInt(altSettings.getProperty("myth_cost", "1"));
			legend_per = Integer.parseInt(altSettings.getProperty("legend_per", "1"));
			myth_per = Integer.parseInt(altSettings.getProperty("myth_per", "1"));
			sole_per =  Integer.parseInt(altSettings.getProperty("sole_per", "1"));
			
			legend_per_potion = Integer.parseInt(altSettings.getProperty("legend_per_potion", "1"));
			myth_per_potion = Integer.parseInt(altSettings.getProperty("myth_per_potion", "1"));
			sole_per_potion =  Integer.parseInt(altSettings.getProperty("sole_per_potion", "1"));
			
			myth_possible = Integer.parseInt(altSettings.getProperty("myth_possible", "1"));
			sole_possible = Integer.parseInt(altSettings.getProperty("sole_possible", "1"));
			
			
			clanraidmob = altSettings.getProperty("clanraidmob", "");
			clanraidmob2 = altSettings.getProperty("clanraidmob2", "");
			clanraidmob3 = altSettings.getProperty("clanraidmob3", "");
			clanraidmob4 = altSettings.getProperty("clanraidmob4", "");
			clanraidmob5 = altSettings.getProperty("clanraidmob5", "");
			clanraidmobboss = altSettings.getProperty("clanraidmobboss", "");
			mobboss = altSettings.getProperty("clanraidmobboss", "");
			
			Fishchance = Integer.parseInt(altSettings.getProperty("fish12", "1"));
			Fishchance1 = Integer.parseInt(altSettings.getProperty("fish13", "1"));
			
			마일리지엔피씨 = altSettings.getProperty("Mm1", "");
			마일리지지급여부 = Boolean.parseBoolean(altSettings.getProperty("Mm2", "false"));
			마일리지값 = Integer.parseInt(altSettings.getProperty("Mm3",
					"80"));
			랭킹멘트 = new String(altSettings.getProperty("MENT", "서버").getBytes("ISO-8859-1"),
					"euc-kr");
			멘트온오프 = Boolean.parseBoolean(altSettings.getProperty("MENTonoff", "false"));
			String strWar;
			strWar = altSettings.getProperty("WarTime", "1h");
			if (strWar.indexOf("d") >= 0) {
				ALT_WAR_TIME_UNIT = Calendar.DATE;
				strWar = strWar.replace("d", "");
			} else if (strWar.indexOf("h") >= 0) {
				ALT_WAR_TIME_UNIT = Calendar.HOUR_OF_DAY;
				strWar = strWar.replace("h", "");
			} else if (strWar.indexOf("m") >= 0) {
				ALT_WAR_TIME_UNIT = Calendar.MINUTE;
				strWar = strWar.replace("m", "");
			}
			ALT_WAR_TIME = Integer.parseInt(strWar);
			strWar = altSettings.getProperty("WarInterval", "2d");
			if (strWar.indexOf("d") >= 0) {
				ALT_WAR_INTERVAL_UNIT = Calendar.DATE;
				strWar = strWar.replace("d", "");
			} else if (strWar.indexOf("h") >= 0) {
				ALT_WAR_INTERVAL_UNIT = Calendar.HOUR_OF_DAY;
				strWar = strWar.replace("h", "");
			} else if (strWar.indexOf("m") >= 0) {
				ALT_WAR_INTERVAL_UNIT = Calendar.MINUTE;
				strWar = strWar.replace("m", "");
			}
			수성시간 = Integer.parseInt(altSettings.getProperty("Wardf", "15"));
			영자마크 = Boolean.parseBoolean(altSettings.getProperty("GMmark", "true"));
			공성수배 = Boolean.parseBoolean(altSettings.getProperty("Castlehunt", "true"));
			클랜이름 = Boolean.parseBoolean(altSettings.getProperty("Clanname", "true"));
			보라채팅1 = Boolean.parseBoolean(altSettings.getProperty("Caoch1", "true"));
			낚시이펙트 = Boolean.parseBoolean(altSettings.getProperty("FishEF", "true"));
			FISH_TIME1 = Integer.parseInt(altSettings.getProperty("Fishtime1", "10"));
			FISH_TIME2 = Integer.parseInt(altSettings.getProperty("Fishtime2", "10"));
			FISH_EXP1 = Integer.parseInt(altSettings.getProperty("Fishexp1", "10"));
			FISH_EXP2 = Integer.parseInt(altSettings.getProperty("Fishexp2", "10"));
			
			seadunship = Integer.parseInt(altSettings.getProperty("seadunship", "0"));
			seadunshippass = Integer.parseInt(altSettings.getProperty("seadunshippass", "0"));

			l1j.server.server.model.world.event.CFieldCycleSystem.LoadInitialOpen(altSettings);
			배알림 = Integer.parseInt(altSettings.getProperty("neigeship", "0"));
			하이네낚시 = Integer.parseInt(altSettings.getProperty("neshenie", "0"));
			네쥬던전초기화 = Integer.parseInt(altSettings.getProperty("nedungeon", "0"));
			네쥬던전체킹 = Integer.parseInt(altSettings.getProperty("neduncheck", "0"));
			// [던전초기화 시각 외부화] 기본 08:59 (기존 하드코딩 값)
			DungeonResetHour = Integer.parseInt(altSettings.getProperty("DungeonResetHour", "8"));
			DungeonResetMinute = Integer.parseInt(altSettings.getProperty("DungeonResetMinute", "59"));
			
			ALT_FISHEVENT = Boolean.parseBoolean(altSettings.getProperty("FishEvent", "true"));
			ALT_WAR_INTERVAL = Integer.parseInt(strWar);
			캐릭터시작점 = Boolean.parseBoolean(altSettings.getProperty("Newpoint", "true"));
			SPAWN_HOME_POINT = Boolean.parseBoolean(altSettings.getProperty("SpawnHomePoint", "true"));
			SPAWN_HOME_POINT_COUNT = Integer.parseInt(altSettings.getProperty("SpawnHomePointCount", "2"));
			SPAWN_HOME_POINT_DELAY = Integer.parseInt(altSettings.getProperty("SpawnHomePointDelay", "100"));
			SPAWN_HOME_POINT_RANGE = Integer.parseInt(altSettings.getProperty("SpawnHomePointRange", "8"));
			HOUSE_TAX_INTERVAL = Integer.parseInt(altSettings.getProperty("HouseTaxInterval", "10"));
			MAX_DOLL_COUNT = Integer.parseInt(altSettings.getProperty("MaxDollCount", "1"));
			MAX_NPC_ITEM = Integer.parseInt(altSettings.getProperty("MaxNpcItem", "8"));
			MAX_PERSONAL_WAREHOUSE_ITEM = Integer.parseInt(altSettings.getProperty("MaxPersonalWarehouseItem", "100"));
			MAX_CLAN_WAREHOUSE_ITEM = Integer.parseInt(altSettings.getProperty("MaxClanWarehouseItem", "200"));
			DELETE_CHARACTER_AFTER_7DAYS = Boolean
					.parseBoolean(altSettings.getProperty("DeleteCharacterAfter7Days", "True"));
			수배멘트 = new String(altSettings.getProperty("Huntment", "수배").getBytes("ISO-8859-1"),
					"euc-kr");
			수배멘트1 = new String(altSettings.getProperty("Huntment1", "수배").getBytes("ISO-8859-1"),
					"euc-kr");
			수배2단확률 = Integer.parseInt(altSettings.getProperty("Hunt2", "9999"));
			수배번호 = Integer.parseInt(altSettings.getProperty("Hunticon", "9999"));
			수배번호1 = Integer.parseInt(altSettings.getProperty("Hunticon1", "9999"));
			수배온오프 = Boolean.parseBoolean(altSettings.getProperty("Huntonoff", "true"));
			GMCODE = Integer.parseInt(altSettings.getProperty("GMCODE", "9999"));
			SUB_GMCODE = Integer.parseInt(altSettings.getProperty("SUBGMCODE", "8888"));
			선포레벨 = Integer.parseInt(altSettings.getProperty("WarLevel", "60"));
			혈맹접속인원 = Integer.parseInt(altSettings.getProperty("WarPlayer", "1"));
			NEW_PLAYER = Integer.parseInt(altSettings.getProperty("NewPlayer", "0"));
			PC_SHOP = Integer.parseInt(altSettings.getProperty("Pcshop", "0"));
			인형소환유무 = Boolean.parseBoolean(altSettings.getProperty("Dollss", "true"));
			봉인템삭제 = Boolean.parseBoolean(altSettings.getProperty("blockitem", "true"));
			
			
			SEASON_REWARD_LEVEL = Integer.parseInt(altSettings.getProperty("SeasonLevel", "80"));
			SEASON_REWARD_EFFECT = Integer.parseInt(altSettings.getProperty("SeasonEffectId", "7976"));
			STARTER_REWARD_LEVEL = Integer.parseInt(altSettings.getProperty("StartLevel", "70"));

		} catch (Exception e) {
			e.printStackTrace();
			throw new Error("Failed to Load " + ALT_SETTINGS_FILE + " File.");
		}

		// TODO charsettings.properties 셋팅
		try {
			Properties charSettings = loadProperties(CHAR_SETTINGS_CONFIG_FILE);

			MAGIC_REDUCTION_RATION = Double.parseDouble(charSettings.getProperty("MagicReductionRation", "1.3"));
			
			
			라우풀1 = Integer.parseInt(charSettings.getProperty("LWP1", "1"));
			라우풀2 = Integer.parseInt(charSettings.getProperty("LWP2", "1"));
			라우풀3 = Integer.parseInt(charSettings.getProperty("LWP3", "1"));
			라우풀4 = Integer.parseInt(charSettings.getProperty("LWP4", "1"));
			라우풀5 = Integer.parseInt(charSettings.getProperty("LWP5", "1"));
			라우풀6 = Integer.parseInt(charSettings.getProperty("LWP6", "1"));
			라우풀7 = Integer.parseInt(charSettings.getProperty("LWP7", "1"));
			라우풀8 = Integer.parseInt(charSettings.getProperty("LWP8", "1"));
			
			
			LIMITLEVEL = Integer.parseInt(charSettings.getProperty("LimitLevel", "99"));
		    
			/*
			 * MAX_LEVEL = Integer.parseInt(charSettings.getProperty("maxLevel",
			 * "90")); MAX_LEVEL_EXP = ExpTable.getExpByLevel(MAX_LEVEL) + 5;
			 */
			ACLEVEL = Integer.parseInt(charSettings.getProperty("aclevel", "200"));

			PER_DODGE = Integer.parseInt(charSettings.getProperty("DodgePercent", "33"));
			LV50_EXP = Integer.parseInt(charSettings.getProperty("Lv50Exp", "1"));
			LV51_EXP = Integer.parseInt(charSettings.getProperty("Lv51Exp", "1"));
			LV52_EXP = Integer.parseInt(charSettings.getProperty("Lv52Exp", "1"));
			LV53_EXP = Integer.parseInt(charSettings.getProperty("Lv53Exp", "1"));
			LV54_EXP = Integer.parseInt(charSettings.getProperty("Lv54Exp", "1"));
			LV55_EXP = Integer.parseInt(charSettings.getProperty("Lv55Exp", "1"));
			LV56_EXP = Integer.parseInt(charSettings.getProperty("Lv56Exp", "1"));
			LV57_EXP = Integer.parseInt(charSettings.getProperty("Lv57Exp", "1"));
			LV58_EXP = Integer.parseInt(charSettings.getProperty("Lv58Exp", "1"));
			LV59_EXP = Integer.parseInt(charSettings.getProperty("Lv59Exp", "1"));
			LV60_EXP = Integer.parseInt(charSettings.getProperty("Lv60Exp", "1"));
			LV61_EXP = Integer.parseInt(charSettings.getProperty("Lv61Exp", "1"));
			LV62_EXP = Integer.parseInt(charSettings.getProperty("Lv62Exp", "1"));
			LV63_EXP = Integer.parseInt(charSettings.getProperty("Lv63Exp", "1"));
			LV64_EXP = Integer.parseInt(charSettings.getProperty("Lv64Exp", "1"));
			LV65_EXP = Integer.parseInt(charSettings.getProperty("Lv65Exp", "2"));
			LV66_EXP = Integer.parseInt(charSettings.getProperty("Lv66Exp", "2"));
			LV67_EXP = Integer.parseInt(charSettings.getProperty("Lv67Exp", "2"));
			LV68_EXP = Integer.parseInt(charSettings.getProperty("Lv68Exp", "2"));
			LV69_EXP = Integer.parseInt(charSettings.getProperty("Lv69Exp", "2"));
			LV70_EXP = Integer.parseInt(charSettings.getProperty("Lv70Exp", "4"));
			LV71_EXP = Integer.parseInt(charSettings.getProperty("Lv71Exp", "4"));
			LV72_EXP = Integer.parseInt(charSettings.getProperty("Lv72Exp", "4"));
			LV73_EXP = Integer.parseInt(charSettings.getProperty("Lv73Exp", "4"));
			LV74_EXP = Integer.parseInt(charSettings.getProperty("Lv74Exp", "4"));
			LV75_EXP = Integer.parseInt(charSettings.getProperty("Lv75Exp", "8"));
			LV76_EXP = Integer.parseInt(charSettings.getProperty("Lv76Exp", "8"));
			LV77_EXP = Integer.parseInt(charSettings.getProperty("Lv77Exp", "8"));
			LV78_EXP = Integer.parseInt(charSettings.getProperty("Lv78Exp", "8"));
			LV79_EXP = Integer.parseInt(charSettings.getProperty("Lv79Exp", "16"));
			LV80_EXP = Integer.parseInt(charSettings.getProperty("Lv80Exp", "32"));
			LV81_EXP = Integer.parseInt(charSettings.getProperty("Lv81Exp", "64"));
			LV82_EXP = Integer.parseInt(charSettings.getProperty("Lv82Exp", "128"));
			LV83_EXP = Integer.parseInt(charSettings.getProperty("Lv83Exp", "256"));
			LV84_EXP = Integer.parseInt(charSettings.getProperty("Lv84Exp", "512"));
			LV85_EXP = Integer.parseInt(charSettings.getProperty("Lv85Exp", "1024"));
			LV86_EXP = Integer.parseInt(charSettings.getProperty("Lv86Exp", "2048"));
			LV87_EXP = Integer.parseInt(charSettings.getProperty("Lv87Exp", "4096"));
			LV88_EXP = Integer.parseInt(charSettings.getProperty("Lv88Exp", "8192"));
			LV89_EXP = Integer.parseInt(charSettings.getProperty("Lv89Exp", "16384"));
			LV90_EXP = Integer.parseInt(charSettings.getProperty("Lv90Exp", "32768"));
			LV91_EXP = Integer.parseInt(charSettings.getProperty("Lv91Exp", "65536"));
			LV92_EXP = Integer.parseInt(charSettings.getProperty("Lv92Exp", "131072"));
			LV93_EXP = Integer.parseInt(charSettings.getProperty("Lv93Exp", "262144"));
			LV94_EXP = Integer.parseInt(charSettings.getProperty("Lv94Exp", "524288"));
			LV95_EXP = Integer.parseInt(charSettings.getProperty("Lv95Exp", "1048576"));
			LV96_EXP = Integer.parseInt(charSettings.getProperty("Lv96Exp", "2097152"));
			LV97_EXP = Integer.parseInt(charSettings.getProperty("Lv97Exp", "4194304"));
			LV98_EXP = Integer.parseInt(charSettings.getProperty("Lv98Exp", "8388608"));
			LV99_EXP = Integer.parseInt(charSettings.getProperty("Lv99Exp", "16777216"));
		} catch (Exception e) {
			e.printStackTrace();
			throw new Error("Failed to Load " + CHAR_SETTINGS_CONFIG_FILE + " File.");
		}

		// TODO Magic.properties 셋팅
		try {
			Properties Magic = loadProperties(Magic_SETTINGS_CONFIG_FILE);

			SPELL_NETWORK_TOLERANCE = Long.parseLong(Magic.getProperty("SpellNetworkTolerance", "10L"));
			
			WALK_POSITION_CHECK = Boolean.parseBoolean(Magic.getProperty("WalkPositionCheck", "true"));
			WALK_NETWORK_TOLERANCE = Long.parseLong(Magic.getProperty("WalkNetworkTolerance", "19"));
			WALK_DELAY_OVER_PENDING = Math.max(2, Integer.parseInt(Magic.getProperty("WalkDelayOverPending", "3")));
			
		    STUN_SKILL_RND_TIME = Magic.getProperty("StunSkillRndTime", "1000,1400,1800,2200,2600,3000,3400,3800");
			 
			 ngstunpoint = Double.parseDouble(Magic.getProperty("ngstunpoint", "1"));
			 ngmgpoint = Double.parseDouble(Magic.getProperty("ngmgpoint", "1"));
			 ngsdefault = Integer.parseInt(Magic.getProperty("ngsdefault", "1"));
			 nggdefault = Integer.parseInt(Magic.getProperty("nggdefault", "1"));
			 ngslvpoint = Integer.parseInt(Magic.getProperty("ngslvpoint", "1"));
			 
			 ngmtunpoint = Double.parseDouble(Magic.getProperty("ngmtunpoint", "1"));
			 ngmdefault = Integer.parseInt(Magic.getProperty("ngmdefault", "1"));
			 ngmlvpoint = Integer.parseInt(Magic.getProperty("ngmlvpoint", "1"));
				//TODO 신규 적중/내성에 대한 외부화

			WIND_SHACKLET = Double.parseDouble(Magic.getProperty("WINDSHACKLET", "1"));
			아머곱연산확률 = Double.parseDouble(Magic.getProperty("ARMORBRAKET77", "1"));
			아머기본 =  Double.parseDouble(Magic.getProperty("nesarmorp", "1"));
			FEAR_T = Double.parseDouble(Magic.getProperty("FEART", "1"));

			HORROR_OF_DEATHT = Double.parseDouble(Magic.getProperty("HORROROFDEATHT", "1"));
			CONFUSION_PHANTASMT = Double.parseDouble(Magic.getProperty("CONFUSIONPHANTASMT", "1"));
	
			STUNHIT_TO_LEVELL = Double.parseDouble(Magic.getProperty("StunHitToLevell", "5"));
			CHARACTER_MAGICHIT_RATE = Double.parseDouble(Magic.getProperty("CharacterMagicHitRate", "0.01"));
			CHARACTER_MAGICCRI_RATE = Double.parseDouble(Magic.getProperty("CharacterMagicCriticalRate", "1.5"));
			가드확률 = Double.parseDouble(Magic.getProperty("GUARDBREAKT1", "50.0"));
			
			
			게일디버프  = Double.parseDouble(Magic.getProperty("Gdbf", "0.5"));
			BONE_BREAK = Double.parseDouble(Magic.getProperty("BONEBREAK", "1"));
			DISINT_CHAOTIC_WEIGHT = Integer.parseInt(Magic.getProperty("DisInt_Chaotic_Weight", "5000"));
			DISINT_LAWFUL_WEIGHT = Integer.parseInt(Magic.getProperty("DisInt_Lawful_Weight", "200"));
			TurnChant80UP = Integer.parseInt(Magic.getProperty("turnchant80up", "1"));
			TurnChant75UP = Integer.parseInt(Magic.getProperty("turnchant75up", "1"));
			TurnChant65UP = Integer.parseInt(Magic.getProperty("turnchant65up", "1"));
			TurnChant64UP = Integer.parseInt(Magic.getProperty("turnchant64up", "1"));
		    
		    버서크시간 = Integer.parseInt(Magic.getProperty("BSK", "15"));
		    버서크대기시간 = Integer.parseInt(Magic.getProperty("BSK1", "15"));
		    프라임대기시간 = Integer.parseInt(Magic.getProperty("Prime", "10"));
		    포텐셜대기시간 = Integer.parseInt(Magic.getProperty("PTS", "10"));
		    어드밴스대기 = Integer.parseInt(Magic.getProperty("ADV", "10"));
		    쉐도우대기 = Integer.parseInt(Magic.getProperty("SDW", "10"));
		    이터니티대기 = Integer.parseInt(Magic.getProperty("ITwait", "10"));
		    이터니티배율 = Integer.parseInt(Magic.getProperty("ITsp", "10"));
		    어드밴스레벨 = Integer.parseInt(Magic.getProperty("ADVlevel", "10"));
			Counter = Double.parseDouble(Magic.getProperty("CounterR", "1"));

			약점노출 = Integer.parseInt(Magic.getProperty("Sworld12", "2"));
			할파스쿨타임 = Integer.parseInt(Magic.getProperty("Halpasenchant", "5"));
			할파스PVP쿨타임 = Integer.parseInt(Magic.getProperty("Halpascoolpvp", "5"));
			할파스가호 = Integer.parseInt(Magic.getProperty("Halpascool1", "5"));
			할파스신의 = Integer.parseInt(Magic.getProperty("Halpas2", "5"));
			아인하사드인챈트 = Integer.parseInt(Magic.getProperty("Inenchant", "2"));
			아인데미지인챈트 = Integer.parseInt(Magic.getProperty("Inenchantdmg", "2"));
			아인데미지인챈트1 = Integer.parseInt(Magic.getProperty("Inenchantdmg1", "2"));
			그랑데미지인챈트1 = Integer.parseInt(Magic.getProperty("Grenchantdmg1", "2"));
			아인최소 = Integer.parseInt(Magic.getProperty("Inmin", "2"));
			아인최대 = Integer.parseInt(Magic.getProperty("Inmax", "2"));
			아인하사드인챈트1 = Integer.parseInt(Magic.getProperty("Inenchant1", "2"));
			아인최소1 = Integer.parseInt(Magic.getProperty("Inmin1", "2"));
			아인최대1 = Integer.parseInt(Magic.getProperty("Inmax1", "2"));
			그랑카인인챈트 = Integer.parseInt(Magic.getProperty("GRenchant", "2"));
			그랑최소 = Integer.parseInt(Magic.getProperty("GRmin", "2"));
			그랑최대 = Integer.parseInt(Magic.getProperty("GRmax", "2"));
			그랑카인인챈트트 = Integer.parseInt(Magic.getProperty("GRenchantt", "2"));
			그랑카인인챈트트1 = Integer.parseInt(Magic.getProperty("GRenchant11", "2"));
			
			
			카배회복량 = Double.parseDouble(Magic.getProperty("CBmaster", "2"));
			
			고통최소 = Integer.parseInt(Magic.getProperty("GT1", "2"));
			고통최대 = Integer.parseInt(Magic.getProperty("GT2", "2"));
			고통인챈트 = Integer.parseInt(Magic.getProperty("GT3", "2"));
			고통인챈트트 = Integer.parseInt(Magic.getProperty("GT4", "2"));
			고통데미지인챈트 = Integer.parseInt(Magic.getProperty("GT5", "2"));
			
			결심최소 = Integer.parseInt(Magic.getProperty("GS1", "2"));
			결심최대 = Integer.parseInt(Magic.getProperty("GS2", "2"));
			결심인챈트 = Integer.parseInt(Magic.getProperty("GS3", "2"));
			결심인챈트트 = Integer.parseInt(Magic.getProperty("GS4", "2"));
			결심데미지인챈트 = Integer.parseInt(Magic.getProperty("GS5", "2"));
			
			환상최소 = Integer.parseInt(Magic.getProperty("GH1", "2"));
			환상최대 = Integer.parseInt(Magic.getProperty("GH2", "2"));
			환상인챈트 = Integer.parseInt(Magic.getProperty("GH3", "2"));
			환상인챈트트 = Integer.parseInt(Magic.getProperty("GH4", "2"));
			환상데미지인챈트 = Integer.parseInt(Magic.getProperty("GH5", "2"));
			
			고독최소 = Integer.parseInt(Magic.getProperty("GQ1", "2"));
			고독최대 = Integer.parseInt(Magic.getProperty("GQ2", "2"));
			고독인챈트 = Integer.parseInt(Magic.getProperty("GQ3", "2"));
			고독데미지인챈트 = Integer.parseInt(Magic.getProperty("GQ5", "2"));
			
			
			데페최소 = Integer.parseInt(Magic.getProperty("DPmin", "2"));
			본브최소 = Integer.parseInt(Magic.getProperty("BBmin", "2"));
			네쥬스턴최소 = Integer.parseInt(Magic.getProperty("nesmin", "20"));
			네쥬스턴최대 = Integer.parseInt(Magic.getProperty("nesmax", "60"));
			아인하사드인챈트트 = Integer.parseInt(Magic.getProperty("Inenchantt", "2"));
			아인하사드인챈트트1 = Integer.parseInt(Magic.getProperty("Inenchant11", "2"));
			
			
			에바인챈트 = Integer.parseInt(Magic.getProperty("EVenchant", "2"));
			에바최소 = Integer.parseInt(Magic.getProperty("EVmin", "2"));
			에바최대 = Integer.parseInt(Magic.getProperty("EVmax", "2"));
			에바데미지인챈트 = Integer.parseInt(Magic.getProperty("EVenchantdmg", "2"));
			
			
			그랑카인인챈트1 = Integer.parseInt(Magic.getProperty("GRenchant1", "2"));
			그랑최소1 = Integer.parseInt(Magic.getProperty("GRmin1", "2"));
			그랑최대1 = Integer.parseInt(Magic.getProperty("GRmax1", "2"));
			내성배율 = Integer.parseInt(Magic.getProperty("Res1", "2"));
			
			할파스근뎀 = Integer.parseInt(Magic.getProperty("hal1", "2"));
			할파스근명 = Integer.parseInt(Magic.getProperty("hal2", "2"));
			할파스원뎀 = Integer.parseInt(Magic.getProperty("hal3", "2"));
			할파스원명 = Integer.parseInt(Magic.getProperty("hal4", "2"));
			할파스pvp뎀 = Integer.parseInt(Magic.getProperty("hal5", "2"));
			할파스pvp리덕 = Integer.parseInt(Magic.getProperty("hal6", "2"));
			할파스맥스피 = Integer.parseInt(Magic.getProperty("hal7", "2"));
			할파스맥스엠피 = Integer.parseInt(Magic.getProperty("hal8", "2"));
			할파스스펠 = Integer.parseInt(Magic.getProperty("hal9", "2"));
			할파스추방 = Integer.parseInt(Magic.getProperty("hal10", "2"));
			할파스올적중 = Integer.parseInt(Magic.getProperty("hal11", "2"));
			할파스올레즈 = Integer.parseInt(Magic.getProperty("hal12", "2"));
			할파스축복효율 = Integer.parseInt(Magic.getProperty("hal13", "2"));
			할파스추가경험치 = Integer.parseInt(Magic.getProperty("hal14", "2"));
			할파스마법명중 = Integer.parseInt(Magic.getProperty("hal15", "2"));
			
			아우라근뎀 = Integer.parseInt(Magic.getProperty("aura1", "2"));
			아우라근명 = Integer.parseInt(Magic.getProperty("aura2", "2"));
			아우라원뎀 = Integer.parseInt(Magic.getProperty("aura3", "2"));
			아우라원명 = Integer.parseInt(Magic.getProperty("aura4", "2"));
			아우라pvp뎀 = Integer.parseInt(Magic.getProperty("aura5", "2"));
			아우라pvp리덕 = Integer.parseInt(Magic.getProperty("aura6", "2"));
			아우라맥스피 = Integer.parseInt(Magic.getProperty("aura7", "2"));
			아우라맥스엠피 = Integer.parseInt(Magic.getProperty("aura8", "2"));
			아우라스펠 = Integer.parseInt(Magic.getProperty("aura9", "2"));
			아우라추방 = Integer.parseInt(Magic.getProperty("aura10", "2"));
			아우라올적중 = Integer.parseInt(Magic.getProperty("aura11", "2"));
			아우라올레즈 = Integer.parseInt(Magic.getProperty("aura12", "2"));
			아우라축복효율 = Integer.parseInt(Magic.getProperty("aura13", "2"));
			아우라추가경험치 = Integer.parseInt(Magic.getProperty("aura14", "2"));
			아우라마법명중 = Integer.parseInt(Magic.getProperty("aura15", "2"));
			
			베히근뎀 = Integer.parseInt(Magic.getProperty("behe1", "2"));
			베히근명 = Integer.parseInt(Magic.getProperty("behe2", "2"));
			베히원뎀 = Integer.parseInt(Magic.getProperty("behe3", "2"));
			베히원명 = Integer.parseInt(Magic.getProperty("behe4", "2"));
			베히pvp뎀 = Integer.parseInt(Magic.getProperty("behe5", "2"));
			베히pvp리덕 = Integer.parseInt(Magic.getProperty("behe6", "2"));
			베히맥스피 = Integer.parseInt(Magic.getProperty("behe7", "2"));
			베히맥스엠피 = Integer.parseInt(Magic.getProperty("behe8", "2"));
			베히스펠 = Integer.parseInt(Magic.getProperty("behe9", "2"));
			베히추방 = Integer.parseInt(Magic.getProperty("behe10", "2"));
			베히올적중 = Integer.parseInt(Magic.getProperty("behe11", "2"));
			베히올레즈 = Integer.parseInt(Magic.getProperty("behe12", "2"));
			베히축복효율 = Integer.parseInt(Magic.getProperty("behe13", "2"));
			베히추가경험치 = Integer.parseInt(Magic.getProperty("behe14", "2"));
			베히마법명중 = Integer.parseInt(Magic.getProperty("behe15", "2"));
			드슬근뎀 = Integer.parseInt(Magic.getProperty("desel1", "2"));
			드슬근명 = Integer.parseInt(Magic.getProperty("desel2", "2"));
			드슬원뎀 = Integer.parseInt(Magic.getProperty("desel3", "2"));
			드슬원명 = Integer.parseInt(Magic.getProperty("desel4", "2"));
			드슬pvp뎀 = Integer.parseInt(Magic.getProperty("desel5", "2"));
			드슬pvp리덕 = Integer.parseInt(Magic.getProperty("desel6", "2"));
			드슬맥스피 = Integer.parseInt(Magic.getProperty("desel7", "2"));
			드슬맥스엠피 = Integer.parseInt(Magic.getProperty("desel8", "2"));
			드슬스펠 = Integer.parseInt(Magic.getProperty("desel9", "2"));
			드슬추방 = Integer.parseInt(Magic.getProperty("desel10", "2"));
			드슬올적중 = Integer.parseInt(Magic.getProperty("desel11", "2"));
			드슬올레즈 = Integer.parseInt(Magic.getProperty("desel12", "2"));
			드슬축복효율 = Integer.parseInt(Magic.getProperty("desel13", "2"));
			드슬추가경험치 = Integer.parseInt(Magic.getProperty("desel14", "2"));
			드슬마법명중 = Integer.parseInt(Magic.getProperty("desel15", "2"));
			
			이터기본 = Integer.parseInt(Magic.getProperty("ITN1", "2"));
			이터양 = Integer.parseInt(Magic.getProperty("ITN2", "2"));
			이터음 = Integer.parseInt(Magic.getProperty("ITN3", "2"));
			이터이차최소 = Integer.parseInt(Magic.getProperty("ITN4", "2"));
			이터이차최대 = Integer.parseInt(Magic.getProperty("ITN5", "2"));
			이터몬스터 = Integer.parseInt(Magic.getProperty("ITN6", "2"));
			
			
			쉐도우기본 = Integer.parseInt(Magic.getProperty("SDW1", "2"));
			쉐도우양 = Integer.parseInt(Magic.getProperty("SDW2", "2"));
			쉐도우음 = Integer.parseInt(Magic.getProperty("SDW3", "2"));
			쉐도우제약 = Integer.parseInt(Magic.getProperty("SDW7", "2"));
			쉐도우몬스터  = Integer.parseInt(Magic.getProperty("SDW6", "2"));
			 
			매직실드대기 = Integer.parseInt(Magic.getProperty("MagicS", "10"));
			매직실드지속 = Integer.parseInt(Magic.getProperty("MagicSS", "10"));
			매직실드확률 = Integer.parseInt(Magic.getProperty("MagicS1", "10"));
		
			
			엘븐스트라이크몬스터 = Integer.parseInt(Magic.getProperty("EVS5", "10"));
			엘븐스트라이크대기 = Integer.parseInt(Magic.getProperty("EVS", "10"));
			엘븐스트라이크기본 = Integer.parseInt(Magic.getProperty("EVS1", "2"));
			엘븐스트라이크양 = Integer.parseInt(Magic.getProperty("EVS2", "2"));
			엘븐스트라이크음 = Integer.parseInt(Magic.getProperty("EVS3", "2"));
			STUN_SKILL_RND_TIME111 = Magic.getProperty("StunSkillRndTime111", "1000,1400,1800,2200,2600,3000,3400,3800");
			엘븐스트라이크배율  = Integer.parseInt(Magic.getProperty("EVS4", "2"));
			
			
			이터제약 = Integer.parseInt(Magic.getProperty("ITN7", "2"));
			어벤저대기   = Integer.parseInt(Magic.getProperty("AVG1", "2"));
			어벤저확률  = Integer.parseInt(Magic.getProperty("AVG", "2"));
			어벤저배율  = Integer.parseInt(Magic.getProperty("AVG2", "2"));
			
			데몰리션엠피   = Integer.parseInt(Magic.getProperty("DM4", "2"));
			데몰리션대기   = Integer.parseInt(Magic.getProperty("DM1", "2"));
			데몰리션대미지   = Integer.parseInt(Magic.getProperty("DM3", "2"));
			STUNHIT_TO_LEVEL11 = Double.parseDouble(Magic.getProperty("StunHitToLevel11", "5"));
			데페기본확률  = Double.parseDouble(Magic.getProperty("DM2", "1"));
			
			STUN_SKILL_RND_TIME11 = Magic.getProperty("StunSkillRndTime11", "1000,1400,1800,2200,2600,3000,3400,3800");
			
			리버레이션절감  = Double.parseDouble(Magic.getProperty("RV", "0.5"));
			리버레이션대기   = Integer.parseInt(Magic.getProperty("RV1", "2"));
			리버레이션지속   = Integer.parseInt(Magic.getProperty("RV2", "2"));
			매스이뮨대기시간  = Integer.parseInt(Magic.getProperty("MSIM", "2"));
			
			
			버닝샷   = Integer.parseInt(Magic.getProperty("BN", "2"));
			버닝샷대기   = Integer.parseInt(Magic.getProperty("BNwait", "2"));
			버닝샷칸   = Integer.parseInt(Magic.getProperty("BN12", "2"));
			버닝샷대미지  = Double.parseDouble(Magic.getProperty("BN13", "2"));
			
			매스이뮨엠피  = Integer.parseInt(Magic.getProperty("MSIM1", "2"));
			매스이뮨마돌  = Integer.parseInt(Magic.getProperty("MSIM2", "2"));
			메디테이션엠피   = Integer.parseInt(Magic.getProperty("MEDI", "2"));
			메디테이션엠피1   = Integer.parseInt(Magic.getProperty("MEDI1", "2"));
			
			비전대기시간  = Integer.parseInt(Magic.getProperty("VSw", "2"));
			비전엠피  = Integer.parseInt(Magic.getProperty("VSmp", "2"));
			
			이뮨투함블레이드레벨  = Integer.parseInt(Magic.getProperty("IMB", "2"));
			
			
			이뮨투함블레이드대기  = Integer.parseInt(Magic.getProperty("IMB1", "2"));
			이뮨투함블레이드지속  = Integer.parseInt(Magic.getProperty("IMB2", "2"));
			
			
			이뮨투함블레이드군주피  = Integer.parseInt(Magic.getProperty("IMB3", "2"));
			이뮨투함블레이드기사피  = Integer.parseInt(Magic.getProperty("IMB4", "2"));
			이뮨투함블레이드요정피  = Integer.parseInt(Magic.getProperty("IMB5", "2"));
			이뮨투함블레이드법사피  = Integer.parseInt(Magic.getProperty("IMB6", "2"));
			이뮨투함블레이드다엘피  = Integer.parseInt(Magic.getProperty("IMB7", "2"));
			이뮨투함블레이드용기사피  = Integer.parseInt(Magic.getProperty("IMB8", "2"));
			이뮨투함블레이드환술피  = Integer.parseInt(Magic.getProperty("IMB9", "2"));
			이뮨투함블레이드전사피  = Integer.parseInt(Magic.getProperty("IMB10", "2"));
			
			몹레벨  = Integer.parseInt(Magic.getProperty("Moblv", "60"));
		} catch (Exception e) {
			_log.log(Level.SEVERE, "Config.에서 에러가 발생했습니다.", e);
			throw new Error("Failed to Load " + Magic_SETTINGS_CONFIG_FILE + " File.");
		}

		try {
			Properties ServerCodes = loadProperties(ServerCodes_SETTINGS_CONFIG_FILE);
			불멸가호아덴 = Integer.parseInt(ServerCodes.getProperty("Gahoaden", "5"));
			불멸가호아덴1 = Integer.parseInt(ServerCodes.getProperty("Gahoaden1", "5"));
			불멸가호아덴2 = Integer.parseInt(ServerCodes.getProperty("Gahoaden2", "5"));
			불멸가호아덴22 = Integer.parseInt(ServerCodes.getProperty("Gahoaden22", "5"));
			IS_CHECKBOX_RULES_USE = Boolean.parseBoolean(ServerCodes.getProperty("IsCheckBoxRulesUse", "true"));
			IS_VALIDSHOP = Boolean.parseBoolean(ServerCodes.getProperty("IsValidShopSystem", "true"));
			IS_VALIDITEMID = Boolean.parseBoolean(ServerCodes.getProperty("IsValidItemId", "true"));
			// TODO ServerCodes.properties 셋팅
			Arden = Boolean.parseBoolean(ServerCodes.getProperty("ArdenTo", "false"));
			아덴상점엔샵아덴샵설정 = Double.parseDouble(ServerCodes.getProperty("Adentype", "5"));
			MASTERENCHANTMESS = Boolean.parseBoolean(ServerCodes.getProperty("MasterEnchantMess", "true"));






			방어구비법서확률 = Integer.parseInt(ServerCodes.getProperty("Armoruprate", "30"));

			영웅유물 = Integer.parseInt(ServerCodes.getProperty("Heroron", "3"));
			New_Cha = Integer.parseInt(ServerCodes.getProperty("NewCha", "1"));
			New_Cha1 = Integer.parseInt(ServerCodes.getProperty("NewCha1", "1"));
			경험치지급단 = Integer.parseInt(ServerCodes.getProperty("Expreturn", "75"));
			Npc_Location = Integer.parseInt(ServerCodes.getProperty("NpcLocation", "15"));
			Boss_Location = Integer.parseInt(ServerCodes.getProperty("BossLocation", "15"));
			FEATHER_SHOP_NUM = Integer.parseInt(ServerCodes.getProperty("FeatherShopNum", "100000"));
			ACCOUNT_N_BUFF = Boolean.parseBoolean(ServerCodes.getProperty("AccountNBuff", "true"));
			LIMIT_N_BUFF = Integer.parseInt(ServerCodes.getProperty("LimitNBuff", "30"));
			TIME_N_BUFF = Integer.parseInt(ServerCodes.getProperty("TimeNBuff", "30"));
			/** NPC물리대미지/마법대미지 수정 **/
			pcnpcmagicdmg = Integer.parseInt(ServerCodes.getProperty("pcnpcmagicdmg", "14"));

			SCARELEVEL = Integer.parseInt(ServerCodes.getProperty("ScareLevel", "5"));
			Characters_CharSlot = Integer.parseInt(ServerCodes.getProperty("CharactersCharSlot", "3"));
			YN_pclevel = Integer.parseInt(ServerCodes.getProperty("YNpclevel", "3"));
			수배금액 = Integer.parseInt(ServerCodes.getProperty("Huntprice", "3"));
			/** 고대의서 **/






			투견최소랜덤데미지 = Integer.parseInt(ServerCodes.getProperty("DogMIN", "100"));
			투견최대랜덤데미지 = Integer.parseInt(ServerCodes.getProperty("DogMAX", "100"));
			투견공속 = Double.parseDouble(ServerCodes.getProperty("Dogattack", "1.5"));

			바포시스템 = Boolean.parseBoolean(ServerCodes.getProperty("Bapo1", "true"));
			POLY_EVENT1 = Boolean.parseBoolean(ServerCodes.getProperty("PolyEvent1", "false"));
			POLY_EVENT = Boolean.parseBoolean(ServerCodes.getProperty("PolyEvent", "false"));
			/** 새로추가 **/
			키링크 = Integer.parseInt(ServerCodes.getProperty("KingD", "12"));// 키링크
			Tax_Rate = Integer.parseInt(ServerCodes.getProperty("TaxRate", "10"));
			Tax_RateMin = Integer.parseInt(ServerCodes.getProperty("TaxRateMin", "10"));
			Tax_RateMax = Integer.parseInt(ServerCodes.getProperty("TaxRateMax", "10"));
			Lineage_Buff = Integer.parseInt(ServerCodes.getProperty("LineageBuff", "10"));
			Start_Char_Boho = Integer.parseInt(ServerCodes.getProperty("StartCharBoho", "10"));
			ExpPo = Integer.parseInt(ServerCodes.getProperty("ExpPosis", "86"));
			ExpPo1 = Integer.parseInt(ServerCodes.getProperty("ExpPosis1", "87"));
			ExpPo2 = Integer.parseInt(ServerCodes.getProperty("ExpPosis2", "87"));

			IS_PARTY_EXP = Boolean.parseBoolean(ServerCodes.getProperty("IsPartyExp", "false"));
			ADD_PARTY_EXP = Double.parseDouble(ServerCodes.getProperty("AddPartyExp", "1.0"));
			
			혈맹포인트여부 = Boolean.parseBoolean(ServerCodes.getProperty("Clanpoint", "true"));
			혈맹포인트여부2 = Boolean.parseBoolean(ServerCodes.getProperty("Clanpoint2", "true"));
			보스한입상자번호 = Integer.parseInt(ServerCodes.getProperty("Clanpointcount2", "10"));
			혈맹포인트맵번호 = ServerCodes.getProperty("Clanpointmap", "");
			혈맹포인트상점 = Boolean.parseBoolean(ServerCodes.getProperty("Clanpointshop", "true"));
			혈맹포인트조회 = Boolean.parseBoolean(ServerCodes.getProperty("Clanpoint1", "true"));
			혈맹포인트카운트 = Integer.parseInt(ServerCodes.getProperty("Clanpointcount", "10"));
			혈맹포인트카운트22 = Integer.parseInt(ServerCodes.getProperty("Clanpointcount11", "10"));
			혈맹버프지속시간 = Integer.parseInt(ServerCodes.getProperty("Clanpointtime", "10"));
			혈맹포인트최소 = Integer.parseInt(ServerCodes.getProperty("Clanpointmin", "10"));
			혈맹포인트최대 = Integer.parseInt(ServerCodes.getProperty("Clanpointmax", "10"));
			혈맹버프회복 = Integer.parseInt(ServerCodes.getProperty("ClanpoinHP", "10"));

		} catch (Exception e) {
			_log.log(Level.SEVERE, "Config.에서 에러가 발생했습니다.", e);
			throw new Error("Failed to Load " + ServerCodes_SETTINGS_CONFIG_FILE + " File.");
		}
		/** 특수 인챈트 시스템 **/
		try {
			Properties MagicEnchantSettings = loadProperties(MAGIC_ENCHANT_SETTINGS_CONFIG_FILE);
			
			부여주문서1단  = Double.parseDouble(MagicEnchantSettings.getProperty("enchantcar1", "0.5"));
			부여주문서2단  = Double.parseDouble(MagicEnchantSettings.getProperty("enchantcar2", "0.5"));
			부여주문서3단  = Double.parseDouble(MagicEnchantSettings.getProperty("enchantcar3", "0.5"));

			


			// TODO ServerCodes.properties 셋팅

		} catch (Exception e) {
			_log.log(Level.SEVERE, "Config.에서 에러가 발생했습니다.", e);
			throw new Error("Failed to Load " + MAGIC_ENCHANT_SETTINGS_CONFIG_FILE + " File.");
		}
		/** 특수 인챈트 시스템 **/

		
		try {
			Properties DollSettings = loadProperties(DOLL_SETTINGS_CONFIG_FILE);
			
			
			//잠재력활성화 = Boolean.parseBoolean(DollSettings.getProperty("Dollonoff", "true"));
			일반갯수 =  Integer.parseInt(DollSettings.getProperty("Dollcount1", "0"));
			고급갯수 =  Integer.parseInt(DollSettings.getProperty("Dollcount2", "0"));
			희귀갯수 =  Integer.parseInt(DollSettings.getProperty("Dollcount3", "0"));
			영웅갯수 =  Integer.parseInt(DollSettings.getProperty("Dollcount4", "0"));
			전설갯수 =  Integer.parseInt(DollSettings.getProperty("Dollcount5", "0"));
	잠재력이뮨 =  Double.parseDouble(DollSettings.getProperty("testtest", "0.1"));
			잠재력없음일반확률 =  Integer.parseInt(DollSettings.getProperty("DollK2", "0"));
			잠재력없음고급확률 =  Integer.parseInt(DollSettings.getProperty("DollK3", "0"));
			잠재력없음희귀확률 =  Integer.parseInt(DollSettings.getProperty("DollK4", "0"));
			잠재력성공 = Boolean.parseBoolean(DollSettings.getProperty("Dollsuc", "false"));
			잠재력성공1 = Boolean.parseBoolean(DollSettings.getProperty("Dollsuc1", "false"));
			영웅등급멘트 = Boolean.parseBoolean(DollSettings.getProperty("Dollmm", "false"));
			전설등급멘트 = Boolean.parseBoolean(DollSettings.getProperty("Dollnn", "false"));
			
			잠재력고급될확률 =  Integer.parseInt(DollSettings.getProperty("DollK6", "0"));
			잠재력희귀될확률 =  Integer.parseInt(DollSettings.getProperty("DollK7", "0"));
			
			잠재력희귀희귀확률 =  Integer.parseInt(DollSettings.getProperty("DollK9", "0"));
			
			잠재력영웅확률 =  Integer.parseInt(DollSettings.getProperty("DollK10", "0"));
			
			잠재력영웅될확률 =  Integer.parseInt(DollSettings.getProperty("DollK11", "0"));
			잠재력영웅영웅확률 =  Integer.parseInt(DollSettings.getProperty("DollK12", "0"));
			잠재력없음영웅확률 =  Integer.parseInt(DollSettings.getProperty("DollK15", "0"));

			인형PVP감소수치 =  Integer.parseInt(DollSettings.getProperty("DollK77", "0"));
			인형디케이  =  Integer.parseInt(DollSettings.getProperty("Dolllegend1", "0"));
			인형pvp감소 =  Integer.parseInt(DollSettings.getProperty("Dolllegend2", "0"));
			인형올스탯 =  Integer.parseInt(DollSettings.getProperty("Dolllegend3", "0"));
			인형피 =  Integer.parseInt(DollSettings.getProperty("Dolllegend4", "0"));
			인형엠피 =  Integer.parseInt(DollSettings.getProperty("Dolllegend5", "0"));
			인형소울 =  Integer.parseInt(DollSettings.getProperty("Dolllegend6", "0"));
			인형이뮨 =  Integer.parseInt(DollSettings.getProperty("Dolllegend7", "0"));
			인형저지먼트 =  Integer.parseInt(DollSettings.getProperty("Dolllegend8", "0"));
		} catch (Exception e) {
			_log.log(Level.SEVERE, "Config.에서 에러가 발생했습니다.", e);
			throw new Error("Failed to Load " + DOLL_SETTINGS_CONFIG_FILE + " File.");
		}

		validate();
	}

	private static void validate() {
		if (!IntRange.includes(Config.ALT_ITEM_DELETION_RANGE, 0, 5)) {
			throw new IllegalStateException("ItemDeletionRange의 값이 설정 가능 범위외입니다. ");
		}
		if (!IntRange.includes(Config.ALT_ITEM_DELETION_TIME, 1, 35791)) {
			throw new IllegalStateException("ItemDeletionTime의 값이 설정 가능 범위외입니다. ");
		}
	}

	public static boolean setParameterValue(String pName, String pValue) {
		/** server.properties **/
		if (pName.equalsIgnoreCase("GameserverName")) {
			try {
				GAME_SERVER_NAME = new String(pValue.getBytes("ISO-8859-1"), "euc-kr");
			} catch (UnsupportedEncodingException e) {
				e.printStackTrace();
			}
		} else if (pName.equalsIgnoreCase("AltNonPvP")) {
			ALT_NONPVP = Boolean.valueOf(pValue);
		} else if (pName.equalsIgnoreCase("AttackMessageOn")) {
			ALT_ATKMSG = Boolean.valueOf(pValue);
		} else {
			return false;
		}
		return true;
	}

	private Config() {
	}
}
