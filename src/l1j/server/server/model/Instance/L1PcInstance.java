package l1j.server.server.model.Instance;

import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.datatables.CObjectDB;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import l1j.server.server.model.Attendance.AttendanceScheduler;
import l1j.server.server.model.network.thread.CServerTimer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;


import l1j.server.Config;
import l1j.server.server.model.world.town.CTownMembership;
import l1j.server.server.Account;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.L1ExcludingList;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.auth.captcha.Captcha;
import l1j.server.server.datatables.CharBuffTable;
import l1j.server.server.datatables.CharactersGiftItemTable;
import l1j.server.server.datatables.ClanBuffTable;
import l1j.server.server.datatables.ClanBuffTable.ClanBuff;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.character.post.CPostInfoForUser;
import l1j.server.server.model.world.community.CCommunity;
import l1j.server.server.model.character.transform.CTransformDB;
import l1j.server.server.model.monsterbook.UserMonsterBookDB;
import l1j.server.server.model.monsterbook.UserMonsterBook;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.L1ChatParty;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.inventory.CEquipmentTimer;
import l1j.server.server.model.L1HauntedHouse;
import l1j.server.server.model.inventory.L1GroundInventory;
import l1j.server.server.model.item.drop.CLootPlayer;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.LocalWorldMap;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CParty;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.L1Racing;
import l1j.server.server.model.L1ReturnStatTemp;
import l1j.server.server.model.L1SmallIntMap;
import l1j.server.server.model.L1TownLocation;
import l1j.server.server.model.inventory.CTrade;
import l1j.server.server.model.inventory.CTradeManager;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.character.CYieldLock;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.character.combat.arena.CombatObserver;
import l1j.server.server.model.character.combat.arena.loader.CombatLoadManager;
import l1j.server.server.model.character.effect.PcClanBuffEffects;
import l1j.server.server.model.character.effect.PcPassiveEffects;
import l1j.server.server.model.character.effect.PcPotentialEffects;
import l1j.server.server.model.character.effect.PcWantedEffects;
import l1j.server.server.model.character.experience.amplifier.ExpAmplifier;
import l1j.server.server.model.character.itemreuse.SharedReuseDelaysOfItems;
import l1j.server.server.model.character.skill.CSkillReuseDelay;
import l1j.server.server.model.character.scheduler.CRegenController;
import l1j.server.server.model.character.scheduler.CInventoryExpiry;
import l1j.server.server.model.character.skill.L1BuffUtil;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.character.skill.passive.PassiveInfo;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.slot.SwapSlotItems;
import l1j.server.server.model.character.classinfo.EClassesType;
import l1j.server.server.model.item.Card.L1CardCollection;
import l1j.server.server.model.item.Exp.ExpBonusState;
import l1j.server.server.model.item.proc.CItemTriggerSkill;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.combat.CHalphasDivine;
import l1j.server.server.model.character.teleport.CCharacterTeleport;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI2;
import l1j.server.server.model.network.core.sc.packet.SC_CastleMaster;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeShape;
import l1j.server.server.model.network.core.sc.packet.SC_CharSpeedUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_CharTitle;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ClanName;
import l1j.server.server.model.network.core.sc.packet.SC_Disconnect;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionShop;
import l1j.server.server.model.network.core.sc.packet.SC_Fishing;
import l1j.server.server.model.network.core.sc.packet.SC_HPMeter;
import l1j.server.server.model.network.core.sc.packet.SC_HpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Invis;
import l1j.server.server.model.network.core.sc.packet.SC_Lawful;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_PinkName;
import l1j.server.server.model.network.core.sc.packet.SC_Poison;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_ReturnedStat;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_Teleport;
import l1j.server.server.model.network.core.sc.packet.SC_Weight;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.packet.CServerPacket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.spawn.boss.BossTeleportInvites.Invitation;
import l1j.server.server.model.rank.loader.RankUserLoader;
import l1j.server.server.model.shop.PlayerPrivateStore;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;
import l1j.server.server.model.shop.dynamic.DynamicShopStorage;
import l1j.server.server.model.world.instance.dungeon.time.DungeonTimeInformation;
import l1j.server.server.model.world.instance.dungeon.time.DungeonTimeUserInformation;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeProgressLoader;
import l1j.server.server.model.world.instance.dungeon.time.progress.AccountTimeProgress;
import l1j.server.server.model.world.instance.dungeon.time.progress.CharacterTimeProgress;
import l1j.server.server.model.world.instance.dungeon.time.progress.DungeonTimeProgress;
import l1j.server.server.model.world.instance.raid.RaidSpace;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.model.world.siege.WarFactory.WAR_TYPE;
import l1j.server.server.logd.CLogD.ItemActionType;
import l1j.server.server.logd.CLogD;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CompanionT.eCommand;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ALL_SPELL_PASSIVE_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceUserFlag;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_USER_DATA_EXTEND;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CHAR_STAT;
import l1j.server.server.shared.EPcStatus;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.model.character.combat.attack.AttackSkillChanceConfig;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.shared.L1Type;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.mysql.CharacterStatReceipt;
import l1j.server.server.model.character.bookmark.CUserBookmark;
import l1j.server.server.templates.BookmarkSlot;
import l1j.server.server.utils.CPCParamDB;
import l1j.server.swing.chocco;
public class L1PcInstance extends L1Character {
    private volatile long cacheDSessionEpoch;
    private volatile long warehouseCacheLease;

    public synchronized long beginWarehouseCacheLease() {
        if (isLogoutStarted()) throw new IllegalStateException("Warehouse restore after logout");
        if (warehouseCacheLease == 0L) {
            warehouseCacheLease = l1j.server.server.model.inventory.warehouse.WarehouseManager.nextSessionLease();
        }
        return warehouseCacheLease;
    }

    public long getWarehouseCacheLease() { return warehouseCacheLease; }

    public void setCacheDSessionEpoch(long epoch) { cacheDSessionEpoch = epoch; }
    public long getCacheDSessionEpoch() { return cacheDSessionEpoch; }


    private final CYieldLock userStateLock = new CYieldLock();

    public final void lockUserState() {
        userStateLock.lock();
    }

    public final void unlockUserState() {
        userStateLock.unlock();
    }

	private long FishingShopBuyTime_1;


	public boolean _CubeEffect = false;
	public boolean _Blessleaf = false;
	public boolean _EnchantWeaponSuccess = false;
	public boolean _EnchantArmorSuccess = false;

	public boolean _ErzabeBox = false;
	public boolean _SandwormBox = false;

	public volatile int siegeZoneWarId;


	private boolean _isSM;

	public boolean isSM() {
		return _isSM;
	}

	public void setSM(boolean flag) {
		this._isSM = flag;
	}

	public L1ReturnStatTemp rst = null;



    private static final AtomicReferenceFieldUpdater<L1PcInstance, Invitation> BOSS_TELEPORT_INVITATION =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, Invitation.class, "bossTeleportInvitation");
    private transient volatile Invitation bossTeleportInvitation;

    public Invitation bossTeleportInvitation() {
        return bossTeleportInvitation;
    }

    public boolean replaceBossTeleportInvitation(Invitation expected, Invitation replacement) {
        return BOSS_TELEPORT_INVITATION.compareAndSet(this, expected, replacement);
    }

    private void retireBossTeleportInvitation() {
        final Invitation invitation = bossTeleportInvitation;
        if (invitation != null && !invitation.isFor(getNetConnection(), getSessionStamp())) {
            replaceBossTeleportInvitation(invitation, null);
        }
    }

	private static final long REPORT_REUSE_MS = 100_000L;
	private volatile long m_tReportedTime;
	private int reportOwnerShard;
	private volatile boolean _isReport = true;

	public synchronized void SetStopBotReport() {
		if (isLogoutStarted()) return;
		final CIOThreadCallback io = CIOThreadCallback.getInstance();
		final int shard = io.ownerShardIndex(this);
		if (!io.canStartReportReuse(shard)) return;
		// Match the millisecond granularity used when the owner wheel admitted the old timer.
		final long deadline = (System.nanoTime() / 1_000_000L + REPORT_REUSE_MS) * 1_000_000L;
		reportOwnerShard = shard;
		_isReport = false;
		m_tReportedTime = deadline == 0L ? 1L : deadline;
	}

	private boolean reportDeadlineReached(long deadline) {
		return CIOThreadCallback.getInstance().reportReuseReady(reportOwnerShard, deadline);
	}

	/** Called under the PC monitor before changing the state observed at expiry. */
	private void settleReportReuse() {
		final long deadline = m_tReportedTime;
		if (deadline == 0L || !reportDeadlineReached(deadline)) return;
		if (!isLogoutStarted() && !isDead()) _isReport = true;
		m_tReportedTime = 0L;
	}

	private synchronized void stopReportReuse() {
		settleReportReuse();
		m_tReportedTime = 0L;
	}

	public boolean isReport() {
		final long deadline = m_tReportedTime;
		if (deadline != 0L && reportDeadlineReached(deadline)) {
			synchronized (this) {
				settleReportReuse();
			}
		}
		return _isReport;
	}

	@Override
	public void setDead(boolean dead) {
		if (m_tReportedTime == 0L) {
			super.setDead(dead);
			return;
		}
		synchronized (this) {
			settleReportReuse();
			super.setDead(dead);
		}
	}

	private static final long serialVersionUID = 1L;
	
	public static final int CLASSID_PRINCE = 0;
	public static final int CLASSID_PRINCESS = 1;
	public static final int CLASSID_KNIGHT_MALE = 61;
	public static final int CLASSID_KNIGHT_FEMALE = 48;
	public static final int CLASSID_ELF_MALE = 138;
	public static final int CLASSID_ELF_FEMALE = 37;
	public static final int CLASSID_WIZARD_MALE = 734;
	public static final int CLASSID_WIZARD_FEMALE = 1186;
	public static final int CLASSID_DARK_ELF_MALE = 2786;
	public static final int CLASSID_DARK_ELF_FEMALE = 2796;
	public static final int CLASSID_DRAGONKNIGHT_MALE = 6658;
	public static final int CLASSID_DRAGONKNIGHT_FEMALE = 6661;
	public static final int CLASSID_BLACKWIZARD_MALE = 6671;
	public static final int CLASSID_BLACKWIZARD_FEMALE = 6650;
	public static final int CLASSID_전사_MALE = 12490;
	public static final int CLASSID_전사_FEMALE = 12494;
	
	
	
	public boolean PC방_버프 = false;
	public boolean PC방_버프삭제중 = false;

	public void setPC방_버프(boolean b) {
		SC_ATTENDANCE_USER_DATA_EXTEND userData = getAttendanceData();
		if (userData != null) {
			AttendanceUserFlag flag = b ? AttendanceUserFlag.USER_FLAG_PC_CAFE : AttendanceUserFlag.USER_FLAG_NORMAL;
			final boolean changed;
			synchronized (userData) {
				AttendanceScheduler.getInstance().settle(this);
				PC방_버프 = b;
				changed = userData.get_userFlag() != flag;
				if (changed) userData.set_userFlag(flag);
				AttendanceScheduler.getInstance().settle(this);
			}
			if (changed) SC_ATTENDANCE_USER_DATA_EXTEND.send(this);
		} else {
			PC방_버프 = b;
		}
		SC_REST_EXP_INFO_NOTI.send(this);
	}

	private boolean isSafetyZone;

	public boolean getSafetyZone() {
		return isSafetyZone;
	}

	public void setSafetyZone(boolean value) {
		if (isSafetyZone == value)
			return;
		isSafetyZone = value;
		if (hasSkillEffect(L1SkillId.EXP_POTION)) {
			int time = getSkillEffectTimeSec(L1SkillId.EXP_POTION);
			if (isSafetyZone) {
				SC_InventoryIcon.icoEnd(this, L1SkillId.EXP_POTION);
				SC_InventoryIcon.iconNewUnLimit(this, L1SkillId.EXP_POTION + 1, 4973, true); // 세이프티존
			} else {
				SC_InventoryIcon.icoEnd(this, L1SkillId.EXP_POTION + 1);
				SC_InventoryIcon.icoNew(this, L1SkillId.EXP_POTION, 4973, time, true); // 사냥터
			}
		}
	}


	/**린엠 이펙트 켜고 끄기 Neige**/
	// 계정 정로 로드시 필요..
	public Account getAccount() {
		if (_netConnection == null){
			return null;
		}
		return this._netConnection.getAccount();
	}

	// 문장주시 변수
	public boolean 문장주시 = false;

	public int _x;

	public int 상점변신 = 0;

	public static final String WANTED_TITLE = Config.수배멘트;
	public static final String WANTED_TITLE1 = Config.수배멘트1;
    public void doWanted1(boolean isOn) { PcWantedEffects.apply(this, PcWantedEffects.Kind.doWanted1, isOn); }
    public void doWanted(boolean isOn) { PcWantedEffects.apply(this, PcWantedEffects.Kind.doWanted, isOn); }
    public void 포우브레이브(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.포우브레이브); }
    public void 램페이지(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.램페이지); }
    public void 래스트(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.래스트); }
    public void 엠파이어오버로드(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.엠파이어오버로드); }
    public void 포스스턴(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.포스스턴); }
    public void 네메시스(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.네메시스); }
    public void 가드피어(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.가드피어); }
    public void 가드피어호러(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.가드피어호러); }
    public void hp300(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.hp300); }
    public void mp300(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.mp300); }
    public void 대미지감소5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.대미지감소5); }
    public void ac5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.ac5); }
    public void mr15(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.mr15); }
    public void 경험치10(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.경험치10); }
    public void 모든속성저항20(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.모든속성저항20); }
    public void 힘3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.힘3); }
    public void 덱3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.덱3); }
    public void 콘3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.콘3); }
    public void 위즈3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.위즈3); }
    public void 인트3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.인트3); }
    public void pvp대미지7(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.pvp대미지7); }
    public void pvp감소7(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.pvp감소7); }
    public void 근거리대미지5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.근거리대미지5); }
    public void 원거리대미지5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.원거리대미지5); }
    public void 근거리명중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.근거리명중5); }
    public void 원거리명중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.원거리명중5); }
    public void sp5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.sp5); }
    public void 마법적중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.마법적중5); }
    public void 기술내성8(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.기술내성8); }
    public void 정령내성8(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.정령내성8); }
    public void 용언내성3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.용언내성3); }
    public void 공포내성3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.공포내성3); }
    public void 모든내성3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.모든내성3); }
    public void 정령적중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.정령적중5); }
    public void 용언적중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.용언적중5); }
    public void 공포적중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.공포적중5); }
    public void 기술적중5(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.기술적중5); }
    public void 모든적중3(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.모든적중3); }
    public void 경험치보너스20(boolean isOn) { PcPotentialEffects.apply(this, PcPotentialEffects.Kind.경험치보너스20); }
    public void 에테리얼(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.에테리얼); } 
    public void 비욘드(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.비욘드); }
    public void 혈맹버프AC(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프AC); }
    public void 혈맹버프마방(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프마방); }
    public void 혈맹버프PVP추가(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프PVP추가); }
    public void 혈맹버프PVP감소(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프PVP감소); }
    public void 혈맹버프HP증가(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프HP증가); }
    public void 혈맹버프올내성(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프올내성); }
    public void 혈맹버프올적중(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프올적중); }
    public void 혈맹버프올스텟(boolean isOn) { PcClanBuffEffects.apply(this, PcClanBuffEffects.Kind.혈맹버프올스텟); }
    public void 어드밴스(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.어드밴스); }
    public void 게일샷(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.게일샷); }
    public void 세인트(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.세인트); }
    public void 레이징포스(boolean isOn) { PcPassiveEffects.apply(this, PcPassiveEffects.Kind.레이징포스); }

	private int _ubscore;

	public int getUbScore() {
		return _ubscore;
	}

	public void setUbScore(int i) {
		_ubscore = i;
	}
	public L1ItemInstance _fishingRod = null;
	private final CUserEquipment _equipment;
	private volatile int wisdomExcludedFromMaxMp;
	private volatile String _accountName;
	private int _classId;
	private int _type;
	private int _exp;
	private int _age;
	/** 나이설정 **/
	private short _accessLevel;



	private int _PKcount;
	public int _fishingX = 0;
	public int _fishingY = 0;
	private int _clanid;
	private int _redKnightClanId;
	private String clanname;
	private int _clanRank;
	private byte _sex;
	private int _returnstat;

	private int _highLevel;
	private int _bonusStats;
	public boolean isInFantasy = false; // 몽섬리뉴얼
	/** 화룡의 안식처 **/
	public volatile boolean isInValakasBoss = false;
    private volatile boolean m_bIsObserving;
	private boolean _isShowTradeChat = true;
	private boolean _isCanWhisper = true;
	private volatile boolean _isFishing;
	private boolean _isFishingReady = false;
	private boolean _isShowWorldChat = true;
	private volatile boolean _gm;
	private boolean _gmInvis;
	private boolean _isGres = false;
	private boolean _banned;
	private boolean _gresValid;
    // Covers the short interval between a durable item transfer's prepare
    // and the CIO owner's post-COMMIT replay. Does NOT wait for JDBC.
    private volatile int itemTransferBusy;
    private static final AtomicIntegerFieldUpdater<L1PcInstance> ITEM_TRANSFER_BUSY =
            AtomicIntegerFieldUpdater.newUpdater(L1PcInstance.class, "itemTransferBusy");
    private record ItemTransferContinuation(int token, Thread runner) { }
    private volatile ItemTransferContinuation itemTransferContinuation;
    private static final AtomicReferenceFieldUpdater<L1PcInstance, ItemTransferContinuation> ITEM_TRANSFER_CONTINUATION =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, ItemTransferContinuation.class,
                    "itemTransferContinuation");
    private volatile boolean forcedItemTransferRetirement;

    /** Low bit is the existing busy gate; high bits identify its acquisition.
     * Zero is the failed-admission token. No extra per-PC field or lock.
     */
    public int tryReserveItemTransfer() {
        final int state = itemTransferBusy;
        if ((state & 1) != 0 || !acceptsItemTransfer()) return 0;
        final int token = state | 1;
        if (!ITEM_TRANSFER_BUSY.compareAndSet(this, state, token)) return 0;
        if (acceptsItemTransfer()) return token;
        endItemTransfer(token);
        return 0;
    }

    private boolean acceptsItemTransfer() {
        final Object logout = logoutOwner;
        if (logout != null) return logout == Thread.currentThread();
        if (hasBlockingItemTransferContinuation()) return false;
        return !hasItemTransferRetirementFence();
    }

    private boolean hasItemTransferRetirementFence() {
        final CUserSocket session = getNetConnection();
        return forcedItemTransferRetirement || (session != null && session.isRetiringItemTransfers());
    }

    private boolean hasBlockingItemTransferContinuation() {
        final ItemTransferContinuation continuation = itemTransferContinuation;
        return continuation != null && continuation.runner() != Thread.currentThread();
    }

    /** Prevent a concurrent passive private-shop detach from reopening admission. */
    public void fenceForcedItemTransferRetirement() {
        forcedItemTransferRetirement = true;
    }

    /** Durable online transfer admission captures both socket and character epoch. */
    public boolean isItemTransferSession(CUserSocket session, int stamp) {
        return isOriginalItemTransferActor(session, stamp) && session.isConnected()
                && !session.isRetiringItemTransfers() && !forcedItemTransferRetirement;
    }

    private boolean isOriginalItemTransferActor(CUserSocket session, int stamp) {
        return session != null && !isLogoutStarted() && getSessionStamp() == stamp
                && getNetConnection() == session && session.getActiveChar() == this;
    }

    public boolean ownsItemTransferToken(int token) {
        return (token & 1) != 0 && itemTransferBusy == token;
    }

    private boolean isCurrentReplayActor(CUserSocket session, int stamp) {
        return isOriginalItemTransferActor(session, stamp) && CWorld.getInstance().findObject(getId()) == this;
    }

    /** A receipt already reserved by this exact actor may replay while its socket drains. */
    public boolean isItemTransferReplaySession(CUserSocket session, int stamp, int token) {
        return ownsItemTransferToken(token) && isCurrentReplayActor(session, stamp);
    }

    /** Hold teardown across a terminal game effect that runs after releasing the gate. */
    public boolean tryBeginItemTransferContinuation(CUserSocket session, int stamp, int token) {
        if (!isItemTransferReplaySession(session, stamp, token)
                || !ITEM_TRANSFER_CONTINUATION.compareAndSet(this, null, new ItemTransferContinuation(token, null)))
            return false;
        if (isItemTransferReplaySession(session, stamp, token)) return true;
        endItemTransferContinuation(token);
        return false;
    }

    public boolean isItemTransferContinuationSession(CUserSocket session, int stamp, int token) {
        final ItemTransferContinuation continuation = itemTransferContinuation;
        return continuation != null && continuation.token() == token && isCurrentReplayActor(session, stamp);
    }

    /** Only the active terminal-effect runner can admit a nested transfer. */
    public boolean beginRunningItemTransferContinuation(CUserSocket session, int stamp, int token) {
        final ItemTransferContinuation continuation = itemTransferContinuation;
        return continuation != null && continuation.token() == token && continuation.runner() == null
                && isCurrentReplayActor(session, stamp)
                && ITEM_TRANSFER_CONTINUATION.compareAndSet(this, continuation,
                        new ItemTransferContinuation(token, Thread.currentThread()));
    }

    public boolean hasItemTransferContinuation() {
        return itemTransferContinuation != null;
    }

    public void endItemTransferContinuation(int token) {
        ItemTransferContinuation continuation;
        do {
            continuation = itemTransferContinuation;
            if (continuation == null || continuation.token() != token) return;
        } while (!ITEM_TRANSFER_CONTINUATION.compareAndSet(this, continuation, null));
        signalItemTransferFinished();
    }

    public int tryReserveItemTransfer(CUserSocket session, int stamp) {
        if (!isItemTransferSession(session, stamp)) return 0;
        final int token = tryReserveItemTransfer();
        if (token != 0 && !isItemTransferSession(session, stamp)) {
            endItemTransfer(token);
            return 0;
        }
        return token;
    }

    /** Failure callback for an old receipt must never kick a replacement character. */
    public void quarantineItemTransferSession(CUserSocket session, int stamp) {
        if (!isOriginalItemTransferActor(session, stamp)) return;
        session.onItemTransferFinished(this);
        if (!isItemTransferSession(session, stamp)) return;
        try {
            CIOThreadCallback.getInstance().completeSession(session, () -> {
                if (isItemTransferSession(session, stamp)) session.kick();
            }, failure -> {
                if (failure != null) session.closeIfCurrentCharacter(this, stamp);
            });
        } catch (RuntimeException rejected) {
            session.closeIfCurrentCharacter(this, stamp);
        }
    }

    public boolean tryBeginItemTransfer() {
        return tryReserveItemTransfer() != 0;
    }

    /** Release only the exact asynchronous reservation, even across a session change. */
    public void endItemTransfer(int token) {
        if ((token & 1) != 0 && ITEM_TRANSFER_BUSY.compareAndSet(this, token, token + 1))
            signalItemTransferFinished();
    }

    private void signalItemTransferFinished() {
        final CEquipmentTimer timer = equipmentTimer;
        if (timer != null) timer.retireAfterAdmissionFailure();
        final CUserSocket session = getNetConnection();
        if (session != null) session.onItemTransferFinished(this);
    }

    public void endItemTransfer() {
        final int token = itemTransferBusy;
        endItemTransfer(token);
    }

    public boolean isItemTransferBusy() {
        if (hasReservedItemTransfer()) return true;
        final ItemTransferContinuation continuation = itemTransferContinuation;
        if (continuation != null) return continuation.runner() != Thread.currentThread();
        final Object logout = logoutOwner;
        return logout != null ? logout != Thread.currentThread() : hasItemTransferRetirementFence();
    }

    public boolean hasReservedItemTransfer() {
        return (itemTransferBusy & 1) != 0;
    }

    public boolean isTradeResolving() {
        CTrade trade = _trade;
        return trade != null && trade.IsResolving();
    }
	public boolean RootMent1 = true;// 루팅 멘트]
	private volatile boolean noPlayerck2;
	private volatile boolean noPlayerCK;

	public boolean isNoPlayerck2() { return noPlayerck2; }
	public boolean isNoPlayerCK() { return noPlayerCK; }

	public void setNoPlayerck2(boolean value) {
		noPlayerck2 = value;
		CWorld.playerDirectoryStateChanged(this);
	}

	public void setNoPlayerCK(boolean value) {
		noPlayerCK = value;
		CWorld.playerDirectoryStateChanged(this);
	}

    private int observingOriginX;
    private int observingOriginY;
    // Borrowed instance IDs can retain the same terrain across separate leases.
    private Object observingOrigin;
    private volatile int observingGeneration;

	private Timestamp _lastPk;
	private Timestamp _deleteTime;
	
	private int _weightReduction = 0;
	private int _hasteItemEquipped = 0;
	private int m_nMeleePAttackBonus;
	private int m_nRangedPAttackBonus;
	private int m_nMeleePHitBonus;
	private int m_nRangedPHitBonus;
	
	private int _tempCharGfxAtDead;
	private volatile int _fightId;
	private byte _chatCount = 0;
	private long _oldChatTimeInMillis = 0L;

	private int _elixirStats;
	private int _elfAttr;
	private int _expRes;

	private int _onlineStatus;
	private final CTownMembership townMembership = new CTownMembership();
	private int _food;
	private int _partnerId;
	private long _fishingTime;
	private long fishingGeneration;
	private int _dessertId = 0;
	private int _currentWeapon; // 로봇 관련
	private static final int[] KARMA_POINTS = {10_000, 20_000, 100_000, 500_000,
			1_500_000, 3_000_000, 5_000_000, 10_000_000, 15_500_000};
	private static final int MAX_KARMA = KARMA_POINTS[KARMA_POINTS.length - 1];
	private static final AtomicLongFieldUpdater<L1PcInstance> KARMA_STATE =
			AtomicLongFieldUpdater.newUpdater(L1PcInstance.class, "karmaAndReceiptRevision");
	// The CacheD image uses the revision in the high word and signed karma in the low word.
	private volatile long karmaAndReceiptRevision;
	private final CUserInventory _inventory;

	private volatile L1ItemInstance _weapon;
    private volatile int weaponGeneration;
	private L1ItemInstance _secondweapon;
	private volatile CParty _party;
	private volatile L1ChatParty _chatParty;

	private int _cookingId = 0;
	private volatile int _partyType;
	private volatile CTrade _trade;
	private int _tempID;

	private CQuestSystem _quest;


    private static final AtomicReferenceFieldUpdater<L1PcInstance, PlayerPrivateStore> PRIVATE_STORE =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, PlayerPrivateStore.class, "privateStore");
    private volatile PlayerPrivateStore privateStore;

	private volatile long _lastPasswordChangeTime;

	private volatile boolean 무인상점 = false;


	public BookmarkSlot[] getBookMarkArray() {
		return userBookmark.snapshotSlots();
	}

	public BookmarkSlot[] getSpeedBookMarkArray() {
		return userBookmark.snapshotShortcuts();
	}

	private int _markcount;
	private int level_q;
	
	//컬렉션
	private int col_y;
	private int col_m;
	private int col_l;
	private int col_h;
	
	public int getLevel_q() {
		return level_q;
	}
	public void setLevel_q(int leq) {
		level_q = leq;
	}
	//컬렉션
	public int getBcol_y() {
		return col_y;
	}
	public void setBcol_y(int coly) {
		col_y = coly;
	}
	public int getBcol_m() {
		return col_m;
	}
	public void setBcol_m(int colm) {
		col_m = colm;
	}
	public int getBcol_l() {
		return col_l;
	}
	public void setBcol_l(int coll) {
		col_l = coll;
	}
	public int getBcol_h() {
		return col_h;
	}
	public void setBcol_h(int colh) {
		col_h = colh;
	}
	
	public void setMark_count(int i) {
		_markcount = i;
	}

	public int getMark_count() {
		return _markcount;
	}

	public boolean is무인상점() {
		return 무인상점;
	}

	public void set무인상점(boolean c) {
		AttendanceScheduler.getInstance().settle(this);
		무인상점 = c;
		AttendanceScheduler.getInstance().settle(this);
	}

	/** 혈맹버프 **/
	private boolean _clanbuff = false;

	public boolean isClanBuff() {
		return _clanbuff;
	}

	public void setClanBuff(boolean c) {
		_clanbuff = c;
	}

	/** 혈맹버프 **/

	// 생존의외침


    public record PiersSelection(int[] objectIds, int inputEnchant, int adena,
            int rewardId, int rewardEnchant) {
        public int objectIdAt(int index) {
            return index >= 0 && index < objectIds.length ? objectIds[index] : 0;
        }
    }

    private static final AtomicReferenceFieldUpdater<L1PcInstance, PiersSelection> PIERS_SELECTION =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, PiersSelection.class, "piersSelection");
    private transient volatile PiersSelection piersSelection;

    public PiersSelection getPiersSelection() { return piersSelection; }
    public void setPiersSelection(PiersSelection selection) { piersSelection = selection; }
    public void clearPiersSelection(PiersSelection expected) {
        PIERS_SELECTION.compareAndSet(this, expected, null);
    }

	private boolean _magicitem = false;
	private int _magicitemid;



	public boolean 서버다운중 = false;

	private long _npcaction;

	private final CUserBookmark userBookmark;
	public final CUserBookmark getUserBookmark() { return userBookmark; }
    private static final int GUILTY_SECONDS = 30;
    private static final int GUILTY_REMAINING_MASK = 31;
    private static final int GUILTY_VISIBLE = 1 << 5;
    private static final int GUILTY_PHASE_SHIFT = 6;
    private static final long GUILTY_TICK_MS = 1000L;

    // A scheduled phase in monotonic milliseconds and the legacy wire countdown
    // share one published word. Only the creature controller writes these values.
    private volatile long m_nPKTimeStamp;
    private volatile int guiltySessionStamp;
    private long guiltyResendGameTime;
	private volatile CUserSocket _netConnection;
	// Odd: current client world can accept ground sprites. Even: map/world reset.
	private volatile int groundSightEpoch;
	private volatile boolean groundSightRetry;
	private static Logger _log = Logger.getLogger(L1PcInstance.class.getName());

	public L1PcInstance() {
		_creatureController = new CCreatureController(this);
		_regenController = new CRegenController(this);
		_accessLevel = 0;
		_currentWeapon = 0;
		_inventory = new CUserInventory(this);
		userBookmark = new CUserBookmark();
		_quest = new CQuestSystem(this);
		_equipment = new CUserEquipment(this);
	}

	public long get_lastPasswordChangeTime() {
		return _lastPasswordChangeTime;
	}

	public void update_lastPasswordChangeTime() {
		_lastPasswordChangeTime = System.currentTimeMillis();
	}

	private long _lastShellUseTime;

	public long getlastShellUseTime() {
		return _lastShellUseTime;
	}

	public void updatelastShellUseTime() {
		_lastShellUseTime = System.currentTimeMillis();
	}
	
    private long guiltyState() {
        final int session = getSessionStamp();
        if (guiltySessionStamp != session) return 0L;
        final long state = m_nPKTimeStamp;
        return getSessionStamp() == session && !isLogoutStarted() ? state : 0L;
    }

    public boolean IsGuilty() {
        return (guiltyState() & GUILTY_VISIBLE) != 0;
    }

    public int GetGuiltyRemainingTime() {
        return (int) guiltyState() & GUILTY_REMAINING_MASK;
    }

    /** KDA clears the display flag without retiring the active countdown. */
    public void SetGuilty(boolean visible) {
        _creatureController.AddExecutableGuilty(this, false, visible);
    }

    private static void refreshGuilty(L1PcInstance actor) {
        actor._creatureController.AddExecutableGuilty(actor, true, false);
    }

    public void ChangeGuiltyFromController(int session, boolean refresh, boolean visible) {
        if (getSessionStamp() != session || isLogoutStarted()) return;
        if (guiltySessionStamp != session) {
            m_nPKTimeStamp = 0L;
            guiltySessionStamp = session;
            guiltyResendGameTime = 0L;
        }
        final long previous = m_nPKTimeStamp;
        if (!refresh) {
            m_nPKTimeStamp = visible ? previous | GUILTY_VISIBLE : previous & ~((long) GUILTY_VISIBLE);
            return;
        }
        if ((previous & GUILTY_REMAINING_MASK) != 0) {
            m_nPKTimeStamp = (previous & ~((long) GUILTY_REMAINING_MASK)) | GUILTY_SECONDS;
            send_pink_name(GUILTY_SECONDS);
            return;
        }

        m_nPKTimeStamp = GUILTY_VISIBLE | GUILTY_SECONDS;
        try {
            if ((previous & GUILTY_VISIBLE) == 0) send_pink_name(GUILTY_SECONDS);
        } finally {
            if (getSessionStamp() == session && !isLogoutStarted()) {
                guiltyResendGameTime = CGameTime.getTime() + GUILTY_SECONDS + 1L;
                final CIOThreadCallback io = CIOThreadCallback.getInstance();
                final int shard = Math.max(0, io.ownerShardIndex(this));
                scheduleVioletBoy(session, shard, System.nanoTime() / 1_000_000L, GUILTY_TICK_MS);
            }
        }
    }

    public boolean VioletBoyTimerCurrent(int session, long phaseDeadlineMs) {
        if (getSessionStamp() != session || guiltySessionStamp != session || isLogoutStarted()) return false;
        final long state = m_nPKTimeStamp;
        return (state & GUILTY_REMAINING_MASK) != 0 && state >> GUILTY_PHASE_SHIFT == phaseDeadlineMs;
    }

    /** Existing wheel deadline, serialized with all changes and wire notices. */
    public void ProcessVioletBoy(int session, int shard, long phaseDeadlineMs) {
        if (!CServerTimer.ownerSignalsOpen() || !VioletBoyTimerCurrent(session, phaseDeadlineMs)) return;
        final CWorldObject worldActor = CWorld.getInstance().findObject(getId());
        if (worldActor != null && worldActor != this) return;
        final long state = m_nPKTimeStamp;
        final int left = ((int) state & GUILTY_REMAINING_MASK) - 1;
        if (isDead() || left <= 0) {
            clearGuiltyFromController(session);
            return;
        }

        final boolean restoreDisplay = (state & GUILTY_VISIBLE) == 0;
        m_nPKTimeStamp = (state & ~((long) GUILTY_REMAINING_MASK)) | GUILTY_VISIBLE | left;
        try {
            if (restoreDisplay) send_pink_name(left);
            if (guiltyResendGameTime > 0L && CGameTime.getTime() >= guiltyResendGameTime
                    && VioletBoyTimerCurrent(session, phaseDeadlineMs)) {
                guiltyResendGameTime = 0L;
                send_pink_name(left);
            }
        } finally {
            if (VioletBoyTimerCurrent(session, phaseDeadlineMs)) {
                final long now = System.nanoTime() / 1_000_000L;
                // Legacy fixed-rate scheduling decremented once per delivered tick.
                final long delay = GUILTY_TICK_MS - Math.max(0L, now - phaseDeadlineMs) % GUILTY_TICK_MS;
                scheduleVioletBoy(session, shard, now, delay);
            }
        }
    }

    private void scheduleVioletBoy(int session, int shard, long now, long delay) {
        final long phaseDeadlineMs = now + delay;
        m_nPKTimeStamp = (phaseDeadlineMs << GUILTY_PHASE_SHIFT)
                | (m_nPKTimeStamp & (GUILTY_VISIBLE | GUILTY_REMAINING_MASK));
        boolean scheduled = false;
        try {
            scheduled = CIOThreadCallback.getInstance().scheduleVioletBoy(this, session, shard, delay, phaseDeadlineMs);
        } finally {
            if (!scheduled && VioletBoyTimerCurrent(session, phaseDeadlineMs)) clearGuiltyFromController(session);
        }
    }

    private void clearGuiltyFromController(int session) {
        m_nPKTimeStamp = 0L;
        guiltyResendGameTime = 0L;
        if (getSessionStamp() != session || isLogoutStarted()) return;
        SC_PinkName.send(this, getId(), 0);
        if (getSessionStamp() == session && !isLogoutStarted() && m_nPKTimeStamp == 0L)
            SC_PinkName.broadcast(this, getId(), 0);
    }

    public static void OnVioletAction(L1PcInstance target, L1PcInstance attacker) {
        if (target == null || attacker == null || target.getId() == attacker.getId()) return;
        if (attacker.getFightId() == target.getId() || target.getLawful() < 0) return;
        if (!AreaBasedRule.allowsGuiltyFlag(target, attacker, target)) return;
        refreshGuilty(attacker);
    }

    public static void OnVioletAction(L1PcInstance target, L1Character attacker) {
        if (attacker.instanceOf(L1Type.L1TYPE_PC))
            OnVioletAction(target, (L1PcInstance) attacker);
    }

    public static void OnVioletAction(L1Character target, L1PcInstance attacker) {
        if (target.instanceOf(L1Type.L1TYPE_PC))
            OnVioletAction((L1PcInstance) target, attacker);
    }

    public static void OnVioletHelp(L1Character target, L1Character helper) {
        if (!(helper instanceof L1PcInstance helperPc) || !(target instanceof L1PcInstance targetPc)) return;
        if (!targetPc.IsGuilty() || helperPc.getId() == targetPc.getId()) return;
        if (!AreaBasedRule.allowsGuiltyFlag(targetPc, helperPc, helperPc)) return;
        refreshGuilty(helperPc);
    }

	public long getNpcActionTime() {
		return _npcaction;
	}

	public void setNpcActionTime(long flag) {
		_npcaction = flag;
	}

	public boolean isMagicItem() {
		return _magicitem;
	}

	public void setMagicItem(boolean flag) {
		_magicitem = flag;
	}

	public int getMagicItemId() {
		return _magicitemid;
	}

	public void setMagicItemId(int itemid) {
		_magicitemid = itemid;
	}

	public void startObjectAutoUpdate() { 
		nextSessionStamp();
		CInventoryExpiry.getInstance().register(this);
		CIOThreadCallback.getInstance().clearPcState(this);
		CIOThreadCallback.getInstance().registerPc(this);
	}

    private static final AtomicReferenceFieldUpdater<L1PcInstance, CEquipmentTimer> EQUIPMENT_TIMER =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, CEquipmentTimer.class, "equipmentTimer");
    private transient volatile CEquipmentTimer equipmentTimer;

    public boolean startEquipmentTimer(L1ItemInstance item) {
        if (item.getRemainingTime() <= 0) return item.getItem().getMaxUseTime() <= 0;
        if (isLogoutStarted() || getInventory().GetByServerID(item.getId()) != item) return false;
        while (!isLogoutStarted()) {
            final int stamp = _sessionStamp;
            final CEquipmentTimer timer = equipmentTimer;
            if (timer != null) {
                if (timer.isForSession(stamp)) return timer.register(item);
                if (_sessionStamp != stamp) continue;
                timer.cancel();
            } else {
                final CEquipmentTimer created = new CEquipmentTimer(this, stamp);
                if (EQUIPMENT_TIMER.compareAndSet(this, null, created)) return created.register(item);
            }
        }
        return false;
    }

    public void stopEquipmentTimer(L1ItemInstance item) {
        final CEquipmentTimer timer = equipmentTimer;
        if (timer != null) timer.unregister(item);
    }

    public void clearEquipmentTimer(CEquipmentTimer expected) {
        EQUIPMENT_TIMER.compareAndSet(this, expected, null);
    }

    public void stopEquipmentTimer() {
        final CEquipmentTimer timer = EQUIPMENT_TIMER.getAndSet(this, null);
        if (timer != null) timer.cancel();
    }

    public void onChangeExp() {
        CheckChangeExp(true);
    }

    // User::CanBeSeenBy here controls the real name, not presence in the AOI.
    // An undetected invisible PC still needs its object id and invisible flag.
    private boolean CanBeSeenBy(L1PcInstance viewer) {
        return IsSightAlly(viewer) || viewer.canDetectInvisible();
    }

    private boolean IsSightAlly(L1PcInstance viewer) {
        final CParty party = getParty();
        final int clanId = getClanid();
        return (party != null && party.isMember(viewer))
                || (clanId != 0 && clanId == viewer.getClanid());
    }

    // Use the same presentation policy on entry and on an in-place visibility change.
    // Only onPerceive admits a new known object and emits the extra sight notices.
    private boolean SendInSight(L1PcInstance viewer) {
        if (viewer == null || viewer == this || isGmInvis()) return false;
        final CUserSocket client = viewer.getNetConnection();
        final int mapId = viewer.getMapId();
        if (viewer.is_combat_field()) {
            if (isGm() || viewer.isGm()) return SC_WorldPutObject.get(client, this);
            final boolean ally = get_current_combat_team_id() == viewer.get_current_combat_team_id();
            return SC_WorldPutObject.get(client, this, ally ? "   \\aJ아군" : "   \\f3적군", ally);
        }
        if (mapId == 5554) {
            if (isGm() || viewer.isGm()) return SC_WorldPutObject.get(client, this);
            return SC_WorldPutObject.get(client, this, "ID비공개", false);
        }
        if ((SC_WorldPutObject.IS_PRESENTATION_MARK && mapId >= 1708 && mapId <= 1710)
                || (mapId >= 12852 && mapId <= 12862)
                || mapId == 521 || mapId == 522 || mapId == 400) {
            final L1Clan clan = viewer.getClan();
            return SC_WorldPutObject.get(client, this, clan != null && clan == getClan());
        }
        if (isInvisble() && CanBeSeenBy(viewer)) {
            return SC_WorldPutObject.getDetectedInvis(client, this);
        }
        return SC_WorldPutObject.get(client, this);
    }

	@Override
	public void onPerceive(L1PcInstance pc) {
	    if (!SendInSight(pc)) return;
	    pc.addKnownObject(this);

	    if (pc.IsGuilty()) {
	        SC_PinkName.send(pc, pc.getId(), pc.GetGuiltyRemainingTime());
	    }

	    if (IsGuilty()) {
	        SC_PinkName.send(pc, getId(), GetGuiltyRemainingTime());
	    }

        final var shop = privateStoreState();
	    if (shop.open()) {
	        SC_DoActionShop.send(pc, getId(), ActionCodes.ACTION_Shop, shop.chat());
	    }

	    if (isFishing()) {
	        SC_Fishing.send(pc, getId(), ActionCodes.ACTION_Fishing, _fishingX, _fishingY);
	    }

	    if (isCrown()) {
	        L1Clan clan =
	                CWorld.getInstance()
	                        .getClan(getClanid());

	        if (clan != null) {
	            if (getId() == clan.getLeaderId()
	                    && clan.getCastleId() != 0) {

	                SC_CastleMaster.send(pc, clan.getCastleId(), getId());
	            }
	        }
	    }

	    CParty party = getParty();

	    if (party != null
	            && party.isMember(pc)) {

	        party.handshakePartyMemberStatus(
	                this,
	                pc);
	    }
	}

	
	private void sendVisualEffect() {
		int poisonId = 0;
		if (getPoison() != null) {
			poisonId = getPoison().getEffectId();
		}
		if (getParalysis() != null) {
			poisonId = getParalysis().getEffectId();
		}
		if (poisonId != 0) {
			SC_Poison.send(this, getId(), poisonId);
			SC_Poison.broadcast(this, getId(), poisonId);
		}
	}

	public void sendClanMarks() {
		if (getClanid() != 0) {
			L1Clan clan = CWorld.getInstance().getClan(getClanid());
			if (clan != null) {
				if (isCrown() && getId() == clan.getLeaderId() && clan.getCastleId() != 0) {
					SC_CastleMaster.send(this, clan.getCastleId(), getId());
				}
			}
		}
	}

	public void sendVisualEffectAtLogin() {
		sendVisualEffect();
	}

	public void sendVisualEffectAtTeleport() {
		sendVisualEffect();
	}

	@Override
	public void setCurrentHp(int i) {
		if (getCurrentHp() == i)
			return;

		super.setCurrentHp(i);
		sendVitalUpdate(VITAL_HP);
		if (isInParty()) {
			// TODO 파티 프로토
			getParty().refreshPartyMemberStatus(this);
		}
	}

    // User::ParamChanged. Only the synchronous skill owner can defer these
    // snapshots. HP/MP, icons, messages and game-state changes stay immediate.
    public static final int PCB_DEFENSE = 1, PCB_MAGIC = 2, PCB_USER = 4;
    private transient volatile Thread m_paramOwner;
    private static final AtomicReferenceFieldUpdater<L1PcInstance, Thread> PARAM_OWNER =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, Thread.class, "m_paramOwner");
    private transient int m_nParamChanged, m_paramSession;

    /** Nested stops and reapplications share the outermost publication. */
    public final CUserSocket BeginParamChange() {
        if (m_paramOwner != null) return null;
        final int stamp = getSessionStamp();
        final CUserSocket session = getNetConnection();
        if (session == null || !session.isCurrentCharacter(this) || isLogoutStarted()) return null;
        if (!PARAM_OWNER.compareAndSet(this, null, Thread.currentThread())) return null;
        m_paramSession = stamp;
        return session;
    }

    public final boolean ParamChanged(int mask) {
        if (m_paramOwner != Thread.currentThread()) return false;
        m_nParamChanged |= mask;
        return true;
    }

    public final void EndParamChange(CUserSocket session) {
        if (session == null || m_paramOwner != Thread.currentThread()) return;
        final int stamp = m_paramSession;
        final int changed = m_nParamChanged;
        m_nParamChanged = 0;
        m_paramOwner = null;
        for (int bits = changed; bits != 0; bits &= bits - 1) {
            if (stamp != getSessionStamp() || !session.isCurrentCharacter(this) || isLogoutStarted()) return;
            try {
                switch (Integer.lowestOneBit(bits)) {
                    case PCB_DEFENSE -> SC_OwnCharAttrDef.send(this);
                    case PCB_MAGIC -> SC_SPMR.send(this);
                    case PCB_USER -> SC_OwnCharStatus.send(this);
                }
            } catch (RuntimeException failure) {
                statNoticeFailed("ParamChanged", failure);
            }
        }
    }

    private static final int VITAL_HP = 1, VITAL_MP = 2, VITAL_PARTY = 4;
    private volatile int pendingVitalPublication;
    private static final AtomicIntegerFieldUpdater<L1PcInstance> PENDING_VITAL_PUBLICATION =
            AtomicIntegerFieldUpdater.newUpdater(L1PcInstance.class, "pendingVitalPublication");

    private void sendVitalUpdate(int mask) {
        sendVitalUpdate(getNetConnection(), mask);
    }

    private void sendVitalUpdate(CUserSocket session, int mask) {
        if (session == null || mask == 0) return;
        int failed = 0;
        if ((mask & VITAL_HP) != 0) {
            try {
                if (!SC_HpUpdate.send(session, getCurrentHp(), getMaxHp())) failed |= VITAL_HP;
            } catch (RuntimeException failure) {
                failed |= VITAL_HP;
                _log.log(Level.WARNING, "HP status publication failed: " + getId(), failure);
            }
        }
        if ((mask & VITAL_MP) != 0) {
            try {
                if (!SC_MpUpdate.send(session, getCurrentMp(), getMaxMp())) failed |= VITAL_MP;
            } catch (RuntimeException failure) {
                failed |= VITAL_MP;
                _log.log(Level.WARNING, "MP status publication failed: " + getId(), failure);
            }
        }
        if (failed != 0 && getNetConnection() == session && session.ownsReadyGameSession()
                && session.getActiveChar() == this && !isLogoutStarted()) {
            int before;
            do {
                before = pendingVitalPublication;
                if ((before & failed) == failed) break;
            } while (!PENDING_VITAL_PUBLICATION.compareAndSet(this, before, before | failed));
        }
    }

    /** Existing User timer retries only failed vital frames, using the newest values. */
    public final void RetryVitalPublication() {
        if (pendingVitalPublication == 0 || isLogoutStarted()) return;
        final CUserSocket session = getNetConnection();
        if (session == null || !session.ownsReadyGameSession() || session.getActiveChar() != this) return;
        sendVitalUpdate(session, PENDING_VITAL_PUBLICATION.getAndSet(this, 0));
    }

    /** Publish changed limits after validation; never write current HP/MP back. */
    public final void PublishVitalChanges(boolean hp, boolean mp) {
        SendStatusUpdate(hp, mp);
    }

    /** Return the lanes handled by this validation only, including frames queued for retry. */
    public final int SendStatusUpdate(boolean hp, boolean mp) {
        if (!hp && !mp) return 0;
        final CUserSocket session = getNetConnection();
        if (session == null || !session.ownsReadyGameSession() || session.getActiveChar() != this) return 0;
        final int mask = (hp ? VITAL_HP : 0) | (mp ? VITAL_MP : 0);
        sendVitalUpdate(session, mask);
        return SendPartyStatusUpdate(mask);
    }

    public final int SendPartyStatusUpdate(int mask) {
        if ((mask & VITAL_PARTY) != 0) return mask;
        try {
            final CParty party = getParty();
            if (party != null) {
                party.refreshPartyMemberStatus(this);
                return mask | VITAL_PARTY;
            }
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Party vital publication failed: " + getId(), failure);
        }
        return mask;
    }

    /** Keep explicit refresh and pre-ready login frames when validation did not send them. */
    public final void SendUserHPInfo(int handled) {
        if ((handled & VITAL_HP) == 0) sendVitalUpdate(VITAL_HP);
    }

    public final void SendUserMPInfo(int handled) {
        if ((handled & VITAL_MP) == 0) sendVitalUpdate(VITAL_MP);
    }

    /** Add only the previously clipped part; retain any damage or cost during world entry. */
    public void restoreLoginVitalOverflow(int hp, int mp) {
        if (isDead() || getCurrentHp() <= 0 || (hp == 0 && mp == 0)) return;
        if (hp > 0 && changeHpAtomic(hp) >= 0)
            sendVitalUpdate(VITAL_HP);
        if (mp > 0) {
            restoreLoginMpOverflow(mp);
            sendVitalUpdate(VITAL_MP);
        }
        if (isInParty()) getParty().refreshPartyMemberStatus(this);
    }

	@Override
	public void setCurrentMp(int i) {
		if (getCurrentMp() == i)
			return;
		if (isGm())// 원본
			i = getMaxMp();


		super.setCurrentMp(i);
		sendVitalUpdate(VITAL_MP);
		if (isInParty()) {
			// TODO 파티 프로토
			getParty().refreshPartyMemberStatus(this);
		}
	}

    @Override
    public int drainWeaponProcMp(int amount) {
        if (isGm() || isLogoutStarted() || get_teleport()) return 0;
        final int drained = super.drainWeaponProcMp(amount);
        if (drained > 0) publishManaDrain();
        return drained;
    }

    private void publishManaDrain() {
        sendVitalUpdate(VITAL_MP);
        if (isInParty()) getParty().refreshPartyMemberStatus(this);
    }

	@Override
	public CUserInventory getInventory() {
		return _inventory;
	}



	public boolean isGmInvis() {
		return _gmInvis;
	}

	public void setGmInvis(boolean flag) {
		_gmInvis = flag;
	}


	public int getCurrentWeapon() {
		return _currentWeapon;
	}

	public void setCurrentWeapon(int i) {
		_currentWeapon = i;
	}


	public int getType() {
		return _type;
	}

	public void setType(int i) {
		_type = i;
        ValidateParameters(VB_MDEFEND);
	}

	public short getAccessLevel() {
		return _accessLevel;
	}

	public void setAccessLevel(short i) {
		_accessLevel = i;
	}

	public int getClassId() {
		return _classId;
	}

	public void setClassId(int i) {
		_classId = i;
		if (!EClassesType.isKnownGfx(i)) throw new IllegalArgumentException();
		if (focusWaveLevel != 0 && !isElf()) removeSkillEffect(L1SkillId.FOCUS_WAVE);
		ValidateParameters(VB_PDEFEND);
	}

	@Override
	public int getExp() {
		return _exp;
	}

	@Override
	public void setExp(int i) {
		_exp = i;
	}

    public static final int BUILDER_EXP = -1, BUILDER_HP = -2, BUILDER_MP = -3;
    public static final int BUILDER_AC = -4, BUILDER_MR = -5, BUILDER_HIT = -6, BUILDER_DAMAGE = -7;

    /** Live GM edits use the same controller and user-state lock as normal growth. */
    public boolean ApplyBuilderParameter(int parameter, int value) {
        final CUserSocket session = getNetConnection();
        final int stamp = getSessionStamp();
        if (!isItemTransferSession(session, stamp) || !session.ownsReadyGameSession()) return false;
        lockUserState();
        try {
            if (!isItemTransferSession(session, stamp) || !session.ownsReadyGameSession()
                    || statInvestmentBlocked() || CacheD.getInstance().hasPendingOwnerApply(getId())
                    || CacheD.getInstance().isOwnerPersistenceBlocked(getId())) return false;
            if (parameter == BUILDER_EXP) {
                if (value < 0 || value > ExpTable.MAX_EXP) return false;
                _exp = value;
                onChangeExp();
            } else if (parameter == BUILDER_HP || parameter == BUILDER_MP) {
                if (value < (parameter == BUILDER_HP ? 1 : 0) || value > 32767) return false;
                if (parameter == BUILDER_HP) {
                    addBaseMaxHp((short) (value - getBaseMaxHp()), false);
                    setCurrentHp(getMaxHp());
                } else {
                    addBaseMaxMp(value - getBaseMaxMp(), false);
                    setCurrentMp(getMaxMp());
                }
                PublishVitalChanges(parameter == BUILDER_HP, parameter == BUILDER_MP);
            } else if (parameter >= BUILDER_DAMAGE && parameter <= BUILDER_AC) {
                switch (parameter) {
                    case BUILDER_AC -> addAc(value - getAc());
                    case BUILDER_MR -> AddMDefend(value - GetMDefend());
                    case BUILDER_HIT -> addHitup((short) (value - getHitup()));
                    case BUILDER_DAMAGE -> addDmgup((short) (value - getDmgup()));
                }
                SC_OwnCharAttrDef.send(this);
                SC_SPMR.send(this);
                SC_OwnCharStatus.send(this);
                RenewStat();
                return true; // As before, temporary combat overrides are not saved.
            } else {
                if (value < 0 || value > 127) return false;
                switch (parameter) {
                    case SC_CHAR_STAT.Stat_Str -> SetStatStr(value);
                    case SC_CHAR_STAT.Stat_Con -> SetStatCon(value);
                    case SC_CHAR_STAT.Stat_Dex -> SetStatDex(value);
                    case SC_CHAR_STAT.Stat_Int -> SetStatInt(value);
                    case SC_CHAR_STAT.Stat_Wis -> SetStatWis(value);
                    case SC_CHAR_STAT.Stat_Cha -> SetStatCha(value);
                    default -> { return false; }
                }
                NotifyPermanentStat(parameter);
            }
            SC_OwnCharStatus.send(this);
            RenewStat();
            // Existing save admission; do not claim DB completion when a receipt is pending.
            builderParameterSavePending = true;
            try {
                if (saveIfReady()) builderParameterSavePending = false;
            } catch (RuntimeException failure) {
                _log.log(Level.WARNING, "GM parameter save deferred: " + getId(), failure);
            }
            return true;
        } finally {
            unlockUserState();
        }
    }

    private volatile boolean builderParameterSavePending;

    public void RetryBuilderParameterSave() {
        if (!builderParameterSavePending || isLogoutStarted()) return;
        if (CacheD.getInstance().hasPendingOwnerApply(getId())
                || CacheD.getInstance().isOwnerPersistenceBlocked(getId())) return;
        try {
            if (saveIfReady()) builderParameterSavePending = false;
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Deferred GM parameter save failed: " + getId(), failure);
        }
    }

	public synchronized int getReturnStat() {
		return _returnstat;
	}

	public synchronized void setReturnStat(int i) {
		_returnstat = i;
	}

	private void notifyPlayersLogout(Collection<L1PcInstance> playersArray) {
		try (var sharedRemove = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
		        SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
		for (L1PcInstance player : playersArray) {
			if (player == null) {
				continue;
			}

			if (player.knownsObject(this)) {
				player.removeKnownObject(this);

				l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedRemove, player);
			}
		}
		} catch (RuntimeException noticeFailure) {
            java.util.logging.Logger.getLogger(L1PcInstance.class.getName()).log(
                    java.util.logging.Level.WARNING, "Logout remove-object notice failed", noticeFailure);
        }
	}

	public void quitGame() {
		try {		
			remove_companion();
		} catch (Exception e) {
		}
		if (!(noPlayerCK || noPlayerck2)) {

			SwingUtilities.invokeLater(() -> {
				try {
					chocco.count -= 1;
					chocco.label2.setText(" " + chocco.count);
					chocco.userlist.remove(getName());
				} catch (Throwable ignore) {}
			});

		}

		try {
			if (isFishing()) {
				CFishingController.getInstance().EndFishing(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}

		try {
			if (L1HauntedHouse.getInstance().isMember(this)) {
				if (getMapId() == 5140) {
					L1HauntedHouse.getInstance().clearBuff(this);
				}

				L1HauntedHouse.getInstance().removeMember(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		try {
			final L1Racing racing = L1Racing.getInstance();
			if (racing.isMember(this)) {
				try {
					if (getMapId() == racing.getMapId()) L1HauntedHouse.getInstance().clearBuff(this);
				} finally {
					racing.removeMember(this);
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		try {
			// 사망하고 있으면(자) 거리에 되돌려, 공복 상태로 한다
			if (isDead()) {
				final CSetting settings = CSetting.getInstance();
				final long point = settings.GetEscapePoint(this);
				CWorld.setPlayerExitPosition(this, settings.GetRestartX(point), settings.GetRestartY(point),
						settings.GetRestartMap(point));
				setCurrentHp(getLevel());
				set_food(39); // 10%
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		// 트레이드를 중지한다
		try {
			if (getTradeID() != 0) { // 트레이드중
				CTradeManager.getInstance().CancelTrade(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		// 결투중
		try {
			if (getFightId() != 0) {
				L1PcInstance fightPc = (L1PcInstance) CWorld.getInstance().findObject(getFightId());
				if (fightPc != null) {
					fightPc.setFightId(0);
					SC_PacketBox.send(fightPc, SC_PacketBox.MSG_DUEL, 0, 0);
				}
				setFightId(0);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
        try { l1j.server.server.model.CPartyRoomRegistry.inst().Unregister(this); }
        catch (RuntimeException failure) { _log.log(Level.WARNING, "Party notice cleanup failed", failure); }
		// 파티를 빠진다
		try {
			final CParty party = getParty();
			if (party != null) {
				party.leaveMember(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		// 채팅파티를 빠진다
		try {
			final L1ChatParty chatParty = getChatParty();
			if (chatParty != null) {
				chatParty.leaveMember(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		try {
			if (L1HauntedHouse.getInstance().isMember(this)) {
				L1HauntedHouse.getInstance().removeMember(this);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		// 애완동물을 월드 MAP상으로부터 지운다

		try {
			Object[] petList = getPetList().values().toArray();
			for (Object petObject : petList) {
				// 서먼
				if (petObject instanceof L1SummonInstance) {
					L1SummonInstance summon = (L1SummonInstance) petObject;
					summon.onDeath(null);
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		// 마법인형을 월드 맵상으로부터 지운다
		try {
			L1DollInstance doll = null;
			for (Object dollObject : getDollList().values()) {
				doll = (L1DollInstance) dollObject;
				doll.deleteDoll(false);
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		try {
			L1FollowerInstance follower = null;
			for (Object followerObject : getFollowerList().values()) {
				if (followerObject == null)
					continue;
				follower = (L1FollowerInstance) followerObject;
				follower.onOwnerLogout();
			}
		} catch (Exception e) {
			e.printStackTrace();
		}

		try {
			UserMonsterBookDB.out(this);
		} catch (Exception e) {
			e.printStackTrace();
		}

		// Buff persistence failure must not retain live skill timers on a disconnected PC.
		try { CharBuffTable.SaveBuff(this); }
		catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout buff persistence failed: " + getId(), e); }
		try { clearSkillEffectTimer(); }
		catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout skill timer cleanup failed: " + getId(), e); }
		try {
			for (L1ItemInstance item : getInventory().getItems()) {
				if (item == null)
					continue;
				if (item.getCount() <= 0) {
					getInventory().Pop(item);
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		try{
		L1ItemInstance invisItem = this.getInventory().GetFirstEquippedItemByClassID(20077);
		L1ItemInstance invisItem2 = this.getInventory().GetFirstEquippedItemByClassID(120077);
		if(invisItem != null){
			this.setGmInvis(false);
			UnequipItem(invisItem);
		}else if(invisItem2 != null){
			this.setGmInvis(false);
			UnequipItem(invisItem2);
		}
		}  catch (Exception e) {
			e.printStackTrace();
		}
		try{
			L1CardCollection.out(this);
			}  catch (Exception e) {
				e.printStackTrace();
		}
        stopAllRegenerations();
		// 온라인 상태를 OFF로 해, DB에 캐릭터 정보를 기입한다
		setOnlineStatus(0);


        synchronized (_autoSaveLifecycleLock) {
            if (!CacheD.getInstance().isOwnerPersistenceBlocked(getId())) {
                try {
                    if (!saveIfReady()) _log.severe("Logout character save deferred: " + getId());
                }
                catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout character save admission failed: " + getId(), e); }
                try { saveInventory(); }
                catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout item save admission failed: " + getId(), e); }
            }
        }
        // Bookmark mutations are durable receipts at request time; never overwrite them on logout.
	}

    private static final Object LOGOUT_COMPLETE = new Object();
    private static final AtomicReferenceFieldUpdater<L1PcInstance, Object> LOGOUT_OWNER =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, Object.class, "logoutOwner");
    private volatile Object logoutOwner;
    private static final AtomicReferenceFieldUpdater<L1PcInstance, CLootPlayer> LOOT_PLAYER =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, CLootPlayer.class, "lootPlayer");
    private transient volatile CLootPlayer lootPlayer;

    public final CLootPlayer lootPlayer() {
        final CLootPlayer current = lootPlayer;
        if (current != null) return current;
        final CLootPlayer created = new CLootPlayer(this);
        if (!LOOT_PLAYER.compareAndSet(this, null, created)) return lootPlayer;
        // A queued combat event may first use the handle after logout has completed.
        if (isLogoutComplete()) created.retire(this);
        return created;
    }

	// Serializes in-flight periodic snapshots with logout's final persistence.
	private final Object _autoSaveLifecycleLock = new Object();
	public final Object autoSaveLifecycleLock() { return _autoSaveLifecycleLock; }
	public boolean isLogoutStarted() {
		return logoutOwner != null;
	}

    /** True only after all PC logout finally/teardown steps have finished. */
    public boolean isLogoutComplete() { return logoutOwner == LOGOUT_COMPLETE; }

	private boolean claimLogout() {
		if (m_tReportedTime != 0L) {
			synchronized (this) {
				settleReportReuse();
				return LOGOUT_OWNER.compareAndSet(this, null, Thread.currentThread());
			}
		}
		return LOGOUT_OWNER.compareAndSet(this, null, Thread.currentThread());
	}

	public void logout() {
        final CUserSocket session = getNetConnection();
        if (session != null && session.requiresTransportLogout(this)) {
            session.kickAndLogout(this, getSessionStamp());
            return;
        }
        if (!claimLogout()) return;
        _dtInfo.endSession();
        try {
            l1j.server.server.datatables.CFriendsDb.getInstance().ReleaseFriends(getId(), getCacheDSessionEpoch());
        } catch (RuntimeException e) {
            _log.log(Level.WARNING, "Logout friend cache release failed: " + getId(), e);
        }
        CWorld.playerDirectoryStateChanged(this);
        abandonTeleport();
        try {
            AttendanceScheduler.getInstance().settleBeforeSave(this);
            try { l1j.server.server.model.CReplyChecker.FinishWaitingReplyByRequester(this); }
            catch (RuntimeException e) { _log.log(Level.WARNING, "Logout waiting reply cleanup failed: " + getId(), e); }
            suspendGroundSight();
            try {
                final CUserSocket warehouseSession = getNetConnection();
                if (warehouseSession != null) warehouseSession.ClearWarehouseViewFor(this);
            } catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout warehouse view release failed: " + getId(), e); }
            try { CInventoryExpiry.getInstance().unregister(this); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout expiry unregister failed: " + getId(), e); }
            // Optional teardown/persistence steps must not suppress each other.
            try { remove_companion(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout companion release failed: " + getId(), e); }
            if (getAccount() != null) {
                try { getAccount().updateBlessOfAin(); }
                catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout blessing save failed: " + getId(), e); }
                try { getAccount().updateLastLogOut(); }
                catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout timestamp save failed: " + getId(), e); }
            }
            try { DungeonTimeProgressLoader.update(this); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout dungeon time save failed: " + getId(), e); }
            try {
                if (!is무인상점()) {
                    SC_ATTENDANCE_USER_DATA_EXTEND userData = getAttendanceData();
                    if (userData != null) {
                        AttendanceScheduler.getInstance().settleBeforeSave(this);
                        try { SC_ATTENDANCE_USER_DATA_EXTEND.update(getAccountName(), userData); }
                        finally { setAttendanceData(null); }
                    }
                }
            } catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout attendance save failed: " + getId(), e); }
            try {
                if (is_combat_field()) {
                    CombatObserver observer = CombatLoadManager.getInstance()
                            .get_current_observer(get_current_combat_id());
                    if (observer != null) observer.remove(this);
                }
            } catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout combat observer failed: " + getId(), e); }
            try { RankUserLoader.getInstance().offUser(this); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout rank index failed: " + getId(), e); }
            try { RaidSpace.getInstance().getBackPc(this); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout raid space failed: " + getId(), e); }
            try {
                if (!CacheD.getInstance().isOwnerPersistenceBlocked(getId()) && !CDB.SaveCharacterSlotInfo(this))
                    _log.warning("Logout slot item save deferred: " + getId());
            }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout slot item save rejected: " + getId(), e); }
        } finally {
            // Session/world ownership must not depend on the DB submit capacity.
            try { quitGame(); }
            catch (RuntimeException e) {
                _log.log(Level.SEVERE, "Logout final save failed: " + getId(), e);
                try { stopAllRegenerations(); }
                catch (RuntimeException cleanup) { _log.log(Level.SEVERE, "Logout regeneration cleanup failed: " + getId(), cleanup); }
            }
            try {
                final L1Clan clan = getClan();
                if (clan != null)
                    l1j.server.server.model.inventory.warehouse.WarehouseManager.getInstance()
                            .releaseOfflineClanWarehouse(clan);
            } catch (RuntimeException e) {
                _log.log(Level.SEVERE, "Logout clan warehouse cleanup failed: " + getId(), e);
            }
            try { CacheD.getInstance().requestCharacterItemOwnerRelease(getId(), getCacheDSessionEpoch()); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout CacheD owner release failed: " + getId(), e); }
            final CWorld world = CWorld.getInstance();
            try { notifyPlayersLogout(getKnownPlayers()); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout known players notify failed: " + getId(), e); }
            try { world.leaveAndRemoveObject(this); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout world removal failed: " + getId(), e); }
            try { notifyPlayersLogout(world.getRecognizePlayer(this)); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout visible players notify failed: " + getId(), e); }
            try { _slotChange.ReleaseInventorySlotIndex(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout slot cleanup failed: " + getId(), e); }
            try { _inventory.clearItems(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout inventory cleanup failed: " + getId(), e); }
            // Retire only warehouses leased by this restored session.
            final long warehouseLease = warehouseCacheLease;
            if (warehouseLease != 0L) {
                try {
                    l1j.server.server.model.inventory.warehouse.WarehouseManager.getInstance()
                            .releaseSessionWarehouses(getAccountName(), getName(), warehouseLease);
                } catch (RuntimeException e) {
                    _log.log(Level.SEVERE, "Logout warehouse cache release failed: " + getId(), e);
                }
            }
            try { removeAllKnownObjects(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout known objects cleanup failed: " + getId(), e); }
            try { stopReportReuse(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout report timer failed: " + getId(), e); }
            try { stopEquipmentTimer(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout equipment timer failed: " + getId(), e); }
            try { stopEinhasadTimer(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout Einhasad timer failed: " + getId(), e); }
            try { setDead(true); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout dead state failed: " + getId(), e); }
            try { setNetConnection(null); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout client reference failed: " + getId(), e); }
            try { addAc(1); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout AC cleanup failed: " + getId(), e); }
            try { dispose(); }
            catch (RuntimeException e) { _log.log(Level.SEVERE, "Logout dispose failed: " + getId(), e); }
            logoutOwner = LOGOUT_COMPLETE;
            final CLootPlayer contributor = lootPlayer;
            if (contributor != null) contributor.retire(this);
            if (session != null) session.onItemTransferFinished(this);
        }
	}

	/**
	 * 중복 코드를 줄이기 위해 Regen 정지 함수들을 묶어주는 예시
	 */
	public void stopAllRegenerations() {
		try { CIOThreadCallback.getInstance().unregisterPc(this);  } catch (Throwable ignore) {}
		if (this.getNetConnection() != null) {
			Account acc = this.getNetConnection().getAccount();
			if (acc != null) {
				try { acc.updateTam(); } catch (Throwable ignore) {}
				try { acc.invalidateTamCache(); } catch (Throwable ignore) {}
			}
		}

        
	}
    /** Persist the attendance snapshot before handing the account to another PC. */
    public void savePrivateStoreAttendance() {
        AttendanceScheduler.getInstance().settleBeforeSave(this);
        final SC_ATTENDANCE_USER_DATA_EXTEND data = getAttendanceData();
        if (data != null) SC_ATTENDANCE_USER_DATA_EXTEND.update(getAccountName(), data);
    }

    /** Only session-owned resources are retired. Never clear sale items, world
     * identity, CacheD owner epoch, equipment effects or the merchant's listings.
     */
    public void releasePrivateStoreSessionResources() {
        stopAllRegenerations();
        stopReportReuse();
        stopEinhasadTimer();
        try { l1j.server.server.model.CReplyChecker.FinishWaitingReplyByRequester(this); }
        catch (RuntimeException e) { _log.log(Level.WARNING, "Offline shop reply cleanup failed", e); }
        try { CInventoryExpiry.getInstance().unregister(this); }
        catch (RuntimeException e) { _log.log(Level.WARNING, "Offline shop expiry cleanup failed", e); }
        try { InvalidateWarehouseAccess(); }
        catch (RuntimeException e) { _log.log(Level.WARNING, "Offline shop warehouse view cleanup failed", e); }
        final long lease = warehouseCacheLease;
        if (lease != 0L) {
            try {
                l1j.server.server.model.inventory.warehouse.WarehouseManager.getInstance()
                        .releaseSessionWarehouses(getAccountName(), getName(), lease);
            } catch (RuntimeException e) { _log.log(Level.WARNING, "Offline shop warehouse cache cleanup failed", e); }
        }
        suspendGroundSight();
        try { removeAllKnownObjects(); }
        catch (RuntimeException e) { _log.log(Level.WARNING, "Offline shop known-object cleanup failed", e); }
        setAttendanceData(null);
    }

	public CUserSocket getNetConnection() {
		return _netConnection;
	}

    // A detached merchant keeps the session timestamp, never the account or socket.
    private volatile long m_nStoreLastActive;

    public long GetLastActiveTime() {
        final CUserSocket socket = getNetConnection();
        if (socket == null) return m_nStoreLastActive;
        final Account account = socket.getAccount();
        final String login = getAccountName();
        if (account == null || login == null || !login.equalsIgnoreCase(account.getName())) return 0L;
        final java.sql.Timestamp last = account.getLastActive();
        return last == null ? 0L : last.getTime();
    }

	public void setNetConnection(CUserSocket clientthread) {
        final CUserSocket previous = _netConnection;
        if (previous != clientthread) {
            suspendGroundSight();
            m_nStoreLastActive = clientthread == null && isPrivateShop() ? GetLastActiveTime() : 0L;
        }
		_netConnection = clientthread;
        if (previous != clientthread) {
            CWorld.playerDirectoryStateChanged(this);
            retireBossTeleportInvitation();
        }
		if (previous != null && previous != clientthread) {
            if (!isLogoutStarted()) _dtInfo.detachShop();
            previous.onItemTransferFinished(this);
            previous.clearNpcShopViewFor(this);
            previous.ClearWarehouseViewFor(this);
        }
	}

    public void InvalidateWarehouseAccess() {
        final CUserSocket session = getNetConnection();
        if (session != null) {
            session.clearNpcShopViewFor(this);
            session.ClearWarehouseViewFor(this);
        }
    }

    public void CheckWarehouseRange() {
        final CUserSocket session = getNetConnection();
        if (session != null) {
            session.checkNpcShopRange(this);
            session.CheckWarehouseRange(this);
        }
    }

	public int groundSightEpoch() { return groundSightEpoch; }

	public void markGroundSightRetry() { groundSightRetry = true; }

	public boolean needsGroundSightRepair() {
		return (groundSightEpoch & 1) != 0 && groundSightRetry && !isLogoutStarted();
	}

	public boolean suspendGroundSight() {
		final int epoch = groundSightEpoch;
		if ((epoch & 1) == 0) return false;
		groundSightEpoch = epoch + 1;
		return true;
	}

	public void resumeGroundSight() {
		if (isLogoutStarted() || getNetConnection() == null) return;
		final int epoch = groundSightEpoch;
		if ((epoch & 1) == 0) {
			// Old session/world entries must not suppress the new client's sprites.
			final List<CWorldObject> groundScan = borrowKnownObjects();
			try {
				for (int i = 0, n = groundScan.size(); i < n; i++) {
					final CWorldObject known = groundScan.get(i);
					if (known instanceof L1ItemInstance) removeKnownObject(known);
				}
			} finally {
				releaseKnownObjects(groundScan);
			}
			groundSightRetry = false;
			groundSightEpoch = epoch + 1;
		}
		getCreatureController().RefreshSight();
	}

	public boolean isInParty() {
		return getParty() != null;
	}

	public CParty getParty() {
		return _party;
	}

	public void setParty(CParty p) {
		_party = p;
	}

	public boolean isInChatParty() {
		return getChatParty() != null;
	}

	public L1ChatParty getChatParty() {
		return _chatParty;
	}

	public void setChatParty(L1ChatParty cp) {
		_chatParty = cp;
	}

	public int getPartyType() {
		return _partyType;
	}

	public void setPartyType(int partyType) {
		_partyType = partyType;
	}

    public CTrade GetTrade() { return _trade; }

    /** Set only by CTradeManager under its registry monitor. */
    public void SetTrade(CTrade trade) { _trade = trade; }

    public int getTradeID() {
        CTrade trade = _trade;
        return trade == null ? 0 : trade.GetID();
    }

	public int getTempID() {
		return _tempID;
	}

	public void setTempID(int tempID) {
		_tempID = tempID;
	}

	public boolean isGres() {
		return _isGres;
	}

	public void setGres(boolean flag) {
		_isGres = flag;
	}

	public boolean isAutoClanjoin() {
		return false;
	}

    public PlayerPrivateStore.State privateStoreState() {
        final PlayerPrivateStore store = privateStore;
        return store == null ? PlayerPrivateStore.initialState() : store.snapshot();
    }

    public void openPrivateStore(ArrayList<DynamicShopItem> sells, ArrayList<DynamicShopItem> buys, byte[] chat) {
        privateStoreForOpen().open(sells, buys, chat, false,
                () -> DynamicShopStorage.replacePlayerListings(this, sells, buys));
        AppCenterService.privateShopChanged(this);
    }

    public void openDisplayPrivateStore(byte[] chat) {
        privateStoreForOpen().open(null, null, chat, true, null);
        AppCenterService.privateShopChanged(this);
    }

    private PlayerPrivateStore privateStoreForOpen() {
        PlayerPrivateStore store = privateStore;
        if (store == null) {
            store = new PlayerPrivateStore();
            if (!PRIVATE_STORE.compareAndSet(this, null, store)) store = privateStore;
        }
        return store;
    }

    public boolean closePrivateStore() {
        final PlayerPrivateStore store = privateStore;
        final boolean closed = store != null && store.snapshot().open()
                && store.close(() -> DynamicShopStorage.enqueuePlayerListingRemoval(getId()));
        if (closed) AppCenterService.privateShopChanged(this);
        return closed;
    }

    public boolean closePrivateStore(int generation) {
        final PlayerPrivateStore store = privateStore;
        final boolean closed = store != null
                && store.close(generation, () -> DynamicShopStorage.enqueuePlayerListingRemoval(getId()));
        if (closed) AppCenterService.privateShopChanged(this);
        return closed;
    }

    @Override public void disposeShopInfo() {
        final PlayerPrivateStore store = privateStore;
        if (store != null && store.close(null)) AppCenterService.privateShopChanged(this);
    }

    @Override public ArrayList<DynamicShopItem> getSellings() { return privateStoreState().sellings(); }

    @Override public ArrayList<DynamicShopItem> getPurchasings() { return privateStoreState().purchasings(); }

    public byte[] getShopChat() { return privateStoreState().chat(); }

    public boolean isPrivateShop() { return privateStoreState().open(); }

    public boolean isDisplayOnlyPrivateStore() { return privateStoreState().displayOnly(); }

    public int getPrivateShopVersion() { return privateStoreState().generation(); }

    public boolean isPrivateReady() {
        final PlayerPrivateStore store = privateStore;
        return store != null && store.isReady();
    }

    public void setPrivateReady(boolean value) {
        final PlayerPrivateStore store = privateStore;
        if (store != null) store.setReady(value);
    }

    public boolean setPrivateReady(int generation, boolean value) {
        final PlayerPrivateStore store = privateStore;
        return store != null && store.setReady(generation, value);
    }

    /** Memory half of a receipt-committed private-shop operation. SQL listing
     * quantities were checked and changed on the same connection as payment.
     */
    public void applyCommittedShopQuantity(boolean purchase, DynamicShopItem expected,
            int expectedCount, int amount) {
        final var state = privateStoreState();
        final ArrayList<DynamicShopItem> list = purchase ? state.purchasings() : state.sellings();
        if (list == null || expected == null || amount <= 0 || amount > expectedCount)
            throw new IllegalStateException("Invalid committed private shop quantity");
        synchronized (list) {
            if (state != privateStoreState() || !list.contains(expected) || expected.count != expectedCount)
                throw new IllegalStateException("Private shop preimage changed after commit");
            if (amount == expectedCount) list.remove(expected);
            else expected.count = expectedCount - amount;
        }
        AppCenterService.privateShopChanged(this);
    }

	private int _special_size;

	public int get_SpecialSize() {
		return _special_size;
	}

	public void set_SpecialSize(int special_size) {
		_special_size = special_size;
	}

	private int birthday;// 생일

	public int getBirthDay() {
		return birthday;
	}

	public void setBirthDay(int t) {
		birthday = t;
	}

	private int AinState = 0;

	public int getAinState() {
		return AinState;
	}

	public void setAinState(int AinState) {
		this.AinState = AinState;
	}

	private int SurvivalGauge; // 생존의 외침 게이지

	public int getSurvivalGauge() {
		return SurvivalGauge;
	}

	public void setSurvivalGauge(int SurvivalGauge) {
		this.SurvivalGauge = SurvivalGauge;
	}



	public void sendPackets(CServerPacket sp, boolean clear) {
		try {
			if (getNetConnection() != null) {
				getNetConnection().sendPacket(sp);
			}
		} catch (Exception e) {
		}
	}

    public void sendPackets(String s) {
        SC_SystemMessage.send(this, s);
    }

    public void sendPackets(int code) {
        SC_ServerMessage.send(this, code);
    }

    

    

    

    public void sendPackets(CServerPacket sp) {
        if (getNetConnection() == null)
            return;
        try {
            getNetConnection().sendPacket(sp);
        } catch (Exception e) {
        }
    }

	@Override
	public void onAction(L1PcInstance attacker) {
	    if (attacker == null || isDead() || get_teleport()) {
	        return;
	    }

	    // 세이프티 존 등 공격 불가 지역 체크
	    if (AreaBasedRule.eitherInSafetyZone(this, attacker)) {
	        l1j.server.server.model.character.action.CAttackAction.playSafeZoneAttack(attacker, this);
	        return;
	    }

	    if (checkNonPvP(this, attacker)) {
	        return;
	    }

	    // 체력이 있을 때만 실제 공격 처리
	    if (getCurrentHp() > 0) {
	        l1j.server.server.model.character.action.CAttackAction.attackPcTarget(attacker, this);
	    }
	}
	
	public boolean checkNonPvP(L1PcInstance pc, L1Character target) {
		return AreaBasedRule.blocksNonPvP(this, pc, target);
	}

	public boolean isInWarAreaAndWarTime(L1PcInstance pc, L1PcInstance target) {
		return AreaBasedRule.isInSameActiveSiege(pc, target);
	}

	public void setPetTarget(L1Character target) {
		final var pets = getPetList();
		if (pets.isEmpty()) return;
		Object[] petList = pets.values().toArray();
		L1SummonInstance summon = null;
		for (Object pet : petList) {
			if (pet == null)
				continue;
			if (pet instanceof L1SummonInstance) {
				summon = (L1SummonInstance) pet;
				summon.setMasterTarget(target);
			}
		}
	}

	public void set_pet_target(L1Character target) {
		setPetTarget(target);
		if (m_companion != null)
			m_companion.set_target(target);
	}

	
    public boolean isFloatingEye() {
		return hasSkillEffect(L1SkillId.STATUS_FLOATING_EYE) && isBlind();
	}
	
	public boolean isBlind() {
		return hasSkillEffect(L1SkillId.CURSE_BLIND) || hasSkillEffect(L1SkillId.DARKNESS) || hasSkillEffect(L1SkillId.LINDBIOR_SPIRIT_EFFECT);
	}

	public void receiveDamage(L1Character attacker, int damage, int attr) {
		if (damage == 0)
			return;
		int player_mr = GetMDefendBySkill();
		int rnd = GameRandom.nextInt(100) + 1;
		if (player_mr >= rnd) {
			damage /= 2;
		}

		receiveDamage(attacker, damage);
	}

    public int receiveManaDamage(L1Character attacker, int mpDamage) {
        if (isGm() || isLogoutStarted() || get_teleport()) return 0;
        final int drained = takeCurrentMp(mpDamage);
        if (drained == 0) return 0;
        delInvis();
        if (attacker instanceof L1PcInstance) OnVioletAction(this, attacker);
        publishManaDrain();
        return drained;
    }

	public boolean isInWarArea() {
		return AreaBasedRule.isInActiveSiege(this);
	}

	public void receiveCounterBarrierDamage(L1Character attacker, int damage) {
		// The PC is no longer a valid damage target after controller detachment.
        _creatureController.OnDamageWithMotion(attacker, damage, true, false, false, false, 0L);
	}

    public void GotCounterBarrierDamage(L1Character attacker, int damage) {
        GotCounterBarrierDamage(attacker, damage, false);
    }

	/** reference design victim damage application; invoked only by CCreatureController.OnDamagedMessage. */
	public void GotCounterBarrierDamage(L1Character attacker, int damage, boolean showDamageMotion) {
		try {
			if (getCurrentHp() > 0 && !isDead()) {
				if (attacker != null && attacker != this && !knownsObject(attacker)
						&& attacker.getMapId() == this.getMapId()) {
					attacker.onPerceive(this);
				}

				if (damage > 0) {
					delInvis();
					if (hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)) {
						removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
					} else if (hasSkillEffect(L1SkillId.PHANTASM)) {
						removeSkillEffect(L1SkillId.PHANTASM);
					}
					if (attacker.instanceOf(L1Type.L1TYPE_PC)) {
						if (is_combat_field()) {
							CombatObserver observer = CombatLoadManager.getInstance()
									.get_current_observer(get_current_combat_id());
							if (observer != null) {
								observer.on_damage((L1PcInstance) attacker, this, damage);
							} else {
								set_instance_status(EPcStatus.WORLD);
							}
						}
					}
				} else if (damage < 0) {
					return;
				}
				if (getInventory().IsEquippedByClassID(145) || getInventory().IsEquippedByClassID(149)) {
					damage *= 1.5;
				}

                damage = applyHalphasDivinePvpDefense(attacker, damage);
                final long hpChange = changeCombatHp(attacker, damage, true);
                if (hpChange < 0L) return;
                final int oldHp = (int) (hpChange >>> 32);
                final int newHp = (int) (hpChange & HP_DIVINE_HP_MASK);
                if (showDamageMotion && damage > 0 && (newHp < oldHp || (hpChange & HP_DIVINE_RECOVERED) != 0L))
                    showAcceptedDamageMotion();
                if (newHp > 0) {
                    if (newHp != oldHp) {
                        sendVitalUpdate(VITAL_HP);
                        if (isInParty()) getParty().refreshPartyMemberStatus(this);
                    }
                } else {
                    finishLethalDamage(attacker, damage, false);
                }
			} else if (!isDead()) {
				// A successful lethal HP CAS has already claimed the transition.
				// It may be resolving a shield/item before setting the dead flag.
				return;
			}
		} catch (Exception e) {
			e.printStackTrace();
			System.out.println(
					String.format("%s -> %s : %d", attacker == null ? "null" : attacker.getName(), getName(), damage));
		}
	}

	private int calculate_sprite_pvp_damage(int sprite_id) {
		switch (sprite_id) {
		case 15986:
		case 16002:
		case 16008:
		case 16014:
		case 16027:
		case 16040:
		case 16053:
		case 16056:
		case 16074:
		case 16284:
		case 17515:
		case 17531:
		case 17535:
		case 17541:
		case 17545:
		case 17549:
		case 13715:
		case 13717:
		case 15115:
		case 13721:
		case 13723:
		case 13725:
		case 13727:
		case 13729:
		case 13731:
		case 13733:
		case 13735:
		case 13737:
		case 13739:
		case 13741:
		case 13743:
		case 13745:
			return 2;
		}
		return 0;
	}

    private static final long MAGIC_STACK_WINDOW_NS = 2_000_000_000L;
    private long magicStackStartNs;
    private int magicStackCount = -1;
    private int magicStackSession;
    private int magicStackLife;

    /** The boolean means stacking permission, not the controller's counter flag.
     * Only delivery on the victim controller may update the state below. */
    public void receiveDamage(L1Character attacker, int damage, boolean applyMagicStack) {
        if (applyMagicStack && damage <= 0) return;
        _creatureController.OnDamaged(attacker, damage, false, applyMagicStack && damage > 0);
    }

	public void receiveDamage(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    public void receiveItemTriggerHit(L1Character attacker, int damage, boolean applyMagicStack,
                                      long attackerProcSounds) {
        if (applyMagicStack && damage <= 0) return;
        if (attackerProcSounds == 0L && !_equipment.hasHitDeliveryTriggers()) {
            if (applyMagicStack) receiveDamage(attacker, damage, true);
            else receiveDamage(attacker, damage);
        } else {
            _creatureController.OnItemTriggerHit(attacker, damage, applyMagicStack, attackerProcSounds);
        }
    }

    public void receiveItemTriggerHit(L1Character attacker, int damage, boolean applyMagicStack,
            long attackerProcSounds, boolean showDamageMotion) {
        if (!showDamageMotion) {
            receiveItemTriggerHit(attacker, damage, applyMagicStack, attackerProcSounds);
            return;
        }
        if (applyMagicStack && damage <= 0) return;
        final boolean direct = attackerProcSounds != 0L || _equipment.hasHitDeliveryTriggers();
        _creatureController.OnDamageWithMotion(attacker, damage, false, applyMagicStack, false, direct, attackerProcSounds);
    }

    @Override
    public void receiveDamageWithMotion(L1Character attacker, int damage) {
        receiveDamageWithMotion(attacker, damage, false);
    }

    public void receiveDamageWithMotion(L1Character attacker, int damage, boolean applyMagicStack) {
        if (applyMagicStack && damage <= 0) return;
        _creatureController.OnDamageWithMotion(attacker, damage, false, applyMagicStack, false, false, 0L);
    }

    public void receivePhysicalAttackWithMotion(L1Character attacker, int damage,
            boolean unarmedPhysical, long itemTriggerSounds) {
        final boolean direct = unarmedPhysical || itemTriggerSounds != 0L || _equipment.hasHitDeliveryTriggers();
        _creatureController.OnDamageWithMotion(attacker, damage, false, false, unarmedPhysical, direct, itemTriggerSounds);
    }

    public void receivePeriodicDamage(L1Character attacker, int damage, boolean showBleedMotion) {
        _creatureController.OnPeriodicDamage(attacker, damage, showBleedMotion);
    }

    /** Bare-hand provenance is captured at the attack, never inferred from a
     * later weapon swap or from an ordinary spell's caster equipment. */
    public void receiveUnarmedPhysicalDamage(L1Character attacker, int damage) {
        _creatureController.OnDamaged(attacker, damage, false, false, true);
    }

    private int applyMagicStackToDamage(int damage, long now) {
        if (damage <= 0 || getCurrentHp() <= 0 || isDead()) return damage;
        advanceMagicStack(now);
        return magicStackCount == 0 ? damage : (int) Math.floor(damage * Math.pow(2.0 / 3.0, magicStackCount));
    }

    private void advanceMagicStack(long now) {
        final long elapsed = now - magicStackStartNs;
        if (magicStackCount < 0 || magicStackSession != getSessionStamp()
                || magicStackLife != _deathTaskGeneration || elapsed < 0L
                || elapsed >= MAGIC_STACK_WINDOW_NS) {
            magicStackStartNs = now;
            magicStackCount = 0;
            magicStackSession = getSessionStamp();
            magicStackLife = _deathTaskGeneration;
        } else if (magicStackCount < Integer.MAX_VALUE) {
            ++magicStackCount;
        }
    }

    public void GotCounteredSpell(L1Character attacker, long victimLife) {
        if (attacker == null || attacker == this || victimLife != focusWaveLifeOf(this)
                || getCurrentHp() <= 0 || isDead() || isGhost() || isLogoutStarted() || get_teleport()
                || hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER) || !CCreatureSkillMod.CanGetDamageHP(this)
                || (attacker instanceof L1PcInstance pc && isCombatTeammate(pc))) return;
        advanceMagicStack(System.nanoTime());
    }


    public void GotDamage(L1Character attacker, int damage, boolean applyMagicStack) {
        GotDamage(attacker, damage, applyMagicStack, false);
    }

    public void GotDamage(L1Character attacker, int damage, boolean applyMagicStack, boolean showDamageMotion) {
        applyReceivedDamage(attacker, damage, applyMagicStack, false, false, false, 0L, -1, showDamageMotion);
    }

    public boolean GotItemTriggerHit(L1Character attacker, int damage, boolean applyMagicStack, long attackerProcSounds) {
        return GotItemTriggerHit(attacker, damage, applyMagicStack, attackerProcSounds, false);
    }

    public boolean GotItemTriggerHit(L1Character attacker, int damage, boolean applyMagicStack,
            long attackerProcSounds, boolean showDamageMotion) {
        return applyReceivedDamage(attacker, damage, applyMagicStack, false, true, false,
                attackerProcSounds, -1, showDamageMotion) >= 0L;
    }

    public void receiveSpellHpDrain(L1Character attacker, int damage, boolean ordinarySpell,
            boolean magicStack, boolean showDamageMotion) {
        if (damage <= 0) return;
        final boolean directHit = ordinarySpell && _equipment.hasHitDeliveryTriggers();
        _creatureController.OnSpellHpDrain(attacker, damage, magicStack, directHit, showDamageMotion);
    }

    public void GotSpellHpDrain(L1Character attacker, int damage, boolean magicStack,
            boolean directHit, boolean showDamageMotion, long sourceLife) {
        final long receipt = applyReceivedDamage(attacker, damage, magicStack, false, directHit,
                false, 0L, 0, showDamageMotion);
        if (receipt > 0L) l1j.server.server.model.character.skill.CSkillEffect_i_heal.creditSpellDrain(
                attacker, this, damage, (int) (receipt >>> 32), sourceLife);
    }

    public long GotDirectSpellHit(L1PcInstance attacker, int damage, long sounds) {
        return GotDirectSpellHit(attacker, damage, sounds, false);
    }

    public long GotDirectSpellHit(L1PcInstance attacker, int damage, long sounds, boolean showDamageMotion) {
        return applyReceivedDamage(attacker, damage, true, false, true, false, sounds, 0, showDamageMotion);
    }

    /** High word is total HP loss, low word is the attributable proc loss. */
    public long GotWeaponDrainHit(L1PcInstance attacker, int damage, long sounds, int weaponProcDamage) {
        return GotWeaponDrainHit(attacker, damage, sounds, weaponProcDamage, false);
    }

    public long GotWeaponDrainHit(L1PcInstance attacker, int damage, long sounds, int weaponProcDamage,
            boolean showDamageMotion) {
        return applyReceivedDamage(attacker, damage, false, false, true, false, sounds, weaponProcDamage, showDamageMotion);
    }

    public void GotUnarmedPhysicalDamage(L1Character attacker, int damage) {
        GotUnarmedPhysicalDamage(attacker, damage, false);
    }

    public void GotUnarmedPhysicalDamage(L1Character attacker, int damage, boolean showDamageMotion) {
        applyReceivedDamage(attacker, damage, false, true, true, false, 0L, -1, showDamageMotion);
    }

    public void GotPeriodicDamage(L1Character attacker, int damage, boolean showBleedMotion) {
        applyReceivedDamage(attacker, damage, false, false, false, true, 0L, -1, showBleedMotion);
    }

    /** Use for PvP magic routes outside the physical attack's full PvP DR calculation. */
    public int applyTopRankerBlessingDefense(L1Character attacker, int damage) {
        if (damage <= 0 || attacker == this || !(attacker instanceof L1PcInstance)
                || !hasSkillEffect(L1SkillId.정상의가호)) return damage;
        return Math.max(0, damage - CSkillInfo.TOP_RANKER_BLESSING_PVP_REDUCTION);
    }

    private long applyReceivedDamage(L1Character attacker, int damage,
            boolean applyMagicStack, boolean unarmedPhysical, boolean directHit,
            boolean periodicDamage, long attackerProcSounds, int weaponProcDamage, boolean showDamageMotion) {
        int baseWithoutProc = weaponProcDamage > 0 ? Math.max(0, damage - weaponProcDamage) : 0;
        final boolean triggerHit = directHit && damage > 0 && attacker != null && attacker != this;
        CItemTriggerSkills armorTriggers = null;
        CItemTriggerSkill.Snapshot triggerCatalog = null;
        int reductionSound = 0;
        int pumpkinSound = 0;
        int fafurionSound = 0;
        if ((applyMagicStack || unarmedPhysical) && (hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)
                || !CCreatureSkillMod.CanGetDamageHP(this))) return -1L;
		if(get_teleport()) {
			return -1L;
		}
	
		if (hasSkillEffect(L1SkillId.DARK_BLIND)) {
			removeSkillEffect(L1SkillId.DARK_BLIND);
		}

		if (attacker instanceof L1PcInstance) {
            if (!unarmedPhysical) {
                final int spriteDamage = calculate_sprite_pvp_damage(attacker.getCurrentSpriteId());
                damage = Math.clamp((long) damage + spriteDamage, Integer.MIN_VALUE, Integer.MAX_VALUE);
                if (weaponProcDamage > 0) {
                    baseWithoutProc = Math.clamp((long) baseWithoutProc + spriteDamage, 0, Integer.MAX_VALUE);
                }
            }
            if (isCombatTeammate((L1PcInstance) attacker)) return -1L;
            // Victim-owned PVP base reduction, exactly once for physical and magic hits.
            if (!unarmedPhysical && damage > 0) {
                final int basePvpDr = getBasePvpDrByLevelClass();
                damage = Math.max(0, damage - basePvpDr);
                if (weaponProcDamage > 0) baseWithoutProc = Math.max(0, baseWithoutProc - basePvpDr);
            }
		}

		if ((getCurrentHp() > 0 && !isDead()) || isGm()) {
			if (attacker != null && attacker != this && !knownsObject(attacker)
					&& attacker.getMapId() == this.getMapId()) {
				attacker.onPerceive(this);
			}

			if (damage > 0) {
				if (!periodicDamage) delInvis();
				if (attacker instanceof L1PcInstance) {
					L1PcInstance attacker_pc = (L1PcInstance) attacker;
					OnVioletAction(this, attacker);
					if (is_combat_field()) {
						CombatObserver observer = CombatLoadManager.getInstance()
								.get_current_observer(get_current_combat_id());
						if (observer != null) {
							observer.on_damage(attacker_pc, this, damage);
						} else {
							set_instance_status(EPcStatus.WORLD);
						}
					}
					L1CompanionInstance companion = attacker_pc.get_companion();
					if (companion != null && companion.get_command_state().equals(eCommand.TM_Aggressive)) {
						if (getZoneType() == 0 && companion.getZoneType() == 0)
							companion.do_pink_name();
					}
				} else if (attacker instanceof L1CompanionInstance) {
					L1CompanionInstance companion = (L1CompanionInstance) attacker;
					if (getZoneType() == 0 && companion.getZoneType() == 0)
						companion.do_pink_name();
				}

                final CItemTriggerSkills equippedTriggers = triggerHit
                        ? CCreatureSkillMod.GetItemTriggerSkills(this) : null;
                if (equippedTriggers != null && equippedTriggers.hasHitDeliveryTriggers()
                        && !isGhost() && !isLogoutStarted()
                        && getCurrentHp() > 0 && !isDead()
                        && CCreatureSkillMod.CanGetDamageHP(this)
                        && !hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)) {
                    armorTriggers = equippedTriggers;
                    triggerCatalog = CItemTriggerSkill.current();
                    // Bare-hand retains its existing 1/2 damage component.
                    if (!unarmedPhysical) {
                        final long reduction = armorTriggers.damageReduction(triggerCatalog);
                        damage = Math.max(0, damage - (int) reduction);
                        if (weaponProcDamage > 0) baseWithoutProc = Math.max(0, baseWithoutProc - (int) reduction);
                        reductionSound = (int) (reduction >>> 32);
                    }
                    if (damage > 0)
                        pumpkinSound = armorTriggers.triggerLegacyPumpkin(triggerCatalog, this, attacker);
                }

				if (hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)) {
					removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
				} else if (hasSkillEffect(L1SkillId.PHANTASM)) {
					removeSkillEffect(L1SkillId.PHANTASM);
				}
			} else if (damage < 0) {
				if (attacker instanceof L1PcInstance) {
					OnVioletHelp(this, attacker);
				}
			}
            if (applyMagicStack && damage > 0) {
                damage = applyMagicStackToDamage(damage, System.nanoTime());
                damage = applyTopRankerBlessingDefense(attacker, damage);
            }
            final int divinePvpReduction = halphasDivinePvpReduction(attacker);
            if (divinePvpReduction != 0) {
                if (damage > 0) damage = Math.max(0, damage - divinePvpReduction);
                if (weaponProcDamage > 0) baseWithoutProc = Math.max(0, baseWithoutProc - divinePvpReduction);
            }
            if (!unarmedPhysical && damage > 0 && hasSkillEffect(L1SkillId.LUCIFER)
                    && !hasSkillEffect(L1SkillId.IMMUNE_TO_HARM)) {
                damage = (int) (damage * 9L / 10L);
                if (weaponProcDamage > 0) baseWithoutProc = (int) (baseWithoutProc * 9L / 10L);
            }
            if (damage > 0 && armorTriggers != null && armorTriggers.hasFafurionArmor()) {
                final int session = getSessionStamp();
                final int life = _deathTaskGeneration;
                final int teleportEpoch = teleportTimerEpoch;
                fafurionSound = armorTriggers.recoverFafurionBeforeDamage(triggerCatalog, this, attacker);
                if (session != getSessionStamp() || life != _deathTaskGeneration
                        || teleportEpoch != teleportTimerEpoch || isDead() || getCurrentHp() <= 0
                        || isLogoutStarted() || get_teleport()) return -1L;
            }
            if (applyMagicStack && damage > 0) {
                // Attacker-side capping would reduce an overkill spell before
                // stacking. Cap after attenuation on the victim owner instead.
                int limit = getCurrentHp();
                if (isElf() && hasSkillEffect(L1SkillId.SOUL_BARRIER))
                    limit += getCurrentMp();
                damage = Math.min(damage, Math.max(0, limit));
            }
            final long hpChange = changeCombatHp(attacker, damage, triggerHit);
			if (hpChange < 0L) {
				// Another attacker already claimed the lethal transition.
				if (isGm()) setCurrentHp(getMaxHp());
				return -1L;
			}
			final int oldHp = (int) (hpChange >>> 32);
			final int newHp = (int) (hpChange & HP_DIVINE_HP_MASK);
            final boolean divine = (hpChange & HP_DIVINE_RECOVERED) != 0L;
            if (showDamageMotion && damage > 0 && (newHp < oldHp || divine)) showAcceptedDamageMotion();
            final int hpLoss = divine || weaponProcDamage < 0 ? 0 : Math.max(0, oldHp - newHp);
            final int procHpLoss = weaponProcDamage > 0
                    ? Math.clamp(hpLoss - Math.max(0, baseWithoutProc), 0, weaponProcDamage) : 0;
            final long receipt = ((long) hpLoss << 32) | procHpLoss;
            if (reductionSound != 0) CItemTriggerSkills.playSound(this, reductionSound);
            if (pumpkinSound != 0) CItemTriggerSkills.playSound(this, pumpkinSound);
            if (fafurionSound != 0) CItemTriggerSkills.playSound(this, fafurionSound);
            if ((newHp < oldHp || divine) && attackerProcSounds != 0L && attacker instanceof L1PcInstance player
                    && !isGhost() && !isLogoutStarted() && !hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)
                    && CCreatureSkillMod.CanGetDamageHP(this)) {
                CItemTriggerSkills.playAttackSounds(player, attackerProcSounds);
            }
            if (newHp > 0) {
                final boolean tookDamage = newHp < oldHp && armorTriggers != null;
                final long blessing = tookDamage && !divine
                        ? armorTriggers.recoverHalphasBlessing(triggerCatalog, this, attacker) : 0L;
                final int blessingVitals = (int) blessing;
                if (blessingVitals < 0) return receipt; // Reversed recovery already resolved a lethal transition.
                if (newHp != oldHp) {
                    sendVitalUpdate(VITAL_HP | blessingVitals);
                    if (isInParty()) getParty().refreshPartyMemberStatus(this);
                }
                if (blessing != 0L) CItemTriggerSkills.playSound(this, (int) (blessing >>> 32));
                if (tookDamage) armorTriggers.recover(triggerCatalog, this, attacker);
			} else {
                finishLethalDamage(attacker, damage, true);
			}
			
            return receipt;
        }
        return -1L;
    }

    private void finishLethalDamage(L1Character attacker, int damage, boolean deathPenalty) {
        try {
            if (isElf() && hasSkillEffect(L1SkillId.SOUL_BARRIER)) {
                final int mp = getCurrentMp() - damage;
                setCurrentHp(10);
                SC_SkillSound.send(this, getId(), 14541);
                SC_SkillSound.broadcast(this, getId(), 14541);
                if (mp <= 0) {
                    death(attacker, true);
                    setCurrentHp(0);
                }
                setCurrentMp(mp);
            } else if (isGm()) {
                setCurrentHp(getMaxHp());
            } else {
                death(attacker, deathPenalty);
            }
        } finally {
            if (getCurrentHp() == 0) {
                sendVitalUpdate(VITAL_HP);
                if (isInParty()) getParty().refreshPartyMemberStatus(this);
            }
        }
    }

    private volatile CHalphasDivine halphasDivine;

    /** Called while the character is being restored, before its equipment is applied. */
    public void restoreHalphasDivineDeadline(long deadline) {
        if (deadline != 0L) halphasDivine = new CHalphasDivine(deadline);
    }

    public int getHalphasDivineRemainingSec() {
        final CHalphasDivine divine = halphasDivine;
        if (divine == null) return 0;
        return divine.isAvailable() ? divine.remainingSeconds(System.currentTimeMillis()) : -1;
    }

    public void refreshHalphasDivineIcon() {
        final CItemTriggerSkills worn = _equipment.getItemTriggerSkills();
        final var trigger = worn == null ? null : worn.divineDefinition(CItemTriggerSkill.current());
        if (trigger != null && halphasDivine == null) {
            halphasDivine = new CHalphasDivine(0L);
        }
        if (trigger == null && halphasDivine == null) return;

        try {
            final int remaining = getHalphasDivineRemainingSec();
            if (trigger == null || remaining <= 0) {
                killSkillEffectTimer(L1SkillId.할파스의신의);
                SC_InventoryIcon.icoEnd(this, L1SkillId.할파스의신의);
                if (trigger != null && remaining == 0) {
                    SC_InventoryIcon.iconNewUnLimit(this, L1SkillId.할파스의신의1, 3943, true);
                } else {
                    SC_InventoryIcon.icoEnd(this, L1SkillId.할파스의신의1);
                }
            } else {
                final int duration = (int) Math.min(Integer.MAX_VALUE, remaining * 1000L);
                setSkillEffect(L1SkillId.할파스의신의, duration);
                SC_InventoryIcon.icoEnd(this, L1SkillId.할파스의신의1);
                SC_InventoryIcon.icoNew(this, L1SkillId.할파스의신의, 3942, remaining, true);
            }
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Halphas Divine icon update failed for " + getId(), failure);
        }
    }

    public void onHalphasDivineReuseTimerEnd() {
        refreshHalphasDivineIcon();
    }

    public void clearHalphasDivinePvpReduction() {
        final CHalphasDivine divine = halphasDivine;
        if (divine != null) divine.clearPvpDefense();
    }

    private int applyHalphasDivinePvpDefense(L1Character attacker, int damage) {
        if (damage <= 0) return damage;
        return Math.max(0, damage - halphasDivinePvpReduction(attacker));
    }

    private int halphasDivinePvpReduction(L1Character attacker) {
        final CHalphasDivine divine = halphasDivine;
        return divine != null && attacker instanceof L1PcInstance && attacker != this ? divine.pvpDefense() : 0;
    }

    private boolean canUseHalphasDivine() {
        return !isDead() && !isLogoutStarted() && !isGhost() && !get_teleport()
                && !hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER) && CCreatureSkillMod.CanGetDamageHP(this);
    }

    /** Called on the victim controller for a confirmed incoming damage event. */
    private long changeCombatHp(L1Character attacker, int damage, boolean directHit) {
        final CHalphasDivine state = halphasDivine;
        if (state == null || !directHit || damage <= 0 || attacker == null || attacker == this)
            return changeHpAtomicPair(-(long) damage);
        final CItemTriggerSkills worn = _equipment.getItemTriggerSkills();
        if (worn == null) return changeHpAtomicPair(-(long) damage);
        final long now = System.currentTimeMillis();
        if (!state.isReady(now)) return changeHpAtomicPair(-(long) damage);
        final var trigger = worn.divineDefinition(CItemTriggerSkill.current());
        if (trigger == null || !canUseHalphasDivine()) return changeHpAtomicPair(-(long) damage);
        final var divine = trigger.divine();
        final int session = getSessionStamp();
        final int life = _deathTaskGeneration;
        final int teleportEpoch = teleportTimerEpoch;
        final long probe = changeHpAtomicPairForDivine(damage, divine.hpThreshold(), false);
        if (probe != HP_DIVINE_THRESHOLD) return probe;

        final int ownerId = getId();
        final int enchant = worn.divineEnchant();
        final long reserved = state.claim(ownerId, now, divine.reuseMillis(enchant));
        final long change;
        // Use the existing death monitor only for the final live-state check and HP CAS.
        // Persistence and notification are outside the monitor.
        synchronized (this) {
            final CItemTriggerSkills current = _equipment.getItemTriggerSkills();
            if (ownerId != getId() || session != getSessionStamp() || life != _deathTaskGeneration
                    || teleportEpoch != teleportTimerEpoch || !canUseHalphasDivine()) {
                change = -1L;
            } else if (reserved == 0L || current == null
                    || current.divineItemObjectId() != worn.divineItemObjectId()
                    || current.divineEnchant() != enchant) {
                change = changeHpAtomicPair(-(long) damage);
            } else {
                change = changeHpAtomicPairForDivine(damage, divine.hpThreshold(), true);
                if (change >= 0L && (change & HP_DIVINE_RECOVERED) != 0L)
                    state.startPvpDefense(trigger, enchant);
            }
        }
        if (reserved == 0L) {
            if (getHalphasDivineRemainingSec() > 0 && !isLogoutStarted()) refreshHalphasDivineIcon();
        } else if (change >= 0L && (change & HP_DIVINE_RECOVERED) != 0L) {
            if (!isDead() && !isLogoutStarted()) state.publishActivation(this, trigger);
        } else {
            state.releaseUnused(ownerId, reserved);
        }
        return change;
    }

	// Reused PC objects can have an old Death runnable queued behind a restart.
	// A primitive generation prevents that runnable from altering a newer life.
	private volatile int _deathTaskGeneration;

	public void death(L1Character lastAttacker, boolean deathPenalty) {
	    final int deathGeneration;
	    final int deathSession;
	    synchronized (this) {
	        if (isDead()) {
	            return;
	        }
	        setDead(true);
            clearHalphasDivinePvpReduction();
	        deathGeneration = ++_deathTaskGeneration;
	        deathSession = getSessionStamp();
            if (teleport && !RaidSpace.getInstance().isInInstance(this)) finishTeleport(teleportTimerEpoch);
	    }

	    // 3. 창고 및 동반자/봇 정리
        InvalidateWarehouseAccess();
	    
	    remove_companion();
	    // 스킬 효과 제거
	    if (hasSkillEffect(L1SkillId.STATUS_TOMAHAWK)) {
	        killSkillEffectTimer(L1SkillId.STATUS_TOMAHAWK);
	    }
	    if (hasSkillEffect(L1SkillId.STATUS_DRAGON_PEARL)) {
	        removeSkillEffect(L1SkillId.STATUS_DRAGON_PEARL);
	    }
	    //  HP 및 액션 상태 갱신
	    setCurrentHp(0);
	    setStatus(ActionCodes.ACTION_Die);

        if (lastAttacker instanceof L1PcInstance && lastAttacker != this) {
            SC_SystemMessage.broadcast("\\aL" + lastAttacker.getName() + "의 공격으로 "
                    + getName() + "(이)가 사망하였습니다.");
        }

	    //  가해자(LastAttacker) 및 PvP / 쟁 콘텐츠 처리
	    if (lastAttacker instanceof L1PcInstance) {
	        L1PcInstance player = (L1PcInstance) lastAttacker;
	        
	        // 전투 필드(컴뱃) / 일반 KDA 처리
	        if (is_combat_field()) {
	            CombatObserver observer = CombatLoadManager.getInstance()
	                    .get_current_observer(get_current_combat_id());
	            if (observer == null) {
	                set_instance_status(EPcStatus.WORLD);
	                final var killDeathInfo = getKillDeathInfo();
	                if (killDeathInfo != null) {
	                    killDeathInfo.onKill(player, this);
	                }
	            } else {
	                try {
	                    observer.on_kill(player, this);
	                } catch (Exception e) {
	                    e.printStackTrace();
	                }
	            }
	        } else {
	            final var killDeathInfo = getKillDeathInfo();
	            if (killDeathInfo != null) {
	                killDeathInfo.onKill(player, this);
	            }
	        }
	    }
        final Death mandatoryDeath = new Death(lastAttacker, deathPenalty,
                deathGeneration, deathSession);
        try {
            CWorldWork.execute(mandatoryDeath);
        } catch (RejectedExecutionException rejected) {
            // Death has already been published; dropping this continuation
            // strands corpse/penalty processing. Explicit overload fallback.
            _log.log(Level.SEVERE,
                    "Mandatory character death settlement rejected; running in caller", rejected);
            mandatoryDeath.run();
        }
	}

	private boolean isCurrentDeath(int generation, int session) {
		return isDead() && _deathTaskGeneration == generation
				&& getSessionStamp() == session;
	}

	private class Death implements Runnable {
		private final L1Character _lastAttacker;
		private final int _generation;
		private final int _session;

		Death(L1Character cha, boolean deathPenalty, int generation, int session) {
			_lastAttacker = cha;
			_generation = generation;
			_session = session;
		}

		@Override
		public void run() {
			if (!isCurrentDeath(_generation, _session)) return;
			L1Character lastAttacker = _lastAttacker;
			setCurrentHp(0);
			setGresValid(false);
			TileOccupancy.getInstance().releaseNow(getMapId(), getX(), getY(), getId());
			int targetobjid = getId();		
			int tempchargfx = 0;
			if (hasSkillEffect(L1SkillId.SHAPE_CHANGE)) {
				tempchargfx = getCurrentSpriteId();
				setTempCharGfxAtDead(tempchargfx == 0 && getClassId() != 0 ? getClassId() : tempchargfx);
			} else {
				setTempCharGfxAtDead(getClassId());
			}

			CancelTransform();
			setCurrentSprite(getClassId());
			

			L1SkillUse.cast(
					L1PcInstance.this,
					L1SkillId.CANCELLATION,
					getId(),
					getX(),
					getY(),
					null,
					0,
					L1SkillUse.TYPE_LOGIN);
			
			if (tempchargfx == 5727 || tempchargfx == 5730 || tempchargfx == 5733 || tempchargfx == 5736) {
				tempchargfx = 0;
			}
			if (tempchargfx != 0) {
				sendShape(tempchargfx);
			}
			sendShape(getTempCharGfxAtDead());

			SC_DoActionGFX.send(
			        L1PcInstance.this.getNetConnection(),
			        targetobjid,
			        ActionCodes.ACTION_Die);

			SC_DoActionGFX.broadcast(
			        L1PcInstance.this,
			        ActionCodes.ACTION_Die);

			if (lastAttacker != L1PcInstance.this && lastAttacker != null) {
				L1PcInstance player = AreaBasedRule.playerResponsibleFor(lastAttacker);
				if (player != null && getZoneType() == -1) {
					return;
				}
				if (simWarResult(lastAttacker)) {
					return;
				}
			}

			if (!isCurrentDeath(_generation, _session)) return;
			if (!AreaBasedRule.isDeathPenaltyEnabled(L1PcInstance.this)) {
				return;
			}

			// 결투(디펜스/듀얼) 처리
			if (lastAttacker instanceof L1PcInstance) {
				L1PcInstance fightPc = (L1PcInstance) lastAttacker;
				if (getFightId() == fightPc.getId() && fightPc.getFightId() == getId()) {
					setFightId(0);
					SC_PacketBox.send(L1PcInstance.this, SC_PacketBox.MSG_DUEL, 0, 0);
					fightPc.setFightId(0);
					SC_PacketBox.send(fightPc, SC_PacketBox.MSG_DUEL, 0, 0);
					return;
				}
			}

			if (is_combat_field()) {
				return;
			}

			// 공성장 사망 처리
			if (castleWarResult()) {
				SC_ServerMessage.send(L1PcInstance.this, 3798); // 경험치 손실이 없는 지역
				return;
			}

			if (BuilderCmdHandler.IS_PROTECTION) {
				final var killDeathInfo = getKillDeathInfo();
				if (killDeathInfo != null) {
					killDeathInfo.onProtection(L1PcInstance.this);
				}
				return;
			}
			
			if (AreaBasedRule.exemptsExperienceDeathPenalty(L1PcInstance.this)) {
				SC_ServerMessage.send(L1PcInstance.this, 3798);
				return;
			}

			if (getLevel() <= 55) {
				SC_ServerMessage.send(L1PcInstance.this, 3804);
				return;
			}

			// [불멸의 가호 / 고급 가호 / 고대 가호 체크 압축
			if (getInventory().HaveItemAmount(4100122)) {
				gahodrop(lastAttacker);
				return;
			}
			if (getInventory().HaveItemAmount(4100121)) {
				specialgahodrop(lastAttacker);
				return;
			}
			if ((getMapId() >= 1708 && getMapId() <= 1709) && getInventory().IsEquippedByClassIDCached(900022)) {
				drop1();
				return;
			}
			if (getInventory().IsEquippedByClassIDCached(10000)) {
				drop2();
				return;
			}
			if (getInventory().IsEquippedByClassIDCached(10001)) {
				drop3();
				return;
			}

			// A restart or a second death may have superseded this queued task
			// while the earlier graphics/skill callbacks were running.
			if (!isCurrentDeath(_generation, _session)) return;
			// 기본 데스 페널티(경험치 하락) 적용
			deathPenalty();
			setGresValid(true);

			if (getExpRes() == 0) {
				if (!(lastAttacker instanceof L1PcInstance && getLevel() < Config.NEW_PLAYER && (lastAttacker.getLevel() - getLevel()) >= 10)) {
					setExpRes(1);
				}
			}

			// 경비병 사망 시 PK 카운트 차감
			if (lastAttacker instanceof L1GuardInstance) {
				if (get_PKcount() > 0) {
					set_PKcount(get_PKcount() - 1);
				}
				setLastPk(null);
			}

			// 카오틱 성향치에 따른 아이템 드랍/소멸 처리
			if (!getInventory().IsEquippedByClassIDCached(10001) && !getInventory().HaveItemAmount(4100121)) {
				int dropCount = calculateChaosDropCount(getLawful());
				caoPenaltyResult(dropCount);
			}

			if (castleWarResult()) {
				return;
			}
		}
		/** 라우풀 수치에 따른 아이템 드랍 개수 산출 로직 깔끔하게 압축 **/
		private int calculateChaosDropCount(int lawful) {
			if (lawful < -30000) return GameRandom.next(Config.라우풀1) + 1;
			if (lawful < -20000) return GameRandom.next(Config.라우풀2) + 1;
			if (lawful < -10000) return GameRandom.next(Config.라우풀3) + 1;
			if (lawful < 0) return GameRandom.next(Config.라우풀4) + 1;
			if (lawful < 10000) return GameRandom.next(Config.라우풀5) + 1;
			if (lawful < 20000) return GameRandom.next(Config.라우풀6) + 1;
			if (lawful <= 32766) return GameRandom.next(Config.라우풀7) + 1;
			return GameRandom.next(Config.라우풀8) + 1;
		}
	}
	

	private void caoPenaltyResult(int count) {
		/** 공성존에서 드랍안되도록 **/
		if (AreaBasedRule.isInCastleArea(this)) {
			return;
		}
		/** 로봇시스템 **/
		if (getAccessLevel() == Config.\u0047\u004D\u0043\u004F\u0044\u0045) {
			return;
		}
		
		   for (int i = 0; i < count; i++) {
	            L1ItemInstance item = getInventory().CaoPenalty();

	            if (item != null) {
	                if (item.getBless() > 3) {
	                    getInventory().DeleteItemAmount(item, item.isStackable() ? item.getCount() : 1);
	                    SC_ServerMessage.send(this, 158, item.getLogName());// 증발
	                    var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
       SC_SystemMessage.nativeWriter("\\fY[GM] " + getName() + "님의 [" + item.getLogName() + "] 증발"),Integer.MIN_VALUE,Integer.MAX_VALUE);
try {
for (L1PcInstance pc : CWorld.getInstance().getGameMasters()) {
							if (pc.isGm()) {
								l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(shared,pc);
							}
						}
} finally {
    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(shared);
}
	                    /** 파일로그저장 **/ 
	                    CLogD.getInstance().addItemAction(ItemActionType.del, this, item, count);
	                } else {
	                    getInventory().tradeItem(item, item.isStackable() ? item.getCount() : 1,
	                            CWorld.getInstance().getInventory(getX(), getY(), getMapId()));
	                    SC_SystemMessage.send(this, "사망 패널티(드랍): [" + item.getLogName() + "] ");

	                    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenAllGmsBestEffort(SC_SystemMessage.nativeWriter("\\fY[GM] " + getName() + "님의 [" + item.getLogName() + "] 드랍"));
	                    /** 파일로그저장 **/
	                    CLogD.getInstance().addItemAction(ItemActionType.del, this, item, count);
	                }
	            }
	        }
		

	}


	// 군주 죽으면 혈원 자동 베르
	public boolean castleWarResult() {
		L1Clan clan = getClan();
		if (clan != null && isCrown() && getId() == clan.getLeaderId()) {
			War war = clan.getCurrentWar();
			if (war != null) {
				WAR_TYPE type = war.getWarType();
				if (type.equals(WAR_TYPE.CASTLE) && war.getOffenseClan(clan.getClanId()) != null) {
					L1Clan defense = war.getDefenseClan();
					clan.outOfWarArea(defense.getCastleId());
					war.notifyEndWar(defense, clan); // 종결
				}
			}
		}

		return AreaBasedRule.isInActiveSiege(this);
	}

	// 군주 죽으면 혈원 자동 베르 //
	public boolean simWarResult(L1Character lastAttacker) {
		if (getClanid() == 0) {
			return false;
		}
		if (Config.SIM_WAR_PENALTY) {
			return false;
		}
		L1PcInstance attacker = null;

		if (lastAttacker instanceof L1PcInstance) {
			attacker = (L1PcInstance) lastAttacker;
		} else if (lastAttacker instanceof L1CompanionInstance) {
			attacker = ((L1CompanionInstance) lastAttacker).get_master();
		} else if (lastAttacker instanceof L1SummonInstance) {
			attacker = (L1PcInstance) ((L1SummonInstance) lastAttacker).getMaster();
		} else {
			return false;
		}
		L1Clan clan = getClan();
		L1Clan enemy = attacker.getClan();
		if (clan == null || enemy == null || clan.getLeaderId() != getId())
			return false;

		War war = clan.getCurrentWar();
		War enemyWar = enemy.getCurrentWar();
		if (war == null || enemyWar == null || !war.equals(enemyWar))
			return false;

		WAR_TYPE type = war.getWarType();
		if (!type.equals(WAR_TYPE.NORMAL))
			return false;

		war.notifyWinner(enemy, clan);
		war.notifyEndWar(clan, enemy);
		war.dispose();
		return true;
	}

	public void resExp() {
		int oldLevel = getLevel();
		int needExp = ExpTable.getNeedExpNextLevel(oldLevel);
		int exp = 0;
		double ratio;

		if (oldLevel < 45)
			ratio = 0.05;
		else if (oldLevel >= 49)
			ratio = 0.025;
		else
			ratio = 0.05 - (oldLevel - 44) * 0.005;

		exp = (int) (needExp * ratio);

		if (exp == 0)
			return;

		addExp(exp);
	}

	public void deathPenalty() {
		int oldLevel = getLevel();
		int needExp = ExpTable.getNeedExpNextLevel(oldLevel);
		int exp = 0;
		if (oldLevel >= 1 && oldLevel < 11)
			exp = 0;
		else if (oldLevel >= 11 && oldLevel < 45)
			exp = (int) (needExp * 0.1);
		else if (oldLevel == 45)
			exp = (int) (needExp * 0.09);
		else if (oldLevel == 46)
			exp = (int) (needExp * 0.08);
		else if (oldLevel == 47)
			exp = (int) (needExp * 0.07);
		else if (oldLevel == 48)
			exp = (int) (needExp * 0.06);
		else if (oldLevel >= 49)
			exp = (int) (needExp * 0.05);

		if (exp == 0)
			return;

		addExp(-exp);
	}


	public int getBookMarkSize() { return userBookmark.size(); }
	public void addBookMark(BookmarkSlot book) { userBookmark.AppendCommittedSlot(book); }

	public L1ItemInstance getWeapon() {
		return _weapon;
	}

	public void setWeapon(L1ItemInstance weapon) {
        if (_weapon != weapon) {
            _weapon = weapon;
            weaponGeneration++;
        }
	}

    public int getWeaponGeneration() {
        return weaponGeneration;
    }

	public L1ItemInstance getWeaponSwap() {
		return getEquipment().getWeaponSwap();
	}

	public L1ItemInstance getSecondWeapon() {
		return _secondweapon;
	}

	public void setSecondWeapon(L1ItemInstance weapon) {
		_secondweapon = weapon;
	}

	public CQuestSystem getQuest() {
		return _quest;
	}

	public int getClassNumber() {
		if (isCrown()) {
			return 0;
		} else if (isKnight()) {
			return 1;
		} else if (isElf()) {
			return 2;
		} else if (isWizard()) {
			return 3;
		} else if (isDarkelf()) {
			return 4;
		} else if (isDragonknight()) {
			return 5;
		} else if (isBlackwizard()) {
			return 6;
		} else {
			return 7;
		}
	}

	public boolean isCrown() {
		return (getClassId() == CLASSID_PRINCE || getClassId() == CLASSID_PRINCESS);
	}

	public boolean isKnight() {
		return (getClassId() == CLASSID_KNIGHT_MALE || getClassId() == CLASSID_KNIGHT_FEMALE);
	}

	public boolean isElf() {
		return (getClassId() == CLASSID_ELF_MALE || getClassId() == CLASSID_ELF_FEMALE);
	}

	public boolean isWizard() {
		return (getClassId() == CLASSID_WIZARD_MALE || getClassId() == CLASSID_WIZARD_FEMALE);
	}

	public boolean isDarkelf() {
		return (getClassId() == CLASSID_DARK_ELF_MALE || getClassId() == CLASSID_DARK_ELF_FEMALE);
	}

	public boolean isDragonknight() {
		return (getClassId() == CLASSID_DRAGONKNIGHT_MALE || getClassId() == CLASSID_DRAGONKNIGHT_FEMALE);
	}

	public boolean isBlackwizard() {
		return (getClassId() == CLASSID_BLACKWIZARD_MALE || getClassId() == CLASSID_BLACKWIZARD_FEMALE);
	}

	public boolean isWarrior() {
		return (getClassId() == CLASSID_전사_MALE || getClassId() == CLASSID_전사_FEMALE);
	}

	public String getAccountName() {
		return _accountName;
	}

	private record DirectoryName(String text, String key) {}

	private transient volatile DirectoryName directoryName;

	public final String getWorldNameKey() {
		final String name = getName();
		final DirectoryName cached = directoryName;
		if (cached != null && cached.text() == name) return cached.key();
		return name == null ? null : name.toUpperCase(Locale.ROOT);
	}

	@Override
	public void setName(String name) {
		super.setName(name);
		directoryName = name == null ? null : new DirectoryName(name, name.toUpperCase(Locale.ROOT));
		CWorld.playerKeysChanged(this);
	}

	public void setAccountName(String s) {
		_accountName = s;
		CWorld.playerKeysChanged(this);
	}

	public int getBaseMagicDmg() {
		return getBaseMagicDmgByLevelClass() + CPCParamDB.마법대미지(GetTotalStatInt(), GetStatInt());
	}

	public final int getMagicHitByInt() {
		return CPCParamDB.마법적중(GetTotalStatInt(), GetStatInt());
	}

	public boolean submitSkillPumpStart(int skillId, int duration) {
		return CIOThreadCallback.getInstance().submitSkillPumpStart(this, skillId, duration);
	}

	public int getHighLevel() {
		return _highLevel;
	}

	public void setHighLevel(int i) {
		_highLevel = i;
	}

	public int getBonusStats() {
		return _bonusStats;
	}

	public void setBonusStats(int i) {
		_bonusStats = i;
	}

	public int getElixirStats() {
		return _elixirStats;
	}

	public void setElixirStats(int i) {
		_elixirStats = i;
	}

	public int getElfAttr() {
		return _elfAttr;
	}

	public void setElfAttr(int i) {
		_elfAttr = i;
	}

	public int getExpRes() {
		return _expRes;
	}

	public void setExpRes(int i) {
		_expRes = i;
	}

	public int getPartnerId() {
		return _partnerId;
	}

	public void setPartnerId(int i) {
		_partnerId = i;
	}

	public int getOnlineStatus() {
		return _onlineStatus;
	}

	public void setOnlineStatus(int i) {
		AttendanceScheduler.getInstance().settle(this);
		_onlineStatus = i;
		CWorld.playerDirectoryStateChanged(this);
		AttendanceScheduler.getInstance().settle(this);
	}

    public int getHomeTownId() {
        return townMembership.townId();
    }

    public void setHomeTownId(int townId) {
        townMembership.changeTown(townId);
        CWorld.playerTownChanged(this);
    }

    public void restoreHomeTown(int townId, int contribution, long period) {
        townMembership.restore(townId, contribution, period);
    }

    public CTownMembership.Snapshot captureHomeTown() {
        return townMembership.snapshot();
    }

    public int getContribution() {
        return townMembership.contribution();
    }

    public void setContribution(int contribution) {
        townMembership.setContribution(contribution);
    }

	public boolean isBanned() {
		return _banned;
	}

	public void setBanned(boolean flag) {
		_banned = flag;
	}

	public int get_food() {
		return _food;
	}

	public void set_food(int i) {
		_food = i;
	}

	/** 생존의외침 **/
	public void add_food(int i) {
		_food += i;
		if (_food > 225) {
			_food = 225;
			if (getCryOfSurvivalTime() == 0)
				_cryofsurvivaltime = System.currentTimeMillis() / 1000;
		} else if (_food < 1) {
			_food = 1;
		}
	}

	private long _cryofsurvivaltime;

	public long getCryOfSurvivalTime() {
		return _cryofsurvivaltime;
	}

	public void setCryOfSurvivalTime() {
		if (get_food() >= 225) {
			_cryofsurvivaltime = System.currentTimeMillis() / 1000;

		}
	}

	/** 생존의외침 **/

	public CUserEquipment getEquipment() {
		return _equipment;
	}

	public final int getWisdomExcludedFromMaxMp() {
		return wisdomExcludedFromMaxMp;
	}

	/** The equipped-item mutation serializes changes to this item trait. */
	public final void addWisdomExcludedFromMaxMp(int delta) {
		wisdomExcludedFromMaxMp += delta;
	}

    public void RestoreEquippedItems(List<L1ItemInstance> loadedEquipment) {
        _equipment.restoreEquippedItems(loadedEquipment);
    }

    public void EquipItem(L1ItemInstance item) {
        EquipItem(item, false, false);
    }

    public void EquipItem(L1ItemInstance item, boolean loaded, boolean changeWeapon) {
        _equipment.changeEquipment(item, true, loaded, changeWeapon);
    }

    public void UnequipItem(L1ItemInstance item) {
        UnequipItem(item, false, false);
    }

    public void UnequipItem(L1ItemInstance item, boolean loaded, boolean changeWeapon) {
        _equipment.changeEquipment(item, false, loaded, changeWeapon);
    }

    public void TakeOffItems(int polyId) {
        _equipment.takeOffItems(polyId);
    }


	public void save() {
		saveIfReady();
	}

	/** False means the caller must recapture after an owner replay. */
	public boolean saveIfReady() {
		try {
			if (isGhost() || noPlayerCK || noPlayerck2) return true;
			return CDB.SendSaveCharacterInfo(this);
		} catch (RuntimeException e) {
			// The scheduler must observe failed submission and retry.
			throw e;
		} catch (Exception e) {
			throw new IllegalStateException("Character save admission failed: " + getId(), e);
		}
	}

	public void saveInventory() {
		if (noPlayerCK || noPlayerck2)
			return;
		for (L1ItemInstance item : getInventory().getItems()) {
			if (item != null)
				getInventory().saveItem(item, item.getRecordingColumns() != 0 ? CUserInventory.COL_SAVE_ALL : 0);
		}
	}

    /** A temporarily deferred item is recaptured on the next autosave attempt. */
    public boolean saveInventoryIfReady() {
        if (noPlayerCK || noPlayerck2) return true;
        return getInventory().SendSaveItemInfo(getCacheDSessionEpoch());
    }

	private int _maxweight = 0;

	public int getMaxWeight() {
		try {
			_maxweight = GetStatCarryWeight();
			_maxweight += getWeightReduction();
		} catch (Exception e) {
			e.printStackTrace();
		}
		return _maxweight;
	}

	public boolean isFastMovable() {
		return (hasSkillEffect(L1SkillId.HOLY_WALK) || hasSkillEffect(L1SkillId.MOVING_ACCELERATION));
	}

	public boolean isBlood_lust() {
		return hasSkillEffect(L1SkillId.BLOOD_LUST);
	}

	public int getBraveSpeed() {
		// 환술 용기속도
		if (hasSkillEffect(L1SkillId.STATUS_FRUIT))
			return isPassive(PassiveID.DARK_HORSE.toInt()) ? 3 : 4;
		return super.getBraveSpeed();
	}

	private byte statusBraveMode = 1;

	public int getStatusBraveMode() {
		return statusBraveMode;
	}

	public void setStatusBraveMode(int mode) {
		statusBraveMode = (byte) mode;
		setBraveSpeed(mode);
	}

	public boolean isBrave() {
		return (hasSkillEffect(L1SkillId.STATUS_BRAVE) );
	}

	public boolean isElfBraveMagicShort() {
		return hasSkillEffect(L1SkillId.DANCING_BLADES) || hasSkillEffect(L1SkillId.SAND_STORM);
	}

	public boolean isElfBraveMagicLong() {
		return hasSkillEffect(L1SkillId.HURRICANE);
	}

    // Progress belongs to the same PC owner as the parent effect and normal attacks.
    private transient volatile byte focusWaveLevel;
    private transient int focusWaveSession;
    private transient long focusWaveOwnerLife;
    private transient long focusWaveTargetIdentity;
    private transient long focusWaveTargetLife;

    public int getFocusWaveLevel() {
        final int level = focusWaveLevel;
        if (level == 0 || focusWaveSession != getSessionStamp() || !isElf() || isDead()
                || isLogoutStarted() || !hasSkillEffect(L1SkillId.FOCUS_WAVE)) return 0;
        return focusWaveOwnerLife == focusWaveLifeOf(this) ? level : 1;
    }

    public int getFocusWaveBraveMode() {
        final int level = getFocusWaveLevel();
        return level == 0 ? 0 : level + 9;
    }

    public void startFocusWaveFromOwner() {
        focusWaveSession = getSessionStamp();
        focusWaveOwnerLife = focusWaveLifeOf(this);
        focusWaveTargetIdentity = focusWaveTargetLife = 0L;
        focusWaveLevel = 1;
    }

    public void clearFocusWaveFromOwner() {
        focusWaveLevel = 0;
        focusWaveTargetIdentity = focusWaveTargetLife = 0L;
    }

    public static long focusWaveLifeOf(L1Character target) {
        // SmartID identifies a world registration; these revisions detect reuse within it.
        final int life = switch (target) {
            case L1PcInstance pc -> pc._deathTaskGeneration;
            case L1NpcInstance npc -> npc.npcEventEpoch();
            default -> 0;
        };
        return ((long) target.terrainPublicationRevision() << 32) | Integer.toUnsignedLong(life);
    }

    public void onFocusWaveHitFromOwner(long targetIdentity, long targetLife) {
        final int level = getFocusWaveLevel();
        if (level == 0 || targetIdentity == 0L) return;

        final long ownerLife = focusWaveLifeOf(this);
        int next = 1;
        if (focusWaveOwnerLife != ownerLife || focusWaveTargetIdentity != targetIdentity
                || focusWaveTargetLife != targetLife) {
            focusWaveOwnerLife = ownerLife;
            focusWaveTargetIdentity = targetIdentity;
            focusWaveTargetLife = targetLife;
        } else {
            final AttackSkillChanceConfig.Settings rates = AttackSkillChanceConfig.get();
            final int chance = switch (level) {
                case 1 -> rates.focusWave1Chance();
                case 2 -> rates.focusWave2Chance();
                case 3 -> rates.focusWave3Chance();
                default -> 0;
            };
            if (chance == 0 || (chance < 100 && GameRandom.nextInt(100) >= chance)) return;
            next = level == 3 ? 1 : level + 1;
        }

        if (focusWaveLevel != next) {
            final int remain = getSkillEffectTimeSec(L1SkillId.FOCUS_WAVE);
            if (remain < 0) return;
            focusWaveLevel = (byte) next;
            SC_SkillBrave.send(this, getId(), next + 9, remain);
            SC_SkillBrave.broadcastFast(this, getId(), next + 9, 0);
        }
    }
	public boolean isDragonPearl() {
		return (hasSkillEffect(L1SkillId.STATUS_DRAGON_PEARL) || hasSkillEffect(L1SkillId.잠재력진주)||  getPearl() == 1);
	}

	public boolean isElfBrave() {
		return (hasSkillEffect(L1SkillId.STATUS_ELFBRAVE));
	}

	public boolean isFruit() {
		return hasSkillEffect(L1SkillId.STATUS_FRUIT);
	}

	private int _pearl;

	public int getPearl() {
		return _pearl;
	}

	public void setPearl(int i) {
		_pearl = i;
	}
	
	private static final long DELAY_INVIS = 3000L;

	private volatile long _invisDelayUntil = 0L;

	public void beginInvisTimer() {
	    _invisDelayUntil = System.currentTimeMillis() + DELAY_INVIS;
	}

	public boolean isInvisDelay() {
	    return System.currentTimeMillis() < _invisDelayUntil;
	}

	public void clearInvisDelay() {
	    _invisDelayUntil = 0L;
	}


    public void addExp(int exp) {
        ExpInc(exp, false);
    }

    /** Apply an already calculated award. S_STATUS carries EXP and kills in the
     * same frame, so publish the count with the existing level/status update. */
    public void ExpInc(int exp, boolean countKill) {
        // Same lock/order as character snapshots: EXP, level, earned growth and
        // totals form one captured state. Do not hold this monitor while waiting
        // for the user lock (snapshot getters also use this monitor).
        lockUserState();
        try {
            if (Config.STANDBY_SERVER) return;
            final int oldExp = _exp;
            // A large reward must reach the cap before narrowing to the
            // unsigned DB range. Integer wraparound would cause a level loss.
            _exp = Math.clamp((long) oldExp + exp, 0, ExpTable.MAX_EXP);
            final boolean kill = countKill && exp > 0;
            if (kill) monsterkill++;
            if (_exp != oldExp) {
                // A legacy level-zero row establishes its baseline silently.
                final boolean silent = getLevel() == 0;
                onChangeExp();
                if (kill && silent) SC_OwnCharStatus.send(this);
            } else if (kill) {
                SC_OwnCharStatus.send(this);
            }
        } finally { unlockUserState(); }
    }

    /** Install a durable EXP credit before releasing its character save barrier.
     * Level-up effects run on the game owner after the receipt releases its gates.
     */
    public void publishCommittedExperience(int credit) {
        if (credit <= 0) return;
        lockUserState();
        try {
            _exp = (int) Math.min(ExpTable.MAX_EXP, (long) _exp + credit);
        } finally {
            unlockUserState();
        }
    }

	public void onChangeLawful() {
	    final int lawful = getLawful();

	    SC_Lawful.send(this, getId(), lawful);
	    SC_Lawful.broadcastFast(this, getId(), lawful);

	    if (Config.바포시스템) {
	        CIOThreadCallback.LawfulBonus(this);
	    }
	}
	
	@Override
	public void addLawful(int value) {
	    final int oldLawful = getLawful();

	    super.addLawful(value);

	    if (getLawful() != oldLawful) {
	        onChangeLawful();
	    }
	}

	public void addContribution(int contribution) {
        if (townMembership.townId() > 0) townMembership.earn(contribution);
    }

	
    private static final VarHandle LEVEL_GIFT_RETRY_PENDING;
    static {
        if (ExpTable.MAX_LEVEL >= 2 * Long.SIZE)
            throw new ExceptionInInitializerError("Level gifts exceed the one-time flag capacity");
        try {
            LEVEL_GIFT_RETRY_PENDING = MethodHandles.lookup().findVarHandle(
                    L1PcInstance.class, "levelGiftRetryPending", boolean.class);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    // After login publication, only the character's CIO owner accesses these flags.
    // Ledger level zero marks legacy migration and is stored separately.
    private long _oneTimeFlagsLow;
    private long _oneTimeFlagsHigh;
    private boolean _levelGiftMigrated;
    private boolean _levelGiftSnapshotLoaded;
    private volatile boolean levelGiftRetryPending;

    private static void CheckOneTimeLevel(int level) {
        if (level < 1 || level > ExpTable.MAX_LEVEL || level >= 2 * Long.SIZE)
            throw new IllegalArgumentException("Invalid level gift: " + level);
    }

    private boolean GetOneTimeFlag(int level) {
        CheckOneTimeLevel(level);
        return level < Long.SIZE ? (_oneTimeFlagsLow & (1L << level)) != 0L
                : (_oneTimeFlagsHigh & (1L << (level - Long.SIZE))) != 0L;
    }

    private void SetOneTimeFlag(int level) {
        CheckOneTimeLevel(level);
        if (level < Long.SIZE) _oneTimeFlagsLow |= 1L << level;
        else _oneTimeFlagsHigh |= 1L << (level - Long.SIZE);
    }

    /** Called by the existing User timer on the socket's CIO owner. */
    public void RetryOutstandingLevelGifts() {
        if (levelGiftRetryPending) settleOutstandingLevelGifts();
    }

    public static int[] readLevelGiftSnapshot(int characterId) {
        int[] levels = new int[8];
        int count = 0;
        try (java.sql.Connection con = l1j.server.DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT gift_level FROM character_level_gifts WHERE char_id=?")) {
            ps.setInt(1, characterId);
            try (ResultSet rows = ps.executeQuery()) {
                while (rows.next()) {
                    final int giftLevel = rows.getInt(1);
                    if (rows.wasNull())
                        throw new java.sql.SQLException("NULL persisted gift level: " + characterId);
                    // Level zero is the migration marker; all gift levels must fit the EXP table.
                    if (giftLevel < 0 || giftLevel > ExpTable.MAX_LEVEL)
                        throw new java.sql.SQLException("Invalid persisted gift level: " + giftLevel);
                    if (count == levels.length)
                        levels = java.util.Arrays.copyOf(levels, levels.length << 1);
                    levels[count++] = giftLevel;
                }
            }
        } catch (java.sql.SQLException failure) {
            throw new IllegalStateException("Level gift ledger load failed: " + characterId, failure);
        }
        return java.util.Arrays.copyOf(levels, count);
    }

    public void applyLevelGiftSnapshot(int[] levels) {
        if (levels == null) throw new IllegalArgumentException("Missing level gift ledger snapshot");
        final CUserSocket session = getNetConnection();
        if (session != null && CIOThreadCallback.currentShardIndex() != session.affinityShard())
            throw new IllegalStateException("Level gift snapshot must be applied on the character owner");
        // Build and validate both words before publishing any part of the snapshot.
        long low = 0L;
        long high = 0L;
        boolean migrated = false;
        for (int level : levels) {
            if (level < 0 || level > ExpTable.MAX_LEVEL)
                throw new IllegalArgumentException("Invalid level gift ledger level: " + level);
            if (level == 0) migrated = true;
            else if (level < Long.SIZE) low |= 1L << level;
            else high |= 1L << (level - Long.SIZE);
        }
        _oneTimeFlagsLow = low;
        _oneTimeFlagsHigh = high;
        _levelGiftMigrated = migrated;
        _levelGiftSnapshotLoaded = true;
    }

    /** Grant rewards and mark their independent durable ledger in one receipt.
     * The first settlement imports historical QUEST_END flags conservatively,
     * without rewriting any regular quest. Unclear legacy overlaps are not
     * guessed to be unpaid: they stay marked claimed to prevent duplicate items.
     */
    public void settleOutstandingLevelGifts() {
        final CUserSocket session = getNetConnection();
        if (session == null || !session.isCurrentCharacter(this) || isLogoutStarted()) return;
        final int owner = session.affinityShard();
        if (owner < 0) return;
        if (CIOThreadCallback.currentShardIndex() != owner) {
            // Experience may be awarded with the User lock held. Publish only
            // the retry request here; the CIO owner will read the flags and level.
            levelGiftRetryPending = true;
            return;
        }
        // Acquire the foreign level update and consume its request together.
        // A request arriving after this exchange remains set for the next tick.
        if (levelGiftRetryPending) LEVEL_GIFT_RETRY_PENDING.getAndSet(this, false);
        if (!_levelGiftSnapshotLoaded) return;
        if (!session.ownsReadyGameSession() || isItemTransferBusy()
                || getTradeID() != 0 || isTradeResolving()) {
            levelGiftRetryPending = true;
            return;
        }
        final int characterId = getId();
        final CacheD cache = CacheD.getInstance();
        if (cache.isOwnerPersistenceBlocked(characterId) || !cache.isWarehouseOwnerIdle(characterId)) {
            levelGiftRetryPending = true;
            return;
        }
        final boolean migrate = !_levelGiftMigrated;
        final ArrayList<Integer> due = new ArrayList<>();
        final ArrayList<Integer> legacy = new ArrayList<>();
        boolean hasEligible = false;
        for (int lv = 1, level = getLevel(); lv <= level; lv++) {
            CharactersGiftItemTable.Item[] gifts = CharactersGiftItemTable.getInstance().getItems(lv);
            if (gifts == null) continue;
            boolean eligible = false;
            for (CharactersGiftItemTable.Item gift : gifts) {
                if (gift != null && gift.getType() == getType()) {
                    eligible = true;
                    break;
                }
            }
            if (!eligible) continue;
            hasEligible = true;
            if (GetOneTimeFlag(lv)) continue;
            if (migrate && getQuest().get_step(lv) == CQuestSystem.QUEST_END)
                legacy.add(lv);
            else due.add(lv);
        }
        if (!hasEligible || (due.isEmpty() && legacy.isEmpty() && !migrate)) return;
        final int giftKey = CacheD.accountOrderKey("level-gifts:" + characterId);
        if (cache.isOwnerPersistenceBlocked(giftKey) || !cache.isWarehouseOwnerIdle(giftKey)) {
            levelGiftRetryPending = true;
            return;
        }
        try (l1j.server.server.model.inventory.L1InventoryTransaction tx =
                l1j.server.server.model.inventory.L1InventoryTransaction.begin(this, giftKey)) {
            for (int lv : due) {
                CharactersGiftItemTable.Item[] gifts = CharactersGiftItemTable.getInstance().getItems(lv);
                if (gifts == null) throw new IllegalStateException("Level gift configuration changed: " + lv);
                boolean eligible = false;
                for (CharactersGiftItemTable.Item gift : gifts) {
                    if (gift == null || gift.getType() != getType()) continue;
                    eligible = true;
                    final l1j.server.server.templates.L1Item template =
                            CObjectDB.GetItem(gift.getItemId());
                    if (template == null || gift.getCount() <= 0)
                        throw new IllegalStateException("Invalid level gift: " + lv);
                    L1ItemInstance reward = new L1ItemInstance(template, gift.getCount());
                    reward.setId(l1j.server.server.IdFactory.getInstance().nextId());
                    reward.setEnchantLevel(gift.getEnchant());
                    reward.setAttrEnchantLevel(gift.getAttrLevel());
                    reward.setBless(gift.getBless());
                    reward.setIdentified(true);
                    if (tx.grant(reward) == null)
                        throw new IllegalStateException("Level gift inventory capacity: " + lv);
                }
                if (!eligible)
                    throw new IllegalStateException("Level gift class configuration changed: " + lv);
            }
            tx.requireTables("character_level_gifts");
            tx.sql(con -> {
                if (migrate) {
                    // A second session must not silently replay a stale snapshot.
                    try (PreparedStatement lock = con.prepareStatement(
                            "SELECT gift_level FROM character_level_gifts WHERE char_id=? AND gift_level=0 FOR UPDATE")) {
                        lock.setInt(1, characterId);
                        try (ResultSet rows = lock.executeQuery()) {
                            if (rows.next()) throw new java.sql.SQLException("Level gift legacy migration already completed");
                        }
                    }
                    for (int lv : legacy) {
                        try (PreparedStatement lock = con.prepareStatement(
                                "SELECT quest_step FROM character_quests WHERE char_id=? AND quest_id=? FOR UPDATE")) {
                            lock.setInt(1, characterId);
                            lock.setInt(2, lv);
                            try (ResultSet rows = lock.executeQuery()) {
                                if (!rows.next())
                                    throw new java.sql.SQLException("Legacy level gift step missing: " + lv);
                                final int step = rows.getInt(1);
                                if (rows.wasNull() || step != CQuestSystem.QUEST_END)
                                    throw new java.sql.SQLException("Legacy level gift step changed: " + lv);
                            }
                        }
                    }
                    for (int lv : due) {
                        // A legacy QUEST_END arriving after the login snapshot
                        // cannot be mistaken for permission to award twice.
                        try (PreparedStatement lock = con.prepareStatement(
                                "SELECT quest_step FROM character_quests WHERE char_id=? AND quest_id=? FOR UPDATE")) {
                            lock.setInt(1, characterId);
                            lock.setInt(2, lv);
                            try (ResultSet rows = lock.executeQuery()) {
                                if (rows.next()) {
                                    final int step = rows.getInt(1);
                                    if (rows.wasNull())
                                        throw new java.sql.SQLException("NULL legacy gift quest step: " + lv);
                                    if (step == CQuestSystem.QUEST_END)
                                        throw new java.sql.SQLException("Legacy gift completed during settlement: " + lv);
                                }
                            }
                        }
                    }
                }
                // The PRIMARY KEY(char_id,level) rejects any duplicate, including
                // concurrent logins, rather than updating or overwriting rows.
                try (PreparedStatement write = con.prepareStatement(
                        "INSERT INTO character_level_gifts (char_id,gift_level) VALUES (?,?)")) {
                    write.setInt(1, characterId);
                    for (int lv : legacy) { write.setInt(2, lv); write.executeUpdate(); }
                    for (int lv : due) { write.setInt(2, lv); write.executeUpdate(); }
                    if (migrate) { write.setInt(2, 0); write.executeUpdate(); }
                }
            });
            tx.onFailure(() -> _log.warning("Level gift settlement rolled back: " + characterId));
            tx.commit(() -> {
                if (migrate) _levelGiftMigrated = true;
                for (int lv : legacy) SetOneTimeFlag(lv);
                for (int lv : due) {
                    SetOneTimeFlag(lv);
                    SC_ChatPacket.sendDirect(this, "Level(" + lv + ")퀘스트를 완료 하였습니다.");
                }
            });
        } catch (RuntimeException failure) {
            final String reason = failure.getMessage();
            if ("Prior warehouse DB write not yet committed".equals(reason)
                    || "Prior party DB write not yet committed".equals(reason)
                    || "Inventory owner unavailable or busy".equals(reason)) {
                // A competing admission won after the idle check. No reward was published.
                levelGiftRetryPending = true;
            } else {
                _log.log(Level.WARNING, "Level gift settlement failed: " + characterId, failure);
            }
        }
    }

	/** 해당레벨 이상시 조건을 출력한다 **/
    private l1j.server.server.model.HpMpGrowthHistory hpMpGrowth;
    private boolean warnedLegacyGrowth;

    public String encodeHpMpGrowth() {
        lockUserState();
        try { return hpMpGrowth == null ? null : hpMpGrowth.encode(); }
        finally { unlockUserState(); }
    }
    public void restoreHpMpGrowth(String encoded) {
        lockUserState();
        try { hpMpGrowth = l1j.server.server.model.HpMpGrowthHistory.decode(encoded); }
        finally { unlockUserState(); }
    }
    public void completeStatResetGrowth(l1j.server.server.model.HpMpGrowthHistory history) {
        lockUserState();
        try { hpMpGrowth = history; warnedLegacyGrowth = false; }
        finally { unlockUserState(); }
    }
    /** Called on the character owner; same snapshot/SQL stores deltas and totals. */
    public void applyHpMpLevelTransition(int from, int to) {
        lockUserState();
        try { applyHpMpLevelTransitionOwned(from, to); }
        finally { unlockUserState(); }
    }
    private void applyHpMpLevelTransitionOwned(int from, int to) {
        if (from < 1 || to < 1 || from > 127 || to > 127)
            throw new IllegalArgumentException("Invalid HP/MP level transition");
        if (hpMpGrowth == null) hpMpGrowth = new l1j.server.server.model.HpMpGrowthHistory(from);
        final int step = to > from ? 1 : -1;
        for (int level = from; level != to;) {
            int target = level + step;
            int earnedLevel = step > 0 ? target : level;
            if (earnedLevel <= hpMpGrowth.floorLevel()) {
                // Unknown legacy levels are preserved, not randomly subtracted.
                // Regaining these same levels grants no second HP/MP reward.
                if (!warnedLegacyGrowth) {
                    _log.warning("HP/MP legacy growth retained below history baseline: char=" + getId());
                    warnedLegacyGrowth = true;
                }
            } else if (step < 0) {
                addBaseMaxHp((short) -hpMpGrowth.hp(earnedLevel), false);
                addBaseMaxMp(-hpMpGrowth.mp(earnedLevel), false);
            } else if (hpMpGrowth.known(earnedLevel)) {
                addBaseMaxHp((short) hpMpGrowth.hp(earnedLevel), false);
                addBaseMaxMp(hpMpGrowth.mp(earnedLevel), false);
            } else {
                int oldHp = getBaseMaxHp(), oldMp = getBaseMaxMp();
                addBaseMaxHp(CPCParamDB.increaseHp(getType(), (byte) GetStatCon()), false);
                addBaseMaxMp(CPCParamDB.increaseMp(getType(), (byte) GetStatWis()), false);
                hpMpGrowth.record(earnedLevel, getBaseMaxHp() - oldHp, getBaseMaxMp() - oldMp);
            }
            level = target;
        }
    }

    private void refreshLegacyAdvanceAfterLevelChange() {
        if (!hasSkillEffect(L1SkillId.어드밴스)) return;
        if (hasSkillEffect(L1SkillId.ADVANCE_SPIRIT)) {
            removeSkillEffect(L1SkillId.ADVANCE_SPIRIT);
        } else {
            PcPassiveEffects.refreshLegacyAdvanceFromOwner(this);
            if (isInParty()) getParty().refreshPartyMemberStatus(this);
        }
        sendVitalUpdate(VITAL_HP | VITAL_MP);
    }

    private void levelUp() {

		SC_REST_EXP_INFO_NOTI.send(this);
		RankUserLoader.getInstance().onUser(this);

        // Tutorial exit uses the same committed membership lifecycle as /leave.
        String BloodName = getClanname();
        if (BloodName != null && ((getLevel() >= Config.신규혈맹보호레벨
                && BloodName.equalsIgnoreCase(Config.신규혈맹이름))
                || BloodName.equalsIgnoreCase("초보"))) {
            final L1Clan clan = CWorld.getInstance().getClan(getClanid());
            if (clan != null) {
                l1j.server.server.model.L1ClanJoin.LeaveMember(clan, this, () -> {
                    TeleportToLocation(getX(), getY(), getMapId(), getHeading(), 169, false, false);
                    save();
                    saveInventory();
                });
            }
        }

		refreshLegacyAdvanceAfterLevelChange();
		
		
		
		if (getLevel() > 90 && getTitle().contains(Config.GAME_SERVER_NAME)) {
			setTitle("");
			SC_CharTitle.send(this, getId(), "");
			SC_CharTitle.broadcast(this, getId(), "");
		}


		this.setCurrentHp(getMaxHp());
		this.setCurrentMp(getMaxMp());

		
		resetBaseAc();
		resetBaseMr();
		if (getLevel() > getHighLevel() && getReturnStat() == 0) {
			setHighLevel(getLevel());
		}

		try {
			save();
		} catch (Exception e) {
			e.printStackTrace();
		}

		// Level gifts and their completion flags must share one durable receipt.
		// Also retried after inventory restoration on login, even if DB level
		// was saved just before a previous crash interrupted this settlement.
		settleOutstandingLevelGifts();
		CQuestSystem quest = getQuest();
		// TODO 스냅퍼 개방
		int lv59_step = quest.get_step(CQuestSystem.QUEST_SLOT59);
		if (getLevel() == 59 && lv59_step != CQuestSystem.QUEST_END) {
			SC_PacketBox.send(this, SC_PacketBox.GREEN_MESSAGE, "Lv.59 귀걸이개방이 가능해졌습니다.");
			SC_NewCreateItem.sendSubtype(this, SC_NewCreateItem.신규패킷10, 0);
		}
		int lv76_step = quest.get_step(CQuestSystem.QUEST_SLOT76);
		if (getLevel() == 76 && lv76_step != CQuestSystem.QUEST_END) {
			SC_PacketBox.send(this, SC_PacketBox.GREEN_MESSAGE, "Lv.76 반지개방이 가능해졌습니다.");
		}
		int lv81_step = quest.get_step(CQuestSystem.QUEST_SLOT81);
		if (getLevel() == 81 && lv81_step != CQuestSystem.QUEST_END) {
			SC_PacketBox.send(this, SC_PacketBox.GREEN_MESSAGE, "Lv.81 반지개방이 가능해졌습니다.");
		}

		if (getLevel() >= 51 && getLevel() - 50 > getBonusStats() && GetStatAmount() < 210) {
			int upstat = (getLevel() - 50) - (getBonusStats());
			String s = Integer.toString(upstat);
			SC_MessageYN.send(this, 479, s);
		}
		if (getLevel() > 1 && getLevel() <= Config.Lineage_Buff) {
			SC_InventoryIcon.iconNewUnLimit(this, L1SkillId.HUNTER_BLESS3, 4126, true);
		} else {
			SC_InventoryIcon.icoEnd(this, L1SkillId.HUNTER_BLESS3);
		}

		if (getLevel() > 1 && getLevel() <= Config.Start_Char_Boho) {
			SC_InventoryIcon.iconNewUnLimit(this, L1SkillId.Start_BUFF, 3804, true);
		} else {
			SC_InventoryIcon.icoEnd(this, L1SkillId.Start_BUFF);
		}

		if (getLevel() >= 75) { // 천상의 계곡
			if (getMapId() == 1911 || getMapId() == 1912) {
				this.TeleportToLocation(33438, 32805, 4, 5, 169, true, false);
			}
		}
		if (getLevel() >= Config.New_Cha1) { // 말하는섬 던전
			if ((getMapId() >= 1 && getMapId() <= 2) || getMapId() == 785) {
				int[] loc = L1TownLocation.getGetBackLoc(L1TownLocation.TOWNID_GIRAN);
				this.TeleportToLocation(loc[0], loc[1], loc[2], this.getHeading(), 169, true, false);
			}
		}
		if (getLevel() >= 70) { // 본섭은 52렙까지 가능하다.
			if (getMapId() == 777) { // 버림받은 사람들의 땅(그림자의 신전)
				this.TeleportToLocation(34043, 32184, 4, 5, 169, true, false);
			} else if (getMapId() == 778 || getMapId() == 779) {
				this.TeleportToLocation(32608, 33178, 4, 5, 169, true, false);
			} else if (getMapId() == 2010) {
				int[] loc = L1TownLocation.getGetBackLoc(L1TownLocation.TOWNID_SILVER_KNIGHT_TOWN);
				this.TeleportToLocation(loc[0], loc[1], loc[2], this.getHeading(), 169, true, false);
			}
		}


		setAttackSpeed();
        PublishVitalChanges(true, true);
		SC_CHAR_STAT.sendCreate(this, this, 8, SC_CHAR_STAT.Stat_Con);
		SC_CHAR_STAT.sendCreate(this, this, 8, SC_CHAR_STAT.Stat_Wis);
		SC_OwnCharStatus.send(this);
	}

    private void levelDown() {

		SC_REST_EXP_INFO_NOTI.send(this);

		resetBaseAc();
		resetBaseMr();

		if (!isGm() && Config.LEVEL_DOWN_RANGE != 0) {
			if (getHighLevel() - getLevel() == Config.LEVEL_DOWN_RANGE - 1) {
				SC_SystemMessage.send(this, "한번 더 레벨 다운시 캐릭터가 압류 됩니다.");

			}
			if (!isGm() && getHighLevel() - getLevel() >= Config.LEVEL_DOWN_RANGE) {
				SC_ServerMessage.send(this, 64);
				SC_Disconnect.send(this);
				_log.info(String.format("레벨 다운의 허용 범위를 넘었기 때문에 %s를 강제 절단 했습니다.", getName()));
			}
		}
		refreshLegacyAdvanceAfterLevelChange();
		
		try {
			save();
		} catch (Exception e) {
			e.printStackTrace();
		}
		setAttackSpeed();
        PublishVitalChanges(true, true);
		SC_CHAR_STAT.sendCreate(this, this, 8, SC_CHAR_STAT.Stat_Con);
		SC_CHAR_STAT.sendCreate(this, this, 8, SC_CHAR_STAT.Stat_Wis);
		SC_OwnCharStatus.send(this);
	}

    public boolean IsObserving() {
        return m_bIsObserving;
    }

    public boolean isGhost() {
        return IsObserving();
    }

    public synchronized void ObserverStart(int x, int y, short mapId, int seconds) {
        if (IsObserving() || isLogoutStarted()) return;
        final L1Map oldMap = getMap();
        final CInstantZone<?> oldZone = CInstantZoneManager.destination(oldMap.getId());
        observingOriginX = getX();
        observingOriginY = getY();
        observingOrigin = oldZone != null && oldZone.map() == oldMap ? oldZone : oldMap;
        final int generation = ++observingGeneration;
        final int session = getSessionStamp();
        final int previousTeleport = teleportTimerEpoch;
        m_bIsObserving = true;
        try {
            TeleportToLocation(x, y, mapId, getHeading(), 169, true, false);
            observerOutboundTeleport = teleport && teleportTimerEpoch != previousTeleport;
        } catch (RuntimeException failure) {
            clearObserver();
            throw failure;
        }
        if (seconds > 0 && !CIOThreadCallback.getInstance()
                .scheduleObserver(this, session, generation, seconds * 1000L)) {
            // Refusing the deadline must not strand a finite observer at the destination.
            clearObserver();
            if (observerOutboundTeleport) finishTeleport(teleportTimerEpoch);
        }
    }

    public boolean ObserverTimerCurrent(int session, int generation) {
        return observingGeneration == generation && IsObserving()
                && getSessionStamp() == session && !isLogoutStarted();
    }

    public synchronized void CancelObserverDeadline(int session) {
        if (getSessionStamp() == session && IsObserving()) observingGeneration++;
    }

    public synchronized void OnObserverDeadline(int session, int generation, long smartId) {
        final CUserSocket socket = getNetConnection();
        if (CServerTimer.ownerSignalsOpen() && ObserverTimerCurrent(session, generation) && socket != null
                && socket.isCurrentCharacter(this) && CWorld.getInstance().findObjectBySmartId(smartId) == this) {
            ObserverEnd();
        }
    }

    public synchronized void ObserverEnd() {
        if (!IsObserving()) return;
        final Object origin = observingOrigin;
        final int x = observingOriginX;
        final int y = observingOriginY;
        clearObserver();
        final CInstantZone<?> zone = origin instanceof CInstantZone<?> instance ? instance : null;
        final L1Map map = zone != null ? zone.map() : (L1Map) origin;
        if (observerOutboundTeleport) {
            // Exit can arrive before the outbound teleport completes (including after the client ACK re-arms it).
            finishTeleport(teleportTimerEpoch);
            if (getMap() == map && getX() == x && getY() == y) return;
        }
        final boolean validOrigin = map != null && L1WorldMap.getInstance().findMap(map.getId()) == map
                && CInstantZoneManager.destination(map.getId()) == zone;
        // The old return path passed heading 0 to TeleportToLocation, which ignores heading.
        teleportToLocation(x, y, validOrigin ? map : null, zone, 169, true, false);
    }

    private void clearObserver() {
        m_bIsObserving = false;
        observingOrigin = null;
        observingGeneration++;
    }

	
	@Override
	public void setPoisonEffect(int effectId) {
		SC_Poison.send(this, getId(), effectId);
		if (!isGmInvis() && !isGhost() && !isInvisble()) {
			SC_Poison.broadcast(this, getId(), effectId);
		}
	}

    @Override
    public void healHp(int pt) {
        if (pt == 0) return;
        // A heal from a potion/trap may race another controller's damage.
        // Preserve HP and party notifications without a blind
        // read-modify-write that overwrites an intervening hit.
        final long hpChange = changeHpAtomicPair((long) pt);
        if (hpChange < 0L) return;
        final int oldHp = (int) (hpChange >>> 32);
        final int newHp = (int) hpChange;
        if (oldHp == newHp) return;
        sendVitalUpdate(VITAL_HP);
        if (isInParty()) getParty().refreshPartyMemberStatus(this);
    }

    /** Trigger recovery can be reversed by Death Heal. Do not re-enter the attack pipeline. */
    public boolean ApplyItemTriggerHp(L1Character attacker, int delta) {
        if (delta == 0 || isDead() || isLogoutStarted()) return false;
        final long change = changeHpAtomicPair(delta);
        if (change < 0L) return false;
        final int before = (int) (change >>> 32);
        final int after = (int) change;
        if (before == after) return false;
        if (after == 0) {
            finishLethalDamage(attacker, -delta, true);
        } else {
            sendVitalUpdate(VITAL_HP);
            if (isInParty()) getParty().refreshPartyMemberStatus(this);
        }
        return true;
    }

    /** The hit handler publishes both vitals together after recovery. */
    public int ApplyHalphasBlessingRecovery(L1Character attacker, int hpDelta, int manaDelta) {
        if (isDead() || getCurrentHp() <= 0 || isLogoutStarted()) return 0;
        int changed = 0;
        if (hpDelta != 0) {
            final long hpChange = changeHpAtomicPair(hpDelta);
            if (hpChange < 0L) return 0;
            final int before = (int) (hpChange >>> 32);
            final int after = (int) hpChange;
            if (after == 0) {
                finishLethalDamage(attacker, -hpDelta, true);
                return -1;
            }
            if (after != before) changed |= VITAL_HP;
        }
        if (getCurrentHp() > 0 && !isDead() && !isLogoutStarted() && increaseMpAtomic(manaDelta))
            changed |= VITAL_MP;
        return changed;
    }

    public boolean ApplyItemTriggerMp(int amount) {
        if (isDead() || getCurrentHp() <= 0 || isLogoutStarted() || !increaseMpAtomic(amount)) return false;
        sendVitalUpdate(VITAL_MP);
        if (isInParty()) getParty().refreshPartyMemberStatus(this);
        return true;
    }

	@Override
	public void addDg(int i) {
		super.addDg(i);
		SC_OwnCharAttrDef.send(this);
	}

	@Override
	public int getKarma() {
		return GetKarma();
	}

	@Override
	public void setKarma(int karma) {
		SetKarma(karma);
	}

	public int GetKarma() {
		return (int) karmaAndReceiptRevision;
	}

	public void SetKarma(int karma) {
		final long value = Integer.toUnsignedLong(ClampKarma(karma));
		long state;
		do {
			state = karmaAndReceiptRevision;
		} while (!KARMA_STATE.compareAndSet(this, state, (state & 0xFFFFFFFF00000000L) | value));
	}

	public void ChangeKarmaByDelta(int delta) {
		changeKarmaAndRevision(delta, 0);
	}

	private int changeKarmaAndRevision(int delta, int revisionIncrement) {
		long state;
		long updated;
		int revision;
		do {
			state = karmaAndReceiptRevision;
			revision = (int) (state >>> 32) + revisionIncrement;
			final int karma = ClampKarma((int) state + delta);
			updated = ((long) revision << 32) | Integer.toUnsignedLong(karma);
		} while (!KARMA_STATE.compareAndSet(this, state, updated));
		return revision;
	}

	public static int ClampKarma(int karma) {
		return Math.clamp(karma, -MAX_KARMA, MAX_KARMA);
	}

	/** Both values must come from the same instant for a CacheD save. */
	public long captureKarmaForSave() {
		return karmaAndReceiptRevision;
	}

    /** Caller owns the permanent-stat mutation and its matching snapshot boundary. */
    public void publishPermanentStatRevision() {
        // A save copies the permanent stats under this same User lock.
        lockUserState();
        try {
            CacheD.getInstance().publishCharacterReceiptRevision(getId(), getCacheDSessionEpoch(),
                    changeKarmaAndRevision(0, 1));
        } finally {
            unlockUserState();
        }
    }

    public int applyKarmaReceipt(int delta) {
        return changeKarmaAndRevision(delta, 1);
    }

	public int GetKarmaLevel() {
		final int karma = GetKarma();
		final int level = karmaLevel(Math.abs(karma));
		return karma < 0 ? -level : level;
	}

	public int GetKarmaPercent() {
		final int magnitude = Math.abs(GetKarma());
		final int level = karmaLevel(magnitude);
		if (level == 0) return 0;
		final int lower = KARMA_POINTS[level - 1];
		return 100 * (magnitude - lower) / (KARMA_POINTS[level] - lower);
	}

	private static int karmaLevel(int magnitude) {
		int level = 0;
		while (level < KARMA_POINTS.length - 1 && magnitude >= KARMA_POINTS[level]) level++;
		return level;
	}

	public Timestamp getLastPk() {
		return _lastPk;
	}

	public void setLastPk(Timestamp time) {
		_lastPk = time;
	}

	public void setLastPk() {
		_lastPk = new Timestamp(System.currentTimeMillis());
	}

	public Timestamp getDeleteTime() {
		return _deleteTime;
	}

	public void setDeleteTime(Timestamp time) {
		_deleteTime = time;
	}

	@Override
	public int getMagicLevel() {
		return getBaseMLByLevelClass();
	}


	public boolean setPumpedCarryArmorAndAccuracy(long value) {
		final long previous = pumpedCarryArmorAndAccuracy;
		if (previous == value) return false;
		pumpedCarryArmorAndAccuracy = value;
		return (short) previous != (short) value;
	}

	public int getWeightReduction() {
		return _weightReduction + (short) pumpedCarryArmorAndAccuracy;
	}

	public void addWeightReduction(int i) {
		_weightReduction += i;
		try { SC_Weight.send(this); }
        catch (RuntimeException failure) { statNoticeFailed("weight", failure); }
	}

	public int getHasteItemEquipped() {
		return _hasteItemEquipped;
	}

	public void addHasteItemEquipped(int i) {
		_hasteItemEquipped += i;
	}

	public void removeHasteSkillEffect() {
		if (hasSkillEffect(L1SkillId.SLOW))
			removeSkillEffect(L1SkillId.SLOW);
		if (hasSkillEffect(L1SkillId.MOB_SLOW_1))
			removeSkillEffect(L1SkillId.MOB_SLOW_1);
		if (hasSkillEffect(L1SkillId.MOB_SLOW_18))
			removeSkillEffect(L1SkillId.MOB_SLOW_18);
		if (hasSkillEffect(L1SkillId.HASTE))
			removeSkillEffect(L1SkillId.HASTE);
		if (hasSkillEffect(L1SkillId.GREATER_HASTE))
			removeSkillEffect(L1SkillId.GREATER_HASTE);
		if (hasSkillEffect(L1SkillId.STATUS_HASTE))
			removeSkillEffect(L1SkillId.STATUS_HASTE);
	}

	private Timestamp _tamTime;

	public Timestamp getTamTime() {
		return _tamTime;
	}
	public void setTamTime(Timestamp time) {
		_tamTime = time;
	}
	

	public final synchronized void RefreshBasePDefend() {
		SetBasePDefend(calculateBaseAc(GetTotalStatDex(), getLevel()), false);
	}

    public final int calculateBaseAc(int dex, int level) {
        final int div = getBaseAcLevelDiv();
        return 10 + CPCParamDB.물리방어력(dex) - (div == 0 ? 0 : level / div);
    }

    /** Effective defense for a prospective permanent DEX/level without publishing either. */
    public final synchronized int projectEffectiveAc(int pureDex, int level) {
        final int totalDex = Math.clamp(pureDex + GetAddedStatDex(), 0, 127);
        return effectiveAcFromBase(calculateBaseAc(totalDex, level));
    }

	public void resetBaseAc() {
		ValidateParameters(VB_PDEFEND);
		if (getNetConnection() != null) SC_OwnCharAttrDef.send(this);
	}
	
	private int getBaseAcLevelDiv() {
	    if (isElf()) return 7;
	    if (isWizard() || isBlackwizard()) return 8;
	    if (isCrown() || isKnight() || isDarkelf() || isDragonknight() || isWarrior()) return 6;
	    return 0;
	}

	public final synchronized void RefreshBaseMDefend() {
		SetOrgMDefend(GetStatMDefend(getType()) + getLevel() / 2);
	}

	public void resetBaseMr() {
		ValidateParameters(VB_MDEFEND);
		SC_SPMR.send(this);
	}

	public void resetLevel() {
		setLevel(ExpTable.getLevelByExp(_exp));
	}

	public void refresh() {
		CheckChangeExp();
		resetBaseMr();
		resetBaseAc();	
	}

	public void checkChatInterval() {
		long nowChatTimeInMillis = System.currentTimeMillis();
		if (_chatCount == 0) {
			_chatCount++;
			_oldChatTimeInMillis = nowChatTimeInMillis;
			return;
		}

		long chatInterval = nowChatTimeInMillis - _oldChatTimeInMillis;
		if (chatInterval > 2000) {
			_chatCount = 0;
			_oldChatTimeInMillis = 0;
		} else {
			if (_chatCount >= 3) {
				setSkillEffect(L1SkillId.STATUS_CHAT_PROHIBITED, 120 * 1000);
				SC_SkillIconGFX.send(this, 36, 120);
				SC_ServerMessage.send(this, 153);
				_chatCount = 0;
				_oldChatTimeInMillis = 0;
			}
			_chatCount++;
		}
	}

    public void CheckChangeExp() {
        CheckChangeExp(false);
    }

    // The PC owns the applied level. During load this is the level restored
    // alongside EXP from the same row. A later CacheD write may still be
    // pending, so a fresh SQL lookup cannot identify unapplied growth.
    private void CheckChangeExp(boolean renewStats) {
        final int from, to, exp;
        lockUserState();
        try {
            from = getLevel();
            exp = getExp();
            to = ExpTable.getLevelByExp(exp);
            if (from == 0) {
                // Legacy rows without a level have no known growth baseline.
                setLevel(to);
                return;
            }
            if (from != to) {
                setLevel(to);
                applyHpMpLevelTransitionOwned(from, to);
            }
        } finally {
            unlockUserState();
        }
        if (from == to) {
            SC_OwnCharStatus.send(this);
            int percent = ExpTable.getExpPercentage(from, exp);
            if ((from >= 60 && from <= 64 && percent >= 10) || (from >= 65 && percent >= 5))
                removeSkillEffect(L1SkillId.레벨업보너스);
        } else if (from < to) {
            levelUp();
            if (getLevel() >= 60) {
                setSkillEffect(L1SkillId.레벨업보너스, 10800000);
                SC_PacketBox.send(this, 10800, true, true);
            }
            if (renewStats) RenewStat();
        } else {
            levelDown();
            if (renewStats) RenewStat();
            removeSkillEffect(L1SkillId.레벨업보너스);
        }
    }

	public void LoadCheckStatus() {
		checkStatus(true);
	}

	public void CheckStatus() {
		checkStatus(false);
	}

	private void checkStatus(boolean loading) {
		int totalS = GetStatAmount();
		int bonusS = (loading ? getHighLevel() : getLevel()) - 50;
		if (bonusS < 0) {
			bonusS = 0;
		}

		int calst = totalS - (bonusS + getElixirStats() + 150);

		if (calst > 0 && !isGm()) {
			L1SkillUse.cast(
					this,
					L1SkillId.CANCELLATION,
					getId(), getX(), getY(),
					null,
					0,
					L1SkillUse.TYPE_LOGIN);

			if (getWeapon() != null) {
				UnequipItem(getWeapon());
			}

			SC_CharVisualUpdate.sendPacked(this, SC_CharVisualUpdate.pack(this));
			SC_OwnCharStatus2.send(this);

			for (L1ItemInstance armor : getInventory().GetEquippedItems()) {
				for (int attempt = 0; attempt <= 12 && armor.isEquipped(); attempt++) {
					UnequipItem(armor);
				}
			}

			setReturnStat(getExp());
			SC_SPMR.send(this);
			SC_OwnCharAttrDef.send(this);
			SC_OwnCharStatus2.send(this);
			SC_ReturnedStat.sendPc(this, SC_ReturnedStat.START);
			try {
				save();
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
	}
	
	// pc 탐 처리 
	public int tamCount() {
	    Account acc = (getNetConnection() != null) ? getNetConnection().getAccount() : null;
	    return (acc != null) ? acc.getTamActiveCountCached() : 0;
	}

	public long tamTime() {
	    Account acc = (getNetConnection() != null) ? getNetConnection().getAccount() : null;
	    return (acc != null) ? acc.getTamRemainTimeMsCached() : 0L;
	}
	

	public int getRankLevel() {
		return RankUserLoader.getInstance().getRankLevel(this);
	}

	public void cancelAbsoluteBarrier() { // 아브소르트바리아의 해제
		L1BuffUtil.cancelBarrier(this);
	}

	public void cancelMoebius() {
		if (hasSkillEffect(L1SkillId.MOEBIUS)) {
			removeSkillEffect(L1SkillId.MOEBIUS);
		}
	}

	public int get_PKcount() {
		return _PKcount;
	}

	public void set_PKcount(int i) {
		_PKcount = i;
	}

	public int getClanid() {
		return _clanid;
	}

	public void setClanid(int i) {
		_clanid = i;
		CWorld.playerDirectoryStateChanged(this);
	}

	public String getClanname() {
		return clanname;
	}

	public void setClanname(String s) {
		clanname = s;
	}

	public int getRedKnightClanId() {
		return _redKnightClanId;
	}

	public void setRedKnightClanId(int i) {
		_redKnightClanId = i;
	}

	int _sealScrollTime;

	public void setSealScrollTime(int sealScrollTime) {
		_sealScrollTime = sealScrollTime;
	}

	public int getSealScrollTime() {
		return _sealScrollTime;
	}

	int _sealScrollCount;

	public void setSealScrollCount(int sealScrollCount) {
		_sealScrollCount = sealScrollCount;
	}

	public int getSealScrollCount() {
		return _sealScrollCount;
	}

	public L1Clan getClan() {
		return CWorld.getInstance().getClan(getClanid());
	}

	public int getClanRank() {
		return _clanRank;
	}

	public void setClanRank(int i) {
		_clanRank = i;
	}

	public byte get_sex() {
		return _sex;
	}

	public void set_sex(int i) {
		_sex = (byte) i;
	}

	/** 나이설정 **/
	public int getAge() {
		return _age;
	}

	public void setAge(int i) {
		_age = i;
	}

	public boolean isGm() {
		return _gm;
	}

	public void setGm(boolean flag) {
		_gm = flag;
		CWorld.playerDirectoryStateChanged(this);
	}

	// Skill bonuses: ranged PHit in the high word, ranged PAttack in the low word.
	private volatile long m_RangedSkillCombatBonuses;

	public void SetRangedSkillCombatBonuses(long value) {
		if (m_RangedSkillCombatBonuses != value) m_RangedSkillCombatBonuses = value;
	}

	public void AddPAttackBonus(boolean ranged, int amount) {
		if (ranged) m_nRangedPAttackBonus += amount;
		else m_nMeleePAttackBonus += amount;
	}

	public int GetPAttackBonus(boolean ranged) {
		if (ranged) return getBowDmgup() + m_nRangedPAttackBonus + (int) m_RangedSkillCombatBonuses;
		return getDmgup() + m_nMeleePAttackBonus + (short) (pumpedRegenAndWeaponRates >>> 32);
	}

	public void AddPHitBonus(boolean ranged, int amount) {
		if (ranged) m_nRangedPHitBonus += amount;
		else m_nMeleePHitBonus += amount;
	}

	public long GetPHitBonus(boolean ranged) {
		final int directBonus = ranged ? getBowHitup() : getHitup();
		final int storedBonus = ranged
				? m_nRangedPHitBonus + (int) (m_RangedSkillCombatBonuses >>> 32)
				: m_nMeleePHitBonus + getPumpedWeaponHitRate();
		return (long) directBonus + storedBonus;
	}

	private void setGresValid(boolean valid) {
		_gresValid = valid;
	}

	public boolean isGresValid() {
		return _gresValid;
	}

	public long getFishingTime() {
		return _fishingTime;
	}

	public void setFishingTime(long i) {
		_fishingTime = i;
	}

	public boolean isFishing() {
		return _isFishing;
	}

	public boolean isFishingReady() {
		return _isFishingReady;
	}

	public long getFishingGeneration() {
		return fishingGeneration;
	}

	public void setFishing(boolean flag) {
		if (_isFishing != flag) fishingGeneration++;
		_isFishing = flag;
		if (!flag) {
			_fishingRod = null;
			_fishingTime = 0L;
			_isFishingReady = false;
		}
	}

	public void setFishingReady(boolean flag) {
		_isFishingReady = flag;
	}

	public int getCookingId() {
		return _cookingId;
	}

	public void setCookingId(int i) {
		_cookingId = i;
	}

	public int getDessertId() {
		return _dessertId;
	}

	public void setDessertId(int i) {
		_dessertId = i;
	}

	/** 로봇 시작 **/
	private long _quiztime = 0;
	private long _quiztime2 = 0;
	private long _quiztime3 = 0;

	public long getQuizTime() {
		return _quiztime;
	}

	public void setQuizTime(long l) {
		_quiztime = l;
	}

	public long getQuizTime2() {
		return _quiztime2;
	}

	public void setQuizTime2(long l) {
		_quiztime2 = l;
	}

	public long getQuizTime3() {
		return _quiztime3;
	}

	public void setQuizTime3(long l) {
		_quiztime3 = l;
	}

	
	public int getTempCharGfxAtDead() {
		return _tempCharGfxAtDead;
	}

	public void setTempCharGfxAtDead(int i) {
		_tempCharGfxAtDead = i;
	}

	public boolean isCanWhisper() {
		return _isCanWhisper;
	}

	public void setCanWhisper(boolean flag) {
		_isCanWhisper = flag;
	}

	public boolean isShowTradeChat() {
		return _isShowTradeChat;
	}

	public void setShowTradeChat(boolean flag) {
		_isShowTradeChat = flag;
	}

	public boolean isShowWorldChat() {
		return _isShowWorldChat;
	}

	public void setShowWorldChat(boolean flag) {
		_isShowWorldChat = flag;
	}

	public int getFightId() {
		return _fightId;
	}

	public void setFightId(int i) {
		_fightId = i;
	}


	 /** 바포메트 시스템 **/
    private int _nbapoLevel;
    private int _obapoLevel;
    public int LawfulAC = 0;
    public int LawfulMR = 0;
    public int LawfulSP = 0;
    public int LawfulAT = 0;

    public int getNBapoLevel() {
        return _nbapoLevel;
    }

    public void setNBapoLevel(int i) {
        _nbapoLevel = i;
    }

    public int getOBapoLevel() {
        return _obapoLevel;
    }

    public void setOBapoLevel(int i) {
        _obapoLevel = i;
    }


	/** 코마버프 시작 **/
	private int _comaFirstPiece;

	public int getComaFirstPiece() {
		return _comaFirstPiece;
	}

	public void setComaFirstPiece(int i) {
		_comaFirstPiece = i;
	}

	private int _petrace;

	public int getPetRacePiece() {
		return _petrace;
	}

	public void setPetRacePiece(int i) {
		_petrace = i;
	}

	private int _ultimatebattle;

	public int getUltimateBattlePiece() {
		return _ultimatebattle;
	}

	public void setUltimateBattlePiece(int i) {
		_ultimatebattle = i;
	}

	private int _comaFourthPiece;

	public int getComaFourthPiece() {
		return _comaFourthPiece;
	}

	public void setComaFourthPiece(int i) {
		_comaFourthPiece = i;
	}

	private int _ghosthouse;

	public int getGhostHousePiece() {
		return _ghosthouse;
	}

	public void setGhostHousePiece(int i) {
		_ghosthouse = i;
	}

	/** 코마버프 끝 **/

	private volatile int monsterkill;

	public int getMonsterkill() {
		return monsterkill;
	}

	public void setMonsterkill(int monster) {
        lockUserState();
        try {
            monsterkill = monster;
            SC_OwnCharStatus.send(this);
        } finally { unlockUserState(); }
	}

	public void addMonsterKill(int i) {
        lockUserState();
        try {
            monsterkill += i;
            SC_OwnCharStatus.send(this);
        } finally { unlockUserState(); }
	}


	private int _clanMemberId;

	public int getClanMemberId() {
		return _clanMemberId;
	}

	public void setClanMemberId(int i) {
		_clanMemberId = i;
	}

	private String _clanMemberNotes;

	public String getClanMemberNotes() {
		return _clanMemberNotes;
	}

	public void setClanMemberNotes(String s) {
		_clanMemberNotes = s;
	}

	// 고대의 가호 효과 구현
	private void drop1() {
		if (getMapId() >= 1708 && getMapId() <= 1709) {
			dropProtectionItem(getInventory().GetFirstEquippedItemByClassID(900022), 3000122, "$22172");
		}
	}

	// 불멸의 가호
	private void gahodrop(L1Character lastAttacker) {
		if (getInventory().HaveItemByClassId(4100122)) {
			dropProtectionItem(getInventory().GetFirstItemByClassID(4100122), 4100120, "$27279");
		}
	}

	// 고급 불멸의 가호
	private void specialgahodrop(L1Character lastAttacker) {
		if (getInventory().HaveItemByClassId(4100121)) {
			dropProtectionItem(getInventory().GetFirstItemByClassID(4100121), 4100119, "$26711");
		}
		if (getInventory().HaveItemByClassId(592247)) {
			final L1ItemInstance original = getInventory().GetFirstItemByClassID(592247);
			if (original != null) {
				if (dropProtectionItem(original, 592248))
					SC_SystemMessage.send(this, "수호자의 가호를 드랍하였습니다.");
			}
		}
	}

	private void drop2() {
		dropProtectionItem(getInventory().GetFirstEquippedItemByClassID(10000), 738, "$25382");
	}

	private void drop3() {
		dropProtectionItem(getInventory().GetFirstEquippedItemByClassID(10001), 739, "$25384");
	}

	private void dropProtectionItem(L1ItemInstance original, int dropClassId, String message) {
		if (!dropProtectionItem(original, dropClassId)) return;
		SC_ServerMessage.send(this, 3802);
		SC_ServerMessage.send(this, 158, message);
	}

	private boolean dropProtectionItem(L1ItemInstance original, int dropClassId) {
		if (original == null) return false;
		final var template = CObjectDB.GetItem(dropClassId);
		final var location = CopyPosition();
		if (template == null || location.getMap() == null
				|| !location.getMap().isInMap(location.getX(), location.getY())) return false;
		if (getInventory().DeleteItemAmount(original, 1) != 1) return false;
		return L1GroundInventory.dropNewItem(location, template, 1, 0) != null;
	}

    /** Apply only the already-committed membership state. No JDBC or packets. */
    public void ClearCommittedClanData() {
		setClanid(0);
		setClanname("");
		setTitle("");
		setClanMemberId(0);
		setClanMemberNotes("");
        setClanRank(0);
    }

    public void NotifyClanDataCleared() {
		String broadcastTitle = null;
		if (Config.수배온오프) {
		if (hasSkillEffect(L1SkillId.USER_WANTED)  ) {
			broadcastTitle = WANTED_TITLE;
		}
		if(hasSkillEffect(L1SkillId.USER_WANTED1)){
			broadcastTitle = L1PcInstance.WANTED_TITLE1;
		}
		}

		SC_CharTitle.send(this, getId(), broadcastTitle);
		SC_CharTitle.broadcast(this, getId(), broadcastTitle);
		SC_ReturnedStat.sendEmblem(this, getId(), 0);
		SC_ReturnedStat.broadcastEmblem(this, getId(), 0);
		SC_ClanName.send(this, this, 0, 0);
    }

    public void ClearPlayerClanData(L1Clan clan) throws Exception {
        ClearCommittedClanData();
        save();
        try {
            NotifyClanDataCleared();
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Clan clear notification failed: " + getId(), failure);
        }
    }


    // Fifteen minutes in the safety zone. One primitive deadline per PC,
    // checked by the existing CIO creature heartbeat.
    private static final long EINHASAD_INTERVAL_NANOS = 900_000_000_000L;
    private static final AtomicLongFieldUpdater<L1PcInstance> EINHASAD_DEADLINE =
            AtomicLongFieldUpdater.newUpdater(L1PcInstance.class, "einhasadDeadlineNanos");
    private volatile long einhasadDeadlineNanos;

    /** Called on zone entry and each movement; existing deadline is preserved. */
    public void startEinhasadTimer() {
        if (einhasadDeadlineNanos != 0L || isLogoutStarted()) return;
        final long deadline = System.nanoTime() + EINHASAD_INTERVAL_NANOS;
        EINHASAD_DEADLINE.compareAndSet(this, 0L, deadline == 0L ? 1L : deadline);
    }

    /** Leaving the zone or logging out invalidates any pending recovery. */
    public void stopEinhasadTimer() {
        einhasadDeadlineNanos = 0L;
    }

    /** Executed on the PC's controller by the existing CIO creature heartbeat. */
    public void einhasadHeartbeatFromController() {
        final long due = einhasadDeadlineNanos;
        if (due == 0L) return;
        final long now = System.nanoTime();
        if (now - due < 0L) return;
        final long next = now + EINHASAD_INTERVAL_NANOS;
        final long nextDeadline = next == 0L ? 1L : next;
        if (!EINHASAD_DEADLINE.compareAndSet(this, due, nextDeadline)) return;
        // If a zone exit cancelled and re-entry restarted this deadline while
        // the callback was being delivered, do not credit the old zone visit.
        if (isLogoutStarted() || einhasadDeadlineNanos != nextDeadline) return;

        final Account account = getAccount();
        if (account == null) return;
        account.recoverBlessOfAin(1L, 2000000);
        if (account.getBlessOfAin() > 10000) {
            SC_REST_EXP_INFO_NOTI.send(this);
        }
    }

	public long getFishingShopBuyTime_1() {
		return FishingShopBuyTime_1;
	}

	public void setFishingShopBuyTime_1(long fishingShopBuyTime_1) {
		FishingShopBuyTime_1 = fishingShopBuyTime_1;
	}

	private int risingUp = 0;

	public int getRisingUp() {
		return risingUp;
	}

	public void setRisingUp(int i) {
		risingUp = i;
	}

	public int getImpactUp() {
		return (short) (pumpedRegenAndWeaponRates >>> 48);
	}
    public void TeleportToLocation(int x, int y, int mapId, int heading, int effectId,
            boolean effectCheck, boolean skillCheck, boolean isAlways) {
        TeleportToLocation(x, y, mapId, heading, effectId, effectCheck, skillCheck);
    }

    public boolean TeleportImmediately(int x, int y, int mapId) {
        return TeleportImmediately(x, y, mapId, true);
    }

    public boolean TeleportImmediately(int x, int y, int mapId, boolean effect) {
        final var client = getNetConnection();
        synchronized (client == null ? this : client) {
            synchronized (this) {
                if (client != getNetConnection() || isLogoutStarted()) return false;
                final CInstantZone<?> zone = CInstantZoneManager.destination(mapId);
                final L1Map map = L1WorldMap.getInstance().findMap(mapId);
                if (!CCharacterTeleport.isDestination(this, x, y, map)) return false;
                return teleportImmediately(x, y, map, zone, effect);
            }
        }
    }

    /** Uses the map and session selected before an admission receipt. */
    public boolean CompletePreparedTeleport(PaidTeleport request) {
        final var client = getNetConnection();
        if (client == null) return false;
        synchronized (client) {
            synchronized (this) {
                return client == getNetConnection() && CanPayForTeleport(request)
                        && teleportImmediately(request.x(), request.y(), request.destination(), request.zone(), true);
            }
        }
    }

    private boolean teleportImmediately(int x, int y, L1Map map, CInstantZone<?> zone, boolean effect) {
        // Forced transfers (dungeon expiry, evacuation, GM) supersede the pending client move.
        pendingFollowerTeleports = 0;
        final int epoch = ++teleportTimerEpoch;
        teleport = true;
        boolean arrived = false;
        try {
            arrived = completeTeleport(x, y, map, zone, effect);
            return arrived;
        } finally {
            finishTeleport(epoch, arrived);
        }
    }

	private int _attackSpeed;

	public void setAttackSpeed() {
		int spriteId = getCurrentSpriteId();
	    int level = getLevel();
	    CTransform poly = CTransformDB.getInstance().find(spriteId);
	    if (poly != null) {
	        level = Math.max(level, poly.getMinLevel());
	    }
	    int status = CSpriteTimingTable.levelToIndex(level, spriteId);
	    if (this._attackSpeed != status) {
	        this._attackSpeed = status;
	        
	        SC_CharSpeedUpdate.send(this, getId(), status, level);
            SC_CharSpeedUpdate.broadcast(this, getId(), status, level);
	    }
	}

    private Object transformEquipmentSource;

    public Object getTransformEquipmentSource() { return transformEquipmentSource; }

    public void setTransformEquipmentSource(Object source) { transformEquipmentSource = source; }

	public boolean is시간제() {
		return _equipment.hasTimedEquipment();
	}
	
	
	private long _buffTime;

	public long getBuffTime() {
		return _buffTime;
	}

	public void setBuffTime(long i) {
		_buffTime = i;
	}


	private int attackRange;

	public void setAttackRang(int attackRange) {
		this.attackRange = attackRange;
	}

	public int getAttackRang() {
		return attackRange;
	}


	private boolean _isPotyRingMaster = false;

	public boolean isPolyRingMaster() {
		return _isPotyRingMaster;
	}

	public void setPolyRingMaster(boolean flag) {
		_isPotyRingMaster = flag;
	}

	private int _elfAttrInitCount;

	public int getElfAttrInitCount() {
		return _elfAttrInitCount;
	}

	public void setElfAttrInitCount(int i) {
		if (i >= 20) {
			i = 20;
		}
		_elfAttrInitCount = i;
	}

	public void addElfAttrInitCount(int i) {
		int count = _elfAttrInitCount + i;
		if (count >= 20) {
			count = 20;
		}
		_elfAttrInitCount = count;
	}

	// Caster ID in the high word, cast level and mass cast flag in the low word.
	private static final long MASS_IMMUNE_CAST = 1L << 31;
	private volatile long _lastImmuneSource;

	public double getImmuneReduction() {
		final long source = _lastImmuneSource;
		if (source == 0L || !hasSkillEffect(L1SkillId.IMMUNE_TO_HARM)) return 0.0;
		final int casterId = (int) (source >>> 32);
		final int maximum = (source & MASS_IMMUNE_CAST) != 0 ? 40 : 50;
		if (casterId != 0 && casterId == getId()) return maximum / 100.0;
		final int casterLevel = (int) source & Integer.MAX_VALUE;
		if (casterLevel < 72) return 0.0;
		final int steps = Math.min((maximum - 15) / 5, (casterLevel - 72) / 2);
		return (15 + steps * 5) / 100.0;
	}

	public void setLastImmuneLevel(int level, int casterId) {
		setLastImmuneLevel(level, casterId, false);
	}

	public void setLastImmuneLevel(int level, int casterId, boolean mass) {
		final int castLevel = Math.max(0, level);
		_lastImmuneSource = ((long) casterId << 32) | castLevel | (mass ? MASS_IMMUNE_CAST : 0L);
	}

	private boolean _isBossNotify = true;

	public boolean isBossNotify() {
		return _isBossNotify;
	}

	public void setBossNotify(boolean b) {
		_isBossNotify = b;
	}

	private int _findMerchantId = 0;

	public int getFindMerchantId() {
		return _findMerchantId;
	}

	public void setFindMerchantId(int i) {
		_findMerchantId = i;
	}

	private boolean _isValakasProduct;

	public boolean isValakasProduct() {
		return _isValakasProduct;
	}

	public void setValakasProduct(boolean b) {
		_isValakasProduct = b;
	}

	private ExpAmplifier _expAmplifier;

	public void setExpAmplifier(ExpAmplifier amp) {
		if (_expAmplifier != null) {
			if (_expAmplifier.equals(amp))
				return;

			killSkillEffectTimer(L1SkillId.EINHASAD_AMPLIFIER);
			SC_InventoryIcon.icoEnd(this, L1SkillId.EINHASAD_AMPLIFIER);
		}
		_expAmplifier = amp;
		if (amp != null) {
			setSkillEffect(L1SkillId.EINHASAD_AMPLIFIER, -1);
			SC_InventoryIcon.iconNewUnLimitAndPriority(this, 0, L1SkillId.EINHASAD_AMPLIFIER, amp.getMessageId(),
					true);
		}
	}

	private L1ItemInstance _collecItem;
	public L1ItemInstance getCollecItem() {
		return _collecItem;
	}

	public void setCollecItem(L1ItemInstance item) {
		_collecItem = item;
	}
	/**캐릭터 저장 구슬 찾기**/
	private String _findchar = null;
	public String getFindchar() {
		return _findchar;
	}
	public void setFindchar(String s) {
		_findchar = s;
	}
	private int _findcharno = 0;
	public int getFindcharno() {
			return _findcharno;
	}
	public void setFindcharno(int fc) {
		_findcharno = fc;		
	}
	/** kill death initialize temporary item instance. **/
	private L1ItemInstance _kdInitItem;

	public L1ItemInstance getKillDeathInitializeItem() {
		return _kdInitItem;
	}

	public void setKillDeathInitializeItem(L1ItemInstance item) {
		_kdInitItem = item;
	}

	public void RenewStat() {
		SC_CHAR_STAT.sendCreate(this, this, SC_CHAR_STAT.STAT_REFRESH);
		SC_CHAR_STAT.sendCreate(this, this, 1, SC_CHAR_STAT.Stat_Str); // 스탯 상세능력
		SC_CHAR_STAT.sendCreate(this, this, 1, SC_CHAR_STAT.Stat_Int);
		SC_CHAR_STAT.sendCreate(this, this, 1, SC_CHAR_STAT.Stat_Wis);
		SC_CHAR_STAT.sendCreate(this, this, 1, SC_CHAR_STAT.Stat_Dex);
		SC_CHAR_STAT.sendCreate(this, this, 1, SC_CHAR_STAT.Stat_Con);
		SC_CHAR_STAT.sendCreate(this, SC_CHAR_STAT.STAT_VIEW, 25); // 스탯능력치
		SC_CHAR_STAT.sendCreate(this, SC_CHAR_STAT.STAT_VIEW, 35);
		SC_CHAR_STAT.sendCreate(this, SC_CHAR_STAT.STAT_VIEW, 45);
		SC_CHAR_STAT.sendCreate(this, this, SC_CHAR_STAT.STAT_REFRESH);
	}

	private long _lastNpcClickMs = 0L;

	public long getLastNpcClickMs() {
		return _lastNpcClickMs;
	}

	public void setLastNpcClickMs(long l) {
		_lastNpcClickMs = l;
	}

	/** Returns admission; the receipt owns live publication and the client reply. */
	public boolean onStat(String statName) {
		return onStat(getNetConnection(), getSessionStamp(), statName, null, null);
	}

	public boolean onStat(CUserSocket session, int stamp, String statName,
			Runnable afterCommitted, Runnable afterRollback) {
		if (!ownsStatInvestmentSession(session, stamp)) return false;
		if (getOnlineStatus() != 1) {
			SC_Disconnect.send(this);
			return false;
		}
		if (statInvestmentBlocked()) return false;

		try (var tx = L1InventoryTransaction.beginCharacterStat(this)) {
			final int stat;
			final int previous;
			final int bonus;
			final boolean capped;
			lockUserState();
			try {
				if (!ownsStatInvestmentSession(session, stamp) || getReturnStat() != 0) return false;
				bonus = getBonusStats();
				final int level = getLevel();
				if (level - 50 <= bonus) return false;

				stat = switch (statName == null ? "" : statName.toLowerCase(Locale.ROOT)) {
					case "str" -> SC_CHAR_STAT.Stat_Str;
					case "dex" -> SC_CHAR_STAT.Stat_Dex;
					case "con" -> SC_CHAR_STAT.Stat_Con;
					case "int" -> SC_CHAR_STAT.Stat_Int;
					case "wis" -> SC_CHAR_STAT.Stat_Wis;
					case "cha" -> SC_CHAR_STAT.Stat_Cha;
					default -> throw new IllegalArgumentException("Unknown ability");
				};
				previous = statBeforeInvestment(stat);
				capped = previous >= (level >= 90 ? 50 : 45);
				if (!capped) CharacterStatReceipt.stageInvestment(tx, this, stat);
			} finally {
				unlockUserState();
			}
			if (capped) {
				SC_ServerMessage.send(this, 481);
				throw new IllegalArgumentException("Ability reached its permanent limit");
			}
			tx.onFailure(() -> {
				if (!ownsStatInvestmentSession(session, stamp)) return;
				SC_SystemMessage.send(this, "능력치 저장에 실패했습니다. 다시 시도해 주세요.");
				if (afterRollback != null) afterRollback.run();
			});
			tx.commitAfterInventoryRelease(() -> publishStatInvestment(stat, previous, bonus), () -> {
				if (!ownsStatInvestmentSession(session, stamp)) return;
				notifyStatInvestment(stat);
				if (afterCommitted != null) afterCommitted.run();
			});
			return true;
		} catch (IllegalStateException failure) {
			// If another action acquired the gate between our check and admission,
			// the packet can be retried. Other preparation failures still surface.
			if (!ownsStatInvestmentSession(session, stamp) || statInvestmentBlocked()) return false;
			throw failure;
		}
	}

	private boolean ownsStatInvestmentSession(CUserSocket session, int stamp) {
		return isItemTransferSession(session, stamp) && session.ownsReadyGameSession();
	}

	private boolean statInvestmentBlocked() {
		return getReturnStat() != 0 || isItemTransferBusy() || getTradeID() != 0 || isTradeResolving();
	}

	private int statBeforeInvestment(int stat) {
		return switch (stat) {
			case SC_CHAR_STAT.Stat_Str -> GetStatStr();
			case SC_CHAR_STAT.Stat_Dex -> GetStatDex();
			case SC_CHAR_STAT.Stat_Con -> GetStatCon();
			case SC_CHAR_STAT.Stat_Int -> GetStatInt();
			case SC_CHAR_STAT.Stat_Wis -> GetStatWis();
			case SC_CHAR_STAT.Stat_Cha -> GetStatCha();
			default -> throw new IllegalArgumentException("Unknown ability");
		};
	}

	private void publishStatInvestment(int stat, int previous, int bonus) {
		lockUserState();
		try {
			if (statBeforeInvestment(stat) != previous || getBonusStats() != bonus)
				throw new IllegalStateException("Live ability changed before committed investment");
			switch (stat) {
				case SC_CHAR_STAT.Stat_Str -> SetStatStr(previous + 1);
				case SC_CHAR_STAT.Stat_Dex -> SetStatDex(previous + 1);
				case SC_CHAR_STAT.Stat_Con -> SetStatCon(previous + 1);
				case SC_CHAR_STAT.Stat_Int -> SetStatInt(previous + 1);
				case SC_CHAR_STAT.Stat_Wis -> SetStatWis(previous + 1);
				case SC_CHAR_STAT.Stat_Cha -> SetStatCha(previous + 1);
			}
			setBonusStats(bonus + 1);
			publishPermanentStatRevision();
		} finally {
			unlockUserState();
		}
	}

	private void notifyStatInvestment(int stat) {
		NotifyPermanentStat(stat);
		SC_CharVisualUpdate.sendPacked(this, SC_CharVisualUpdate.pack(this));
		CheckStatus();

		final int level = getLevel();
		final int remaining = level - 50 - getBonusStats();
		if (level >= 51 && remaining > 0 && GetStatAmount() < 150)
			SC_MessageYN.send(this, 479, String.valueOf(remaining));
	}

	private L1ItemInstance _NameInstance;

	public L1ItemInstance getNameInstance() {
		return _NameInstance;
	}

	public void setNameInstance(L1ItemInstance item) {
		_NameInstance = item;
	}

	private int _magicDodgeProb = 0;

	public int getMagicDodgeProbability() {
		return _magicDodgeProb;
	}

	public void addMagicDodgeProbability(int i) {
		_magicDodgeProb += i;

		try { SC_ActionUI2.send(this, SC_ActionUI2.MAGICEVASION, _magicDodgeProb); }
        catch (RuntimeException failure) { statNoticeFailed("magic-dodge", failure); }
	}

	private static int _instanceType = -1;

	@Override
	public int getL1Type() {
		return _instanceType == -1 ? _instanceType = super.getL1Type() | L1Type.L1TYPE_PC : _instanceType;
	}

	@Override
	public long getCurrentSpriteInterval(EActionCodes actionCode) {
		return (long) getCurrentSprite().getInterval(this, actionCode);
	}

	@Override
	public void sendShape(int poly) {
		SC_ChangeShape.send(this, getId(), poly, getCurrentWeapon());
		SC_ChangeShape.broadcast(this, getId(), poly, getCurrentWeapon());
	}

    public void offFishing() {
        CFishingController.getInstance().CancelFishing(this, 0, false);
    }

    private static final java.util.concurrent.atomic.AtomicReferenceFieldUpdater<L1PcInstance, SC_ATTENDANCE_USER_DATA_EXTEND>
            ATTENDANCE_DATA = java.util.concurrent.atomic.AtomicReferenceFieldUpdater.newUpdater(
                    L1PcInstance.class, SC_ATTENDANCE_USER_DATA_EXTEND.class, "_attendance_data");
    private volatile SC_ATTENDANCE_USER_DATA_EXTEND _attendance_data;

    public void setAttendanceData(SC_ATTENDANCE_USER_DATA_EXTEND replacement) {
        final var previous = ATTENDANCE_DATA.getAndSet(this, replacement);
        if (previous != null && previous != replacement) AttendanceScheduler.getInstance().unregister(this, previous);
    }

    public boolean compareAttendanceData(SC_ATTENDANCE_USER_DATA_EXTEND previous,
            SC_ATTENDANCE_USER_DATA_EXTEND replacement) {
        if (!ATTENDANCE_DATA.compareAndSet(this, previous, replacement)) return false;
        if (previous != null && previous != replacement) AttendanceScheduler.getInstance().unregister(this, previous);
        return true;
    }

	public SC_ATTENDANCE_USER_DATA_EXTEND getAttendanceData() {
		return _attendance_data;
	}

	// 타겟티 사용 유무 _isOnTargetEffect
	private boolean _isOnTargetEffect = Config.TARGETGFX;

	public boolean isOnTargetEffect() {
		return _isOnTargetEffect;
	}

	private Timestamp _lastTopBless;

	public void setLastTopBless(Timestamp ts) {
		_lastTopBless = ts;
	}

	public Timestamp getLastTopBless() {
		return _lastTopBless;
	}

	private volatile UserMonsterBook m_MonsterBook;

	public UserMonsterBook GetMonsterBook() {
		return m_MonsterBook;
	}

	public void SetMonsterBook(UserMonsterBook bqs) {
		m_MonsterBook = bqs;
	}

	private EPcStatus _instance_status = EPcStatus.NONE;
	private int _current_combat_id = 0;
	private int _current_combat_team_id = -1;

	public void set_instance_status(EPcStatus instance_status) {
		_instance_status = instance_status;
	}

	public boolean is_world() {
		return _instance_status.equals(EPcStatus.WORLD);
	}

    public boolean isCombatTeammate(L1PcInstance attacker) {
        return is_combat_field() && get_current_combat_id() == attacker.get_current_combat_id()
                && get_current_combat_team_id() == attacker.get_current_combat_team_id();
    }

	public boolean is_combat_field() {
		return _instance_status.equals(EPcStatus.COMBAT_FIELD);
	}

	public void set_current_combat_id(int current_combat_id) {
		_current_combat_id = current_combat_id;
	}

	public int get_current_combat_id() {
		return _current_combat_id;
	}

	public void set_current_combat_team_id(int current_combat_team_id) {
		_current_combat_team_id = current_combat_team_id;
	}

	public int get_current_combat_team_id() {
		return _current_combat_team_id;
	}

	private boolean _is_non_action = false;

	public boolean is_non_action() {
		return _is_non_action;
	}

	public void set_is_non_action(boolean b) {
		_is_non_action = b;
	}

	private int _mark_status = 0;

	public void set_mark_status(int mark_status) {
		_mark_status = mark_status;
	}

	public int get_mark_status() {
		return _mark_status;
	}

	private Captcha _captcha;

	public Captcha get_captcha() {
		return _captcha;
	}

	public Captcha create_captcha() {
		return (_captcha = Captcha.newInstance(getId()));
	}

	private final DungeonTimeUserInformation _dtInfo = DungeonTimeUserInformation.newInstance();

	public DungeonTimeProgress<?> get_progress(DungeonTimeInformation dtInfo) {
		return _dtInfo.get_progress(dtInfo);
	}

	public void refreshDungeonTime() {
		_dtInfo.onMapChanged(this);
	}

	public void dungeonTransportClosing(CUserSocket socket) {
		if (getNetConnection() == socket) _dtInfo.transportClosing();
	}

	public void retryDungeonTime() {
		_dtInfo.retryAdmission();
	}

	public Collection<DungeonTimeProgress<?>> get_character_progresses() {
		return _dtInfo.get_character_progresses();
	}

	public Collection<DungeonTimeProgress<?>> get_account_progresses() {
		return _dtInfo.get_account_progresses();
	}

	public void put_dungeon_progress(int timer_id, AccountTimeProgress progress) {
		_dtInfo.put_dungeon_progress(timer_id, progress);
	}

	public void put_dungeon_progress(int timer_id, CharacterTimeProgress progress) {
		_dtInfo.put_dungeon_progress(timer_id, progress);
	}

	public synchronized boolean refillDungeonTime(DungeonTimeInformation dtInfo, L1ItemInstance item) {
		return _dtInfo.refill(this, dtInfo, item);
	}

	public synchronized void initialize_dungeon_progress() {
		if (!isLogoutStarted()) _dtInfo.initialize(this);
	}

	public boolean is_ranking_buff() {
		return hasSkillEffect(L1SkillId.RANK_BUFF_1) || hasSkillEffect(L1SkillId.RANK_BUFF_2)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_3) || hasSkillEffect(L1SkillId.RANK_BUFF_4)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_5) || hasSkillEffect(L1SkillId.RANK_BUFF_6)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_7) || hasSkillEffect(L1SkillId.RANK_BUFF_8)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_9) || hasSkillEffect(L1SkillId.RANK_BUFF_10_STR)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_10_DEX) || hasSkillEffect(L1SkillId.RANK_BUFF_10_INT)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_11_STR) || hasSkillEffect(L1SkillId.RANK_BUFF_11_DEX)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_11_INT);
	}

	public boolean is_top_ranker() {
		return hasSkillEffect(L1SkillId.RANK_BUFF_11_STR) || hasSkillEffect(L1SkillId.RANK_BUFF_11_DEX)
				|| hasSkillEffect(L1SkillId.RANK_BUFF_11_INT);
	}

    private CCommunity.BoardSession communitySession;

    private volatile L1ExcludingList blockList;

    public L1ExcludingList getBlockList() {
        return blockList;
    }

    public synchronized L1ExcludingList blockListForUpdate() {
        if (blockList == null) blockList = new L1ExcludingList();
        return blockList;
    }

    public void AddBlockList(L1ExcludingList.Entry entry) {
        blockListForUpdate().add(entry);
    }

    public void AddBlockList(L1ExcludingList expected, L1ExcludingList.Entry entry) {
        if (blockList == expected) expected.add(entry);
    }

    public void DeleteBlockList(L1ExcludingList expected, L1ExcludingList.Entry entry) {
        DeleteBlockList(expected, entry, null);
    }

    public void DeleteBlockList(L1ExcludingList expected, L1ExcludingList.Entry entry, L1ExcludingList.Entry legacy) {
        if (blockList == expected) expected.remove(entry, legacy);
    }

    public boolean IsInBlockList(int type, int id, String name) {
        L1ExcludingList list = blockList;
        return list != null && list.find(type, id, name) != null;
    }


    public CCommunity.BoardSession GetCommunitySession() {
        final int stamp = getSessionStamp();
        if (communitySession == null || !communitySession.BelongsTo(stamp))
            communitySession = new CCommunity.BoardSession(stamp);
        return communitySession;
    }

    private volatile CPostInfoForUser postInfo;

    public CPostInfoForUser GetPostInfo() {
        final int stamp = getSessionStamp();
        final var existing = postInfo;
        if (existing != null && existing.GetSessionStamp() == stamp) return existing;
        synchronized (this) {
            final int currentStamp = getSessionStamp();
            if (postInfo == null || postInfo.GetSessionStamp() != currentStamp)
                postInfo = new CPostInfoForUser(currentStamp);
            return postInfo;
        }
    }

    public void InvalidatePostInfo() {
        final var mail = postInfo;
        if (mail != null) mail.Invalidate();
    }

    // Passive IDs probed by combat and animation have direct slots.
    private static final int INDEXED_PASSIVE_IDS = 22;
    private static final PassiveInfo[] NO_PASSIVE_SKILLS = new PassiveInfo[INDEXED_PASSIVE_IDS];
    private static final AtomicReferenceFieldUpdater<L1PcInstance, PassiveInfo[]> PASSIVE_SKILLS =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, PassiveInfo[].class, "m_PassiveSkills");
    // Direct slots followed by acquisition order. Published arrays are never mutated.
    private volatile PassiveInfo[] m_PassiveSkills = NO_PASSIVE_SKILLS;

    public void addPassive(PassiveInfo info) {
        final int id = info.getPassiveId();
        PassiveInfo[] current;
        PassiveInfo[] updated;
        do {
            current = m_PassiveSkills;
            int index = passiveIndex(current, current.length, id);
            if (index < current.length && current[index] == info) return;
            updated = Arrays.copyOf(current, index == current.length ? index + 1 : current.length);
            updated[index] = info;
            if (isIndexedPassiveId(id)) updated[id] = info;
        } while (!PASSIVE_SKILLS.compareAndSet(this, current, updated));
    }

    public void addPassives(Collection<PassiveInfo> learned) {
        if (learned.isEmpty()) return;
        PassiveInfo[] current;
        PassiveInfo[] updated;
        do {
            current = m_PassiveSkills;
            int count = current.length;
            updated = Arrays.copyOf(current, count + learned.size());
            for (PassiveInfo info : learned) {
                int id = info.getPassiveId();
                int index = passiveIndex(updated, count, id);
                updated[index] = info;
                if (isIndexedPassiveId(id)) updated[id] = info;
                if (index == count) count++;
            }
            if (count != updated.length) updated = Arrays.copyOf(updated, count);
        } while (!PASSIVE_SKILLS.compareAndSet(this, current, updated));
    }

    public void sendAcquiredPassives() {
        final PassiveInfo[] passives = m_PassiveSkills;
        if (passives.length > INDEXED_PASSIVE_IDS) {
            SC_ALL_SPELL_PASSIVE_NOTI.sendPassives(getNetConnection(), passives, INDEXED_PASSIVE_IDS);
        }
    }

    public void clearAcquiredPassives() {
        m_PassiveSkills = NO_PASSIVE_SKILLS;
    }

    public PassiveInfo getPassive(int passiveId) {
        final PassiveInfo[] passives = m_PassiveSkills;
        if (isIndexedPassiveId(passiveId)) return passives[passiveId];
        int index = passiveIndex(passives, passives.length, passiveId);
        return index == passives.length ? null : passives[index];
    }

    private static boolean isIndexedPassiveId(int id) {
        return id >= 0 && id < INDEXED_PASSIVE_IDS;
    }

    private static int passiveIndex(PassiveInfo[] passives, int count, int passiveId) {
        for (int i = INDEXED_PASSIVE_IDS; i < count; i++) {
            if (passives[i].getPassiveId() == passiveId) return i;
        }
        return count;
    }

    public boolean isPassive(int passiveId) {
        return getPassive(passiveId) != null;
    }

	// TODO 혈맹 버프 리뉴얼 2017-11-12
	private int _ClanBuffMap = -1;

	public int getClanBuffMap() {
		return _ClanBuffMap;
	}

	public void setClanBuffMap(int i) {
		_ClanBuffMap = i;
	}

	private long _lastMoveActionMillis;

	public void setLastMoveActionMillis(long lastMoveActionMillis) {
		_lastMoveActionMillis = lastMoveActionMillis;
	}

	public long getLastMoveActionMillis() {
		return _lastMoveActionMillis;
	}
	
	private boolean _one_minute_start = false;

	public boolean isOneMinuteStart() {
		return _one_minute_start;
	}

	public void setOneMinuteStart(boolean flag) {
		_one_minute_start = flag;
	}

	private int _EnviroMentCount;

	public void setEnviroMentCount(int i) {
		_EnviroMentCount = i;
	}

	public void addEnviroMentCount(int i) {
		int plus = _EnviroMentCount + i;
		if (plus > 4) {
			plus = 5;
		}
		_EnviroMentCount = plus;
	}

	private Calendar _pcLocalTime;

	public Calendar getEnviroMentLocalTime() {
		return _pcLocalTime;
	}

	public void setEnviroMentLocalTime(Calendar time) {
		_pcLocalTime = time;
	}

	/** 2017-11-06 아인하사드 축복 감소 확률 리뉴얼 **/
	private int _EinhasadBlessper = 0;

	public int getEinhasadBlessper() {
		return _EinhasadBlessper;
	}

	public void addEinhasadBlessper(int i) {
		_EinhasadBlessper += i;
		try { SC_REST_EXP_INFO_NOTI.send(this); }
        catch (RuntimeException failure) { statNoticeFailed("ain", failure); }
	}

	
	private volatile L1CompanionInstance m_companion;
    private static final AtomicReferenceFieldUpdater<L1PcInstance, L1CompanionInstance> COMPANION =
            AtomicReferenceFieldUpdater.newUpdater(L1PcInstance.class, L1CompanionInstance.class, "m_companion");

	public void set_companion(L1CompanionInstance companion) {
		if (companion != null)
			remove_companion();
		m_companion = companion;
	}

	public L1CompanionInstance get_companion() {
		return m_companion;
	}

	public void clear_companion(L1CompanionInstance exactPet) {
		COMPANION.compareAndSet(this, exactPet, null);
	}

	public void remove_companion() {
		final L1CompanionInstance companion = m_companion;
		if (companion == null) return;
		companion.deleteMe();
		clear_companion(companion);
	}


	@Override
	public void send_pink_name(int remain_seconds) {
		SC_PinkName.send(this, getId(), remain_seconds);
		if(!isGm()) {
			SC_PinkName.broadcastFast(this, getId(), remain_seconds);
		}
	}

	
	private boolean changechaname;

	public boolean isChangechaname() {
		return changechaname;
	}
	
	public void setChangechaname(boolean changechaname) {
		this.changechaname = changechaname;
	}

	
	public boolean 영웅합성확률증가 = false;
	public boolean 전설합성확률증가 = false;
	public boolean 신화합성확률증가 = false;
	
    private volatile boolean teleport;
    private volatile int teleportTimerEpoch;
    private volatile int pendingFollowerTeleports;
    private CInstantZone<?> teleportDestinationZone;
    private L1Map teleportDestinationMap;
    private int teleportX, teleportY;
    private boolean teleportClientNotified, teleportAcknowledged;
    private boolean paidTeleport;
    private boolean observerOutboundTeleport;
    private L1NpcInstance raidRecallBoss;
    private int raidRecallBossLife, raidRecallPlayerLife;

    public int teleportTimerEpoch() { return teleportTimerEpoch; }

    public boolean get_teleport() { return teleport; }

    public synchronized boolean IsTeleportingTo(int mapId) {
        return teleport && teleportDestinationMap != null && teleportDestinationMap.getId() == mapId;
    }

    public boolean isFollowerTeleporting() { return teleport || pendingFollowerTeleports != 0; }

    public void reserveFollowerTeleport() {
        // Called by the player completion while it holds this actor monitor.
        pendingFollowerTeleports++;
    }

    public synchronized void retireFollowerTeleport(int epoch) {
        if ((teleportTimerEpoch == epoch || teleportTimerEpoch == epoch + 1)
                && pendingFollowerTeleports > 0) pendingFollowerTeleports--;
    }

    public synchronized void TeleportToLocation(int x, int y, int mapId, int heading, int effectId,
            boolean effectCheck, boolean skillCheck) {
        if (teleport || isLogoutStarted()) return;
        final CInstantZone<?> zone = CInstantZoneManager.destination(mapId);
        final L1Map map = L1WorldMap.getInstance().findMap(mapId);
        teleportToLocation(x, y, map, zone, effectId, effectCheck, skillCheck);
    }

    public synchronized boolean StartRaidRecall(L1NpcInstance boss) {
        if (teleport || isLogoutStarted() || isDead() || isGhost() || !CCreatureSkillMod.CanAct(this)) return false;
        final L1Map map = getMap();
        final int x = boss.getX(), y = boss.getY(), life = boss.npcEventEpoch();
        final CInstantZone<?> zone = CInstantZoneManager.destination(map.getId());
        if (!isCurrentRaidRecallBoss(boss, map, x, y, life)
                || !CCharacterTeleport.hasRaidRecallLanding(this, map, x, y, boss.getHeading())) return false;
        raidRecallBoss = boss;
        raidRecallBossLife = life;
        raidRecallPlayerLife = _deathTaskGeneration;
        return startTeleport(x, y, map, zone, 169, true, false);
    }

    private static boolean isCurrentRaidRecallBoss(L1NpcInstance boss, L1Map map, int x, int y, int life) {
        return boss.getMap() == map && boss.getX() == x && boss.getY() == y
                && boss.npcEventEpoch() == life && !boss.isDestroyed() && !boss.isDead() && boss.getCurrentHp() > 0
                && L1WorldMap.getInstance().findMap(map.getId()) == map
                && CWorld.getInstance().findObject(boss.getId()) == boss;
    }

    private void teleportToLocation(int x, int y, L1Map map, CInstantZone<?> zone, int effectId,
            boolean effectCheck, boolean skillCheck) {
        if (teleport || isLogoutStarted()) return;
        if (!CCreatureSkillMod.CanAct(this) || !CCharacterTeleport.isDestination(this, x, y, map)) {
            SC_Paralysis.send(this, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
            return;
        }
        startTeleport(x, y, map, zone, effectId, effectCheck, skillCheck);
    }

    public record PaidTeleport(int x, int y, L1Map destination, CInstantZone<?> zone,
            L1Map source, int session, int epoch, int life, boolean skillCheck) {}

    /** Pin the choice of terrain and player lifetime before submitting the item receipt. */
    public synchronized PaidTeleport PreparePaidTeleport(int x, int y, int mapId, boolean skillCheck) {
        final CInstantZone<?> zone = CInstantZoneManager.destination(mapId);
        final L1Map map = L1WorldMap.getInstance().findMap(mapId);
        if (!CCharacterTeleport.isDestination(this, x, y, map)) return null;
        final var request = new PaidTeleport(x, y, map, zone, getMap(), getSessionStamp(),
                teleportTimerEpoch, _deathTaskGeneration, skillCheck);
        return CanPayForTeleport(request) ? request : null;
    }

    /** Also checked on the DB worker after locking the scroll row, with no actor lock held. */
    public boolean CanPayForTeleport(PaidTeleport request) {
        final var client = getNetConnection();
        if (teleport || isLogoutStarted() || isDead() || isGhost() || getSessionStamp() != request.session()
                || teleportTimerEpoch != request.epoch() || _deathTaskGeneration != request.life()
                || getMap() != request.source() || client == null || !client.isCurrentCharacter(this)
                || !CCreatureSkillMod.CanAct(this)) return false;
        final L1Map map = request.destination();
        final CInstantZone<?> zone = request.zone();
        return L1WorldMap.getInstance().findMap(map.getId()) == map
                && (zone == null ? CInstantZoneManager.destination(map.getId()) == null : zone.acceptsTeleport(map))
                && CCharacterTeleport.hasLandingTile(this, request.x(), request.y(), map);
    }

    public synchronized boolean StartPaidTeleport(PaidTeleport request) {
        if (!CanPayForTeleport(request)) return false;
        paidTeleport = startTeleport(request.x(), request.y(), request.destination(), request.zone(),
                169, true, request.skillCheck());
        return paidTeleport;
    }

    private boolean startTeleport(int x, int y, L1Map map, CInstantZone<?> zone, int effectId,
            boolean effectCheck, boolean skillCheck) {
        pendingFollowerTeleports = 0;
        final int epoch = ++teleportTimerEpoch;
        teleportX = x;
        teleportY = y;
        teleportDestinationZone = zone;
        teleportDestinationMap = map;
        teleport = true;
        teleportAcknowledged = false;
        boolean armed = false;
        try {
            teleportClientNotified = SC_Teleport.send(getNetConnection());
            if (!teleportClientNotified) return false;
            if (effectCheck && effectId > 0) {
                long sound = SC_SkillSound.pack(getId(), effectId);
                SC_SkillSound.sendPacked(this, sound);
                SC_SkillSound.broadcastFastPacked(this, sound);
            }
            armed = CIOThreadCallback.getInstance().schedulePcTeleport(this,
                    skillCheck && !getAutoHunt() ? 30L : 280L, epoch);
            return armed;
        } finally {
            if (!armed) finishTeleport(epoch);
        }
    }

    /** Only the first ACK may change the current request's completion time. */
    public synchronized void AcknowledgeTeleport(CUserSocket client, int expectedEpoch) {
        if (!teleport || teleportTimerEpoch != expectedEpoch || teleportDestinationMap == null
                || teleportAcknowledged || client != getNetConnection() || !client.isCurrentCharacter(this)) return;
        teleportAcknowledged = true;
        final int epoch = ++teleportTimerEpoch;
        if (!CIOThreadCallback.getInstance().schedulePcTeleport(this, 200L, epoch))
            finishTeleport(epoch);
    }

    public void OnTeleport(int session, int epoch) {
        if (!teleport || teleportTimerEpoch != epoch || getSessionStamp() != session) return;
        final var client = getNetConnection();
        // Relocation closes session-owned shop and warehouse views. Follow the
        // same socket-then-actor lock order as the other session callbacks.
        synchronized (client == null ? this : client) {
            synchronized (this) {
                if (!teleport || teleportTimerEpoch != epoch || getSessionStamp() != session) return;
                boolean arrived = false;
                try {
                    if (!isLogoutStarted() && client != null && client == getNetConnection()
                            && client.isCurrentCharacter(this)
                            && (!isDead() || RaidSpace.getInstance().isInInstance(this))) {
                        arrived = raidRecallBoss != null ? completeRaidRecall()
                                : completeTeleport(teleportX, teleportY, teleportDestinationMap, teleportDestinationZone, false);
                        if (!arrived && paidTeleport) {
                            SC_SystemMessage.send(this, "이동 비용은 처리됐지만 목적지에 도착할 수 없습니다.");
                        }
                    }
                } finally {
                    finishTeleport(epoch, arrived);
                }
            }
        }
    }

    private boolean completeTeleport(int x, int y, L1Map map, CInstantZone<?> zone, boolean immediateEffect) {
        if (map == null || (zone != null && zone.map() != map)) return false;
        return CInstantZoneManager.tryEnterDestination(map.getId(), zone,
                () -> CCharacterTeleport.OnTeleport(this, x, y, map, immediateEffect));
    }

    private boolean completeRaidRecall() {
        final L1Map map = teleportDestinationMap;
        final CInstantZone<?> zone = teleportDestinationZone;
        final L1NpcInstance boss = raidRecallBoss;
        if (isDead() || isGhost() || _deathTaskGeneration != raidRecallPlayerLife || getMap() != map
                || (zone != null && zone.map() != map)) return false;
        return CInstantZoneManager.tryEnterDestination(map.getId(), zone,
                () -> isCurrentRaidRecallBoss(boss, map, teleportX, teleportY, raidRecallBossLife)
                        && CCharacterTeleport.onRaidRecall(this, map, teleportX, teleportY, boss.getHeading()));
    }

    public synchronized void CancelTeleport() {
        if (teleport) finishTeleport(teleportTimerEpoch);
    }

    public synchronized void RejectTeleportRequest() {
        if (!teleport) SC_Paralysis.send(this, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
    }

    private void finishTeleport(int epoch) {
        finishTeleport(epoch, false);
    }

    private void finishTeleport(int epoch, boolean arrived) {
        if (!teleport || teleportTimerEpoch != epoch) return;
        final boolean correctPosition = !arrived && teleportClientNotified && !isDead();
        final CInstantZone<?> targetZone = teleportDestinationZone;
        teleportTimerEpoch++;
        teleportDestinationMap = null;
        teleportDestinationZone = null;
        raidRecallBoss = null;
        teleportAcknowledged = false;
        teleportClientNotified = false;
        paidTeleport = false;
        observerOutboundTeleport = false;
        final var client = getNetConnection();
        try {
            if (targetZone != null) targetZone.OnEnterZone(this, arrived);
            if (correctPosition && client != null && client.isCurrentCharacter(this)
                    && !SC_PacketBox.send(this, SC_PacketBox.유저빽스탭, this)) client.kick();
        } finally {
            // The movement filter must see the finished state before the
            // client can react to the unlock. A walk still commits under this actor monitor.
            teleport = false;
            if (client != null && client.isCurrentCharacter(this)
                    && !SC_Paralysis.send(client, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false)) client.kick();
        }
    }

    public void ApplyTeleportClanBuff(int mapId) {
        final L1Clan clan = getClan();
        final int blessing = clan == null ? 0 : clan.getEinhasadBlessBuff();
        final ClanBuff buff = blessing == 0 ? null : ClanBuffTable.getBuffList(blessing);

        final int previous = getClanBuffMap();
        final boolean applies = buff != null && buff.appliesToMap(mapId);
        if (applies) {
            setClanBuffMap(mapId);
            if (previous >= 0) return;
            addEinhasadBlessper(5);
        } else {
            if (previous < 0) return;
            setClanBuffMap(-1);
            addEinhasadBlessper(-5);
        }
        SC_REST_EXP_INFO_NOTI.send(this);
    }

    public void teleportunLock(int skillId) {
    	switch (skillId) {
		case L1SkillId.TELEPORT:
		case L1SkillId.MASS_TELEPORT:
		case L1SkillId.TELEPORT_TO_MATHER:
			RejectTeleportRequest();
			break;
		}
    }

	
	private boolean isAutoHunt = false;

	public boolean getAutoHunt() {
		return isAutoHunt;
	}

	public void setAutoHunt(boolean flag) {
		isAutoHunt = flag;
	}

    /** The installed PSS lease remains authoritative through quota renewal. */
    public boolean isPlaySupportHuntingOnMap(int mapId) {
        final CUserSocket client = getNetConnection();
        final var lease = client == null ? null : client.getAutomationSession();
        return lease != null && lease.clientDriven() && lease.playerStamp() == getSessionStamp()
                && !isDead() && !isGhost() && !isLogoutStarted()
                && lease.mapId() == mapId && getMapId() == mapId
                && (lease.quotaCharId() == 0 || lease.quotaCharId() == getId())
                && client.isGameSessionReady() && client.isCurrentCharacter(this);
    }

	
	private transient volatile int _sessionStamp = 0;
	public int nextSessionStamp() {
        final int stamp;
        final CEquipmentTimer previousEquipmentTimer;
        synchronized (this) {
            abandonTeleport();
            if (IsObserving()) clearObserver();
            skillReuseDelay.clear();
            stamp = ++_sessionStamp;
            previousEquipmentTimer = equipmentTimer;
        }
        if (previousEquipmentTimer != null && !previousEquipmentTimer.isForSession(stamp)) {
            previousEquipmentTimer.cancel();
        }
        retireBossTeleportInvitation();
        InvalidateWarehouseAccess();
        return stamp;
    }

    private synchronized void abandonTeleport() {
        if (teleportDestinationZone != null) teleportDestinationZone.OnEnterZone(this, false);
        if (!teleport && pendingFollowerTeleports == 0) return;
        pendingFollowerTeleports = 0;
        teleportTimerEpoch++;
        teleportDestinationZone = null;
        teleportDestinationMap = null;
        raidRecallBoss = null;
        teleportAcknowledged = false;
        teleportClientNotified = false;
        paidTeleport = false;
        observerOutboundTeleport = false;
        teleport = false;
    }
	public int getSessionStamp() { return _sessionStamp; }
	
	////////////// 아이템 착용 체크 ///////////////


	private int _totalDollHpRegenTick = 0;
	private int _totalDollMpRegenTick = 0;

	public void addDollHpRegenTick(int v) { _totalDollHpRegenTick += v; }
	public void addDollMpRegenTick(int v) { _totalDollMpRegenTick += v; }

	public int getDollHpRegenTick() { return _totalDollHpRegenTick; }
	public int getDollMpRegenTick() { return _totalDollMpRegenTick; }

	
	private transient ExpBonusState _expBonusState;
	public ExpBonusState expBonusState() {
	    ExpBonusState s = _expBonusState;
	    if (s == null) _expBonusState = s = new ExpBonusState();
	    return s;
	}

	private final SwapSlotItems _slotChange = new SwapSlotItems(this);
	public int getSlotNumber() {
		return _slotChange.getSlotNumber();
	}
	public void setSlotNumber(int i) {
		_slotChange.setSlotNumber(i);
	}
	public void addSlotItem(int slotNum, int itemobjid, boolean flag) {
		_slotChange.addSlotItem(slotNum, itemobjid, flag);
	}
	public List<Integer> getSlotItems(int slotNum) {
		return _slotChange.getSlotItems(slotNum);
	}
	public void getChangeSlot(int slotNum) {
		_slotChange.applySlot(slotNum);
	}

	public void RestoreCharacterSlots(int[] slots) {
		_slotChange.RestoreCharacterSlots(slots);
	}
	public boolean SaveInventorySlotIndex() {
		return _slotChange.SaveInventorySlotIndex();
	}
	public void clearSlotChange() {
		_slotChange.clear();
	}
	// 바포메트 시스템 
	public void restoreBapoLevel() {
	    if (!Config.바포시스템) return;
	    
	    setOBapoLevel(-1);
	    setNBapoLevel(-1);
	    
	    if(getLevel() <= 50) {
	    	SC_PacketBox.send(this, SC_PacketBox.BAPO, 6, true);
	    	return;
	    }    
	    CIOThreadCallback.LawfulBonus(this);
	}
	/**
	 * 캐릭터 상속으로 인해 노드 객체를 많이 생성하기 때문에 피시인스턴스로 이관
	 */
	private volatile L1SmallIntMap<L1NpcInstance> _petlist;
	private volatile L1SmallIntMap<L1DollInstance> _dolllist;
	private volatile L1SmallIntMap<L1FollowerInstance> _followerlist;

	@Override
	public void dispose() {
        blockList = null;
        piersSelection = null;
        setFishing(false);
        postInfo = null;
        communitySession = null;
		if (_petlist != null) {
			_petlist.clear();
			_petlist = null;
		}
		if (_dolllist != null) {
			_dolllist.clear();
			_dolllist = null;
		}
		if (_followerlist != null) {
			_followerlist.clear();
			_followerlist = null;
		}
		sharedReuseDelaysOfItems.RemoveReuseDelayAll();
		skillReuseDelay.clear();

		try {
			super.dispose();
		} finally {
			// Weak keys are not enough for prompt cleanup when a disposed
			// actor is still referenced by another in-flight owner operation.
			l1j.server.server.model.item.cooking.CookingEffectHandler.clearRuntimeState(this);
		}
	}
	
	L1SmallIntMap<L1NpcInstance> GetSummonList() {
	    L1SmallIntMap<L1NpcInstance> list = _petlist;

	    if (list != null) {
	        return list;
	    }

	    synchronized (this) {
	        list = _petlist;

	        if (list == null) {
	            list = new L1SmallIntMap<L1NpcInstance>(2);
	            _petlist = list;
	        }

	        return list;
	    }
	}

	private L1SmallIntMap<L1DollInstance> ensureDollList() {
	    L1SmallIntMap<L1DollInstance> list = _dolllist;

	    if (list != null) {
	        return list;
	    }

	    synchronized (this) {
	        list = _dolllist;

	        if (list == null) {
	            list = new L1SmallIntMap<L1DollInstance>(2);
	            _dolllist = list;
	        }

	        return list;
	    }
	}

	private L1SmallIntMap<L1FollowerInstance> ensureFollowerList() {
	    L1SmallIntMap<L1FollowerInstance> list = _followerlist;

	    if (list != null) {
	        return list;
	    }

	    synchronized (this) {
	        list = _followerlist;

	        if (list == null) {
	            list = new L1SmallIntMap<L1FollowerInstance>(1);
	            _followerlist = list;
	        }

	        return list;
	    }
	}

	public void addPet(L1NpcInstance npc) {
	    GetSummonList().put(npc.getId(), npc);
	    sendPetCtrlMenu(npc, true);
	}

	public void removePet(L1NpcInstance npc) {
	    final L1SmallIntMap<L1NpcInstance> list = _petlist;

	    if (list != null) {
	        list.remove(npc.getId());
	    }

	    sendPetCtrlMenu(npc, true);
	}

	public Map<Integer, L1NpcInstance> getPetList() {
	    final L1SmallIntMap<L1NpcInstance> list = _petlist;

	    return list != null
	            ? list
	            : Collections.<Integer, L1NpcInstance>emptyMap();
	}

    // Last summoned eligible doll owns the attack proc. No per-hit list scan.
    private transient volatile L1DollInstance combatProcDoll;

    public L1DollInstance getCombatProcDoll() { return combatProcDoll; }

	public void addDoll(L1DollInstance doll) {
	    ensureDollList().put(doll.getId(), doll);
        if (l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs.isProcDoll(doll.getDollType())) {
            // Resolve the immutable configuration at summon time, never on the first hot attack.
            l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatConfig.get();
            combatProcDoll = doll;
        }
	}

	public void removeDoll(L1DollInstance doll) {
	    final L1SmallIntMap<L1DollInstance> list = _dolllist;
	    if (list != null) {
	        list.remove(doll.getId(), doll);
	    }
        if (combatProcDoll == doll) {
            L1DollInstance next = null;
            if (list != null) {
                for (L1DollInstance remaining : list.values()) {
                    if (remaining != null && !remaining.isDeleted()
                            && l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs.isProcDoll(remaining.getDollType())) {
                        next = remaining;
                        break;
                    }
                }
            }
            combatProcDoll = next;
        }
	}

	public Map<Integer, L1DollInstance> getDollList() {
	    final L1SmallIntMap<L1DollInstance> list = _dolllist;

	    return list != null
	            ? list
	            : Collections.<Integer, L1DollInstance>emptyMap();
	}

	public void addFollower(L1FollowerInstance follower) {
	    ensureFollowerList().put(follower.getId(), follower);
	}

	public void removeFollower(L1FollowerInstance follower) {
	    final L1SmallIntMap<L1FollowerInstance> list = _followerlist;

	    if (list != null) {
	        list.remove(follower.getId());
	    }
	}

	public Map<Integer, L1FollowerInstance> getFollowerList() {
	    final L1SmallIntMap<L1FollowerInstance> list = _followerlist;

	    return list != null
	            ? list
	            : Collections.<Integer, L1FollowerInstance>emptyMap();
	}

	private final AtomicInteger _multiHitToken = new AtomicInteger();

	public int newMultiHitToken() {
	    return _multiHitToken.incrementAndGet();
	}

	public int getMultiHitToken() {
	    return _multiHitToken.get();
	}
	
	private int targetId;
	public int getTargetId() {
		return this.targetId;
	}
	public void setTargetId(int targetId) {
		this.targetId = targetId;
	}
    private volatile boolean cloakInvisibility;

    public boolean isCloakInvisible() {
        return cloakInvisibility && hasSkillEffect(L1SkillId.INVISIBILITY) && !isGm() && !isGmInvis();
    }

    public void clearCloakInvisibility() {
        cloakInvisibility = false;
    }

	/**
	 * 투명 아이템 사용
	 */
	public void invisibleItem() {
	    if (hasSkillEffect(L1SkillId.INVISIBILITY) || CCastleSiegeManager.isNearActiveGuardianTower(this)) {
	        return;
	    }
	    removeSkillEffect(L1SkillId.BLIND_HIDING);
	    setSkillEffect(L1SkillId.INVISIBILITY, 0);
        cloakInvisibility = true;

	    invisible();
	}

	/**
	 * 투명 상태 시작
	 */
	public void invisible() {

	    // 본인
	    SC_Invis.send(this, getId(), 1);
		NpcEventFactory.onPlayerCloakInvisibility(this);
	    // 인형 제거
	    for (L1DollInstance doll : getDollList().values()) {
	        if (doll != null) doll.deleteDoll(false);
	    }

        for (L1PcInstance viewer : CWorld.getInstance().getVisiblePlayerFast(this)) {
            SendInvisibleInSight(viewer);
        }
    }

    private void SendInvisibleInSight(L1PcInstance viewer) {
        if (SendInSight(viewer)) SC_Invis.send(viewer, getId(), 1);
    }

	public boolean canDetectInvisible() {
	    return isBlind() && hasSkillEffect(L1SkillId.STATUS_FLOATING_EYE);
	}

	/**
	 * 투명 상태 해제
	 */
	public void delInvis() {

	    if (isGmInvis()) {
	        return;
	    }

	    boolean changed = false;
	    if (hasSkillEffect(L1SkillId.INVISIBILITY)) {
	        killSkillEffectTimer(L1SkillId.INVISIBILITY);
	        changed = true;
	    }
	    if (hasSkillEffect(L1SkillId.BLIND_HIDING)) {
	        killSkillEffectTimer( L1SkillId.BLIND_HIDING);
	        changed = true;
	    }
	    if (changed) {
	        delInvisObject();
	    }
	}

	/**
	 * 블라인드 하이딩 해제
	 */
	public void delBlindHiding() {
	    if (hasSkillEffect(L1SkillId.BLIND_HIDING)) {
	        killSkillEffectTimer(L1SkillId.BLIND_HIDING);
	    }
	    delInvisObject();
	}

	/**
	 * 투명 상태 종료 후
	 * 캐릭터 화면에 복구
	 */
	public void delInvisObject() {
        if (!hasSkillEffect(L1SkillId.INVISIBILITY)) clearCloakInvisibility();

	    // Preserve self-first then per-viewer put-object -> invisibility FIFO.
	    final int objectId = getId();
	    SC_Invis.send(this, objectId, 0);
	    try (var sharedInvis = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
	            wire -> wire.put((byte) l1j.server.server.Opcodes.S_INVISIBLE)
	                    .putInt(objectId).put((byte) 0),
	            Integer.MIN_VALUE, Integer.MAX_VALUE)) {
	        for (L1PcInstance viewer : CWorld.getInstance().getVisiblePlayerFast(this)) {
	            if (!SendInSight(viewer)) continue;
	            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedInvis, viewer);
	        }
	    }
	}

    public void showFloatingEyeToInvis() {
        if (canDetectInvisible()) RefreshInvisibleInSight();
    }

    public void hideBlindToInvis() {
        if (!canDetectInvisible()) RefreshInvisibleInSight();
    }

    private void RefreshInvisibleInSight() {
        for (L1PcInstance target : CWorld.getInstance().getVisiblePlayerFast(this)) {
            if (target == null || !target.isInvisble() || target.IsSightAlly(this)) continue;
            target.SendInvisibleInSight(this);
        }
    }

	/**
	 * User::InSight / OutOfSight 쪽에서 사용할 최종  화면 판정.
	 * 화면 모양은  Point.isInScreen()을 그대로 사용한다.
	 */
	public boolean canSeeObject(CWorldObject obj) {
		if (obj == null || obj == this) {
			return false;
		}
		if (obj.getMap() != getMap()) {
			return false;
		}
		
		final int range = Config.PC_RECOGNIZE_RANGE;
		if (range == -1) {
			return isInScreen(obj);
		}
		return getTileLineDistance(obj) <= range;
	}

	private boolean hasSightPresence() {
		return getClusterMapId() >= 0 && !isLogoutStarted();
	}

	private boolean canSeePublishedObject(CWorldObject object) {
		return canSeeObject(object) && object.isPublishedIn(getMap());
	}

	public void inSight(CWorldObject obj) {
		if (!hasSightPresence() || obj == null || obj == this
				|| (obj instanceof L1PcInstance pc && !pc.hasSightPresence())
				|| knownsObject(obj) || !canSeePublishedObject(obj)) {
			return;
		}
		obj.onPerceive(this);

	}

	public void outOfSight(CWorldObject obj) {
		if (obj instanceof L1ItemInstance item) {
			L1GroundInventory.forgetItem(this, item);
			return;
		}
		if (obj == null || obj == this || !knownsObject(obj)) {
			return;
		}

		final CWorldObject current = CWorld.getInstance().findObject(obj.getId());
		if (current != null && current != obj && current.getClusterMapId() >= 0
				&& knownsObject(current) && canSeeObject(current)) {
			// The client has the replacement under the same wire ID.
			removeKnownObject(obj);
			return;
		}
		if (!forgetKnownObject(obj)) return;
		final var socket = getNetConnection();
		if (obj instanceof L1ClanJoinInstance sign) {
			sign.forgetViewer(this);
			if (socket == null || !socket.isCurrentCharacter(this)) return;
		}
		SC_RemoveObject.send(socket, obj);
	}

	public void onWorldMove(int oldMap, int oldX, int oldY) {
		if (!hasSightPresence()) return;
		refreshDungeonTime();

		final List<L1PcInstance> scannedPlayers = borrowKnownPlayers();
        try {
            for (int scanIndex = 0, scanSize = scannedPlayers.size(); scanIndex < scanSize; scanIndex++) {
                final L1PcInstance viewer = scannedPlayers.get(scanIndex);
			if (viewer == null || viewer == this) {
				continue;
			}
			if (!viewer.canSeePublishedObject(this)) {
				viewer.outOfSight(this);
			}
		
            }
        } finally {
            releaseKnownPlayers(scannedPlayers);
        }
		final List<CWorldObject> scannedObjects = borrowKnownObjects();
        try {
            for (int scanIndex = 0, scanSize = scannedObjects.size(); scanIndex < scanSize; scanIndex++) {
                final CWorldObject known = scannedObjects.get(scanIndex);
			if (known == null || known == this) {
				continue;
			}
			if (!canSeePublishedObject(known)) outOfSight(known);
		
            }
        } finally {
            releaseKnownObjects(scannedObjects);
        }

		final LocalWorldMap grid = CWorld.getInstance().getClusterGrid();
		final List<CWorldObject> nearby = grid.borrowNearby(this, Config.PC_RECOGNIZE_RANGE);
		try {
			for (int i = 0, size = nearby.size(); i < size; i++) {
				final CWorldObject visible = nearby.get(i);
				if (visible == null || visible == this || !canSeeObject(visible)) continue;
				reconcileSight(visible);
				if (visible instanceof L1PcInstance viewer) {
					if (viewer.canSeeObject(this)) viewer.inSight(this);
					else viewer.outOfSight(this);
				}
			}
		} finally {
			grid.releaseNearby(nearby);
		}
	}
	
	public void reconcileSight(CWorldObject obj) {
		// Ground tile containers stay in NPC's spatial lookup, not player AOI.
		if (obj instanceof L1GroundInventory) return;
		if (!hasSightPresence()) {
			outOfSight(obj);
			return;
		}
		if (obj instanceof L1ItemInstance item) {
			if (!L1GroundInventory.isVisibleGroundItem(this, item))
				L1GroundInventory.forgetItem(this, item);
			else if (!knownsObject(item))
				inSight(item);
			return;
		}
		if (obj == null || obj == this) {
			return;
		}

		if (!canSeePublishedObject(obj)) {
			outOfSight(obj);
			return;
		}

		if (!knownsObject(obj)) {
			inSight(obj);
		}
		if (knownsObject(obj) && obj instanceof L1NpcInstance) {
			final L1NpcInstance npc = (L1NpcInstance) obj;

			if (npc.getHiddenStatus() != 0) {
				npc.approachPlayer(this);
			}
		}
	}
	
	public void refreshSight() {
		boolean resyncGround = false;
		if (needsGroundSightRepair()) {
			groundSightRetry = false;
			resyncGround = true;
		}
		final List<CWorldObject> scannedObjects = borrowKnownObjects();
        try {
            for (int scanIndex = 0, scanSize = scannedObjects.size(); scanIndex < scanSize; scanIndex++) {
                final CWorldObject known = scannedObjects.get(scanIndex);
			if (known instanceof L1ItemInstance item) {
				if (!L1GroundInventory.isVisibleGroundItem(this, item))
					L1GroundInventory.forgetItem(this, item);
			} else if (known != null && !canSeePublishedObject(known)) {
				outOfSight(known);
			}
		
            }
        } finally {
            releaseKnownObjects(scannedObjects);
        }
		final LocalWorldMap grid = CWorld.getInstance().getClusterGrid();
		final List<CWorldObject> nearby = grid.borrowNearby(this, Config.PC_RECOGNIZE_RANGE);
		try {
			for (CWorldObject visible : nearby) {
				if (visible == null || visible == this) continue;
				if (resyncGround && visible instanceof L1ItemInstance item)
					L1GroundInventory.reconcileItem(this, item, true);
				else reconcileSight(visible);
			}
		} finally {
			grid.releaseNearby(nearby);
		}
	}
	
	public static boolean isHpBarTarget(CWorldObject obj) {
		if (obj instanceof L1MonsterInstance) {
			return true;
		}
		if (obj instanceof L1PcInstance) {
			return true;
		}
		if (obj instanceof L1SummonInstance) {
			return true;
		}
		if (obj instanceof L1CompanionInstance) {
			return true;
		}

		return false;
	}

	public void updateHpBar() {
		if (!hasSkillEffect(L1SkillId.GMSTATUS_HPBAR)) {
			return;
		}

		final LocalWorldMap grid = CWorld.getInstance().getClusterGrid();
		final List<CWorldObject> nearby = grid.borrowNearby(this, Config.PC_RECOGNIZE_RANGE);
		try {
			for (CWorldObject visible : nearby) {
				if (visible == null || !canSeeObject(visible)
						|| !isHpBarTarget(visible)) continue;
				SC_HPMeter.send(this, (L1Character) visible);
			}
		} finally {
			grid.releaseNearby(nearby);
		}
	}
	
	// 트루타겟 
	public int _trueTarget = 0;
	public int getTrueTarget() {
		return _trueTarget;
	}
	public void setTrueTarget(int i) {
		_trueTarget = i;
	}
	private volatile int _trueTargetId;

	public int getTrueTargetId() {
	    return _trueTargetId;
	}
	public void setTrueTargetId(int targetId) {
	    _trueTargetId = targetId;
	}
	public void clearTrueTargetId() {
	    _trueTargetId = 0;
	}
	
	private final CSkillReuseDelay skillReuseDelay = new CSkillReuseDelay();

	public CSkillReuseDelay getSkillReuseDelay() {
		return skillReuseDelay;
	}

	private final SharedReuseDelaysOfItems sharedReuseDelaysOfItems = new SharedReuseDelaysOfItems();

	public SharedReuseDelaysOfItems getSharedReuseDelaysOfItems() {
		return sharedReuseDelaysOfItems;
	}

	private final CCreatureController _creatureController;
	public CCreatureController getCreatureController() {
		return _creatureController;
	}
	
	private final CRegenController _regenController;
	public CRegenController getRegenController() {
		return _regenController;
	}
}
