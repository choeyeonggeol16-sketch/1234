package l1j.server.server.model;

import java.lang.ref.WeakReference;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.logging.Logger;
import java.util.stream.Stream;

import javolution.util.FastTable;

import l1j.server.Config;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.CPledgeCrestDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CPledgeMemberService;
import l1j.server.server.model.inventory.warehouse.ClanWarehouse;
import l1j.server.server.model.inventory.warehouse.WarehouseManager;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.utils.IntRange;

public class CPledge {
	public static class ClanMember extends CPledgeMember {
		public volatile String name;
		public volatile int rank;
		public final int memberId;

		public ClanMember(String name, int rank, int memberId) {
			this.name = name;
			this.rank = rank;
			this.memberId = memberId;
		}

		@Override final int GetDBID() { return memberId; }
	}

	public static final int CLAN_RANK_LEAGUE_PUBLIC = 2;
	public static final int CLAN_RANK_LEAGUE_PRINCE = 4;
	public static final int CLAN_RANK_LEAGUE_PROBATION = 5;
	public static final int CLAN_RANK_LEAGUE_GUARDIAN = 6;

	public static final int 부군주 = 3;
	public static final int 수련 = 7;
	public static final int 일반 = 8;
	public static final int 수호 = 9;
	public static final int 군주 = 10;
	public static final int 정예 = 13;
	private int _WarPoint;

	@SuppressWarnings("unused")
	private static final Logger _log = Logger.getLogger(CPledge.class.getName());

	private volatile int _clanId;

	private volatile String _clanName;
	private WeakReference<CClanRegistry> clanRegistry;

	private int _leaderId;

	private String _leaderName;

	private volatile int _castleId;

	private int _inCastleId = -1;

	private int _houseId;

	private int _alliance;

	private Timestamp _clanBirthday;

	private int _maxuser;
	private int _curuser;

	private volatile long _emblemIds; // high: persisted ID, low: validated visible ID
    private volatile long _lastCrestAttempt;

	private int _emblemStatus = 0;

	// private int _clan_exp; // 클랜경험치

    public record JoinPolicy(int setting, int type, String password) {}
    private static final JoinPolicy DEFAULT_JOIN_POLICY = new JoinPolicy(0, 0, null);
    private static final JoinPolicy UNAVAILABLE_JOIN_POLICY = new JoinPolicy(0, -1, null);
    private volatile JoinPolicy joinPolicy = DEFAULT_JOIN_POLICY;

	// public int getClanExp() { return _clan_exp; } // 클랜경험치
	// public synchronized void setClanExp(int clanexp) { _clan_exp = clanexp; }
	// // 클랜경험치
	// public synchronized void addClanExp(int clanexp) { _clan_exp += clanexp;
	// } // 클랜경험치

	public String getAnnouncement() {
		if (_clanName.equalsIgnoreCase(Config.신규혈맹이름))
			_announcement = ClanTable.CLAN_TUTORIAL_ANN;
		return _announcement;
	}

	public void setAnnouncement(String announcement) {
		this._announcement = announcement;
	}

	private String _announcement;

	public int getEmblemId() {
        final String name = _clanName;
        if (name == null) return 0;
        if (name.equalsIgnoreCase(Config.신규혈맹이름)) return CPledgeCrestDB.GetTutorialId();
        return (int) _emblemIds;
    }

    public int getStoredEmblemId() { return (int) (_emblemIds >> 32); }

    public void setEmblemId(int emblemId) {
        _emblemIds = ((long) emblemId << 32) | Integer.toUnsignedLong(CPledgeCrestDB.GetVisibleId(emblemId));
    }

    /** CPledgeCrestDB admits only one pending request for this clan. */
    public boolean TryAdmitCrestChange(long now, long intervalNs) {
        final long last = _lastCrestAttempt;
        if (last != 0 && now - last < intervalNs) return false;
        _lastCrestAttempt = now == 0 ? 1 : now;
        return true;
    }

	public int getEmblemStatus() {
		if (_clanName.equalsIgnoreCase(Config.신규혈맹이름))
			_emblemStatus = 1;
		return _emblemStatus;
	}

	public void setEmblemStatus(int emblemStatus) {
		this._emblemStatus = emblemStatus;
	}

	/** 혈맹자동가입 */
	private boolean _bot;
	private int _bot_style;
	private int _bot_level;
	/** 혈맹자동가입 */
    private static final User[] EMPTY_ONLINE = new User[0];

    private volatile int m_Dismissed;
    private static final java.util.concurrent.atomic.AtomicIntegerFieldUpdater<CPledge> DISMISSED =
            java.util.concurrent.atomic.AtomicIntegerFieldUpdater.newUpdater(CPledge.class, "m_Dismissed");

    public boolean IsDismissed() { return m_Dismissed != 0; }
    boolean TryBeginDismiss() { return DISMISSED.compareAndSet(this, 0, 1); }
    void CancelDismiss() { DISMISSED.compareAndSet(this, 1, 0); }
    void CommitDismiss() { DISMISSED.set(this, 2); }

    private final CPledgeMemberList clanMemberList = new CPledgeMemberList();

    public List<ClanMember> getClanMemberList() { return clanMemberList.view(); }

    public List<ClanMember> getClanMemberSnapshot() {
        return clanMemberList.snapshotView();
    }

    public ClanMember GetDbMember(int memberId) {
        return clanMemberList.GetDbMember(memberId);
    }

    public int GetDbMemberCount() {
        return clanMemberList.GetDbMemberCount();
    }

    public void addClanMember(String name, int rank, int memberId) {
        clanMemberList.AddDbMember(name, rank, memberId);
        ClanTable.updateOnlineUser(this);
    }

    /** DB load never enqueues a roster-count write. */
    public void addLoadedClanMember(String name, int rank, int memberId) {
        clanMemberList.AddDbMember(name, rank, memberId);
    }

    /** Memory-only detach, shared with the committed lifecycle. */
    ClanMember RemoveDbMember(int memberId) {
        return clanMemberList.RemoveDbMember(memberId);
    }

    private void FinishMemberRemoval(ClanMember removed) {
        if (removed == null) return;
        deleteClanRetrieveUser(removed.memberId);
        ClanTable.updateOnlineUser(this);
    }

    public void removeClanMember(int memberId) {
        FinishMemberRemoval(RemoveDbMember(memberId));
    }

    /** Compatibility for legacy name-only callers. */
    public void removeClanMember(String name) {
        FinishMemberRemoval(clanMemberList.RemoveDbMember(name));
    }

    public long getRosterRevision() {
        return clanMemberList.getRosterRevision();
    }

    public void invalidateRosterDetails() {
        clanMemberList.invalidateRosterDetails();
    }

	/////////// 혈맹리뉴얼//////////////
    public void setClanMemberRank(int memberId, int rank) {
        clanMemberList.setMemberRank(memberId, rank);
    }

    public void renameRosterMember(int memberId, String oldName, String newName) {
        clanMemberList.renameMember(memberId, oldName, newName);
    }

	/////////// 혈맹리뉴얼//////////////
	public int getOnlineMaxUser() {
		return _maxuser;
	}

	public void setOnlineMaxUser(int i) {
		_maxuser = i;
	}

	public int getCurrentUser() {
		return _curuser;
	}

	public void setCurrentUser(int i) {
		_curuser = i;
	}

    public void updateClanMemberOnline(User pc) {
        if (pc == null) return;
        ClanTable.updateOnlineUser(this);
    }

    /** Total and online count from one ordered structural snapshot. */
    public long GetMemberCounts() {
        return clanMemberList.getMemberCounts(this);
    }

    public int getCurrentOnlineMemebers() {
        return (int)GetMemberCounts();
    }

    public String[] getAllMembersName() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (ClanMember member : clanMemberList.snapshot()) names.add(member.name);
        return names.toArray(new String[0]);
    }

	public Timestamp getClanBirthDay() {
		return _clanBirthday;
	}

	public void setClanBirthDay(Timestamp t) {
		_clanBirthday = t;
	}

	public int getClanId() {
		return _clanId;
	}

	public void setClanId(int clan_id) {
		CClanRegistry.changeId(this, clan_id);
	}

	public String getClanName() {
		return _clanName;
	}

	public void setClanName(String clan_name) {
		CClanRegistry.rename(this, clan_name);
	}

	CClanRegistry clanRegistry() {
		return clanRegistry == null ? null : clanRegistry.get();
	}

	void setClanRegistry(WeakReference<CClanRegistry> registry) {
		clanRegistry = registry;
	}

	void assignClanId(int id) {
		_clanId = id;
	}

	void assignClanName(String name) {
		_clanName = name;
	}

	public int getLeaderId() {
		return _leaderId;
	}

	public void setLeaderId(int leader_id) {
		CClanRegistry.changeLeaderId(this, leader_id);
	}

	void assignLeaderId(int leaderId) {
		_leaderId = leaderId;
	}

	public String getLeaderName() {
		return _leaderName;
	}

	public void setLeaderName(String leader_name) {
		_leaderName = leader_name;
	}

	public int getCastleId() {
		return _castleId;
	}

	public void setCastleId(int hasCastle) {
		CClanRegistry.changeCastleId(this, hasCastle);
	}

	void assignCastleId(int hasCastle) {
		_castleId = hasCastle;
	}

	public int getInCastleId() {
		return _inCastleId;
	}

	public void setInCastleId(int i) {
		_inCastleId = i;
	}

	public int getHouseId() {
		return _houseId;
	}

	public void setHouseId(int hasHideout) {
		CClanRegistry.changeHouseId(this, hasHideout);
	}

	void assignHouseId(int houseId) {
		_houseId = houseId;
	}

	public int getAlliance() {
		return _alliance;
	}

	public void setAlliance(int alliance) {
		_alliance = alliance;
	}

    private User FindOnlineMember(ClanMember member) {
        return member.FindOnlineMember(CWorld.getInstance(), getClanId());
    }

    public boolean isOnlineMember(User pc) {
        if (pc == null || IsDismissed()) return false;
        ClanMember member = clanMemberList.GetDbMember(pc.getId());
        return member != null && FindOnlineMember(member) == pc;
    }

    public Stream<User> onlinePlayers() {
        return createMembersStream().map(this::FindOnlineMember).filter(java.util.Objects::nonNull);
    }

    public boolean hasAtLeastOnlineMembers(int minimum) {
        if (minimum <= 0) return true;
        return clanMemberList.countOnlineMembers(getClanId(), minimum) == minimum;
    }

    public int getOnlineMemberCount() {
        return clanMemberList.countOnlineMembers(getClanId(), Integer.MAX_VALUE);
    }

    public void ServeForAllMember(CPledgeMemberService service, User speaker,
            int channel, CAsyncSendConstBuffer shared) {
        clanMemberList.ServeForAllMember(this, service, speaker, channel, shared);
    }

    public User[] getOnlineClanMember() {
        final ClanMember[] members = clanMemberList.snapshot();
        if (members.length == 0) return EMPTY_ONLINE;
        User[] online = null;
        int count = 0;
        for (ClanMember member : members) {
            final User pc = FindOnlineMember(member);
            if (pc == null) continue;
            if (online == null) {
                // Use the online index only for sizing. A concurrent login or
                // clan change must not truncate the roster-ordered snapshot.
                final int candidates = members.length == 1 ? 1
                        : CWorld.getInstance().getOnlineClanCandidateCount(getClanId());
                online = new User[Math.clamp(candidates, 1, members.length)];
            } else if (count == online.length) {
                online = Arrays.copyOf(online, members.length);
            }
            online[count++] = pc;
        }
        if (count == 0) return EMPTY_ONLINE;
        return count == online.length ? online : Arrays.copyOf(online, count);
    }

    public String getAllMembersFP() {
        StringBuilder result = new StringBuilder();
        for (ClanMember member : clanMemberList.snapshot()) result.append(member.name).append(' ');
        return result.toString();
    }

    public String getOnlineMembersFP() {
        StringBuilder result = new StringBuilder();
        for (ClanMember member : clanMemberList.snapshot()) {
            if (FindOnlineMember(member) != null) result.append(member.name).append(' ');
        }
        return result.toString();
    }

	private int _rankTime;
	private Timestamp _rankDate;

	public int getRankTime() {
		return _rankTime;
	}

	public void setRankTime(int i) {
		_rankTime = i;
	}

	public Timestamp getRankDate() {
		return _rankDate;
	}

	public void setRankDate(Timestamp t) {
		_rankDate = t;
	}

	/** 혈맹자동가입 */
	public boolean isBot() {
		return _bot;
	}

	public void setBot(boolean _bot) {
		this._bot = _bot;
	}

	public int getBotStyle() {
		return _bot_style;
	}

	public void setBotStyle(int _bot_style) {
		this._bot_style = _bot_style;
	}

	public int getBotLevel() {
		return _bot_level;
	}

	public void setBotLevel(int _bot_level) {
		this._bot_level = _bot_level;
	}

	/** 혈맹자동가입 */
	// 문장주시 목록
	private final FastTable<String> GazeList = new FastTable<>();

	// 문장주시 추가
	public void addGazelist(String name) {
		synchronized (GazeList) {
			if (name != null && !GazeList.contains(name)) GazeList.add(name);
		}
	}

	// 문장주시 삭제
	public void removeGazelist(String name) {
		synchronized (GazeList) {
			GazeList.remove(name);
		}
	}

	// 문장주시 사이즈
	public int getGazeSize() {
		synchronized (GazeList) {
			return GazeList.size();
		}
	}

	// 주시 리스트 반환
	public List<String> getGazeList() {
		synchronized (GazeList) {
			return List.copyOf(GazeList);
		}
	}

    public User getonline간부() {
        User selected = null;
        int oldrank = 0;
        for (ClanMember member : clanMemberList.snapshot()) {
            User pc = FindOnlineMember(member);
            if (pc == null) continue;
            int rank = pc.getClanRank();
            if (rank >= CPledge.수호 && oldrank < rank) {
                oldrank = rank;
                selected = pc;
            }
        }
        return selected;
    }

	public int getJoinSetting() {
		return joinPolicy.setting();
	}

	public void setJoinSetting(int i) {
        final JoinPolicy policy = joinPolicy;
        joinPolicy = new JoinPolicy(i, policy.type(), policy.password());
	}

	public int getJoinType() {
		return joinPolicy.type();
	}

	public void setJoinType(int i) {
        final JoinPolicy policy = joinPolicy;
        joinPolicy = new JoinPolicy(policy.setting(), i, policy.password());
	}

	/** 혈맹버프 포인트 **/
	private volatile int _bless;
	private volatile int _blesscount;
	private final int[] buffTimes = new int[4];
	// Only the active stance runs. Persist whole seconds, never a JVM clock value.
	private static final long SECOND_NS = 1_000_000_000L;
	private long m_nBlessingEndTime;
	private long blessingGeneration;
	private int expiryClanId;

	public record Blessing(int number, int time, long generation) {}

	/** Called under the clan monitor. Round up like the character skill timer. */
	private int GetAbnormalTime() {
		if (_bless == 0) return 0;
		final long remaining = m_nBlessingEndTime - System.nanoTime();
		return remaining <= 0 ? 0 : (int) (1 + (remaining - 1) / SECOND_NS);
	}

	public synchronized int[] getBuffTime() {
		final int[] times = buffTimes.clone();
		if (_bless != 0) times[_bless - 1] = GetAbnormalTime();
		return times;
	}

	public synchronized int getBuffTime(int slot) {
		return _bless != 0 && slot == _bless - 1 ? GetAbnormalTime() : buffTimes[slot];
	}

	/** Reload candidates are detached. Do not restart a live stance from a stale SQL checkpoint. */
	public void RestoreBlessingTime(CPledge live) {
		if (live == null || _bless == 0 || live == this) return;
		synchronized (live) {
			if (live._clanId == _clanId && live._bless == _bless
					&& live.m_nBlessingEndTime - m_nBlessingEndTime < 0) {
				m_nBlessingEndTime = live.m_nBlessingEndTime;
			}
		}
	}

	public synchronized void setBuffTime(int slot, int time) {
		buffTimes[slot] = IntRange.ensure(time, 0, 172800);
		if (_bless == slot + 1) m_nBlessingEndTime = System.nanoTime() + buffTimes[slot] * SECOND_NS;
	}

	public synchronized void setBuffTime(int a, int b, int c, int d) {
		setBuffTime(0, a);
		setBuffTime(1, b);
		setBuffTime(2, c);
		setBuffTime(3, d);
	}

	public synchronized Blessing getBlessing() {
		return new Blessing(_bless, GetAbnormalTime(), blessingGeneration);
	}

	public synchronized boolean hasPendingBlessingExpiry() {
		return expiryClanId != 0 && expiryClanId == getClanId();
	}

	public synchronized long beginBlessingExpiry(int number) {
		if (_bless != number || number == 0 || hasPendingBlessingExpiry() || GetAbnormalTime() != 0) return 0;
		expiryClanId = getClanId();
		return blessingGeneration;
	}

	public synchronized boolean matchesBlessingExpiry(int clanId, int number, long generation) {
		return getClanId() == clanId && expiryClanId == clanId
				&& _bless == number && blessingGeneration == generation;
	}

	public synchronized void cancelBlessingExpiry(int clanId, int number, long generation) {
		if (matchesBlessingExpiry(clanId, number, generation)) expiryClanId = 0;
	}

	public synchronized long completeBlessingExpiry(int clanId, int number, long generation) {
		if (!matchesBlessingExpiry(clanId, number, generation)) return 0;
		setBless(0);
		return blessingGeneration;
	}

	public synchronized boolean matchesBlessing(int number, long generation) {
		return _bless == number && blessingGeneration == generation;
	}

	public int getBlessCount() {
		return _blesscount;
	}

	public void setBlessCount(int i) {
		_blesscount = IntRange.ensure(i, 0, 400000000);
	}

	public void addBlessCount(int i) {
		_blesscount += i;
		if (_blesscount > 400000000)
			_blesscount = 400000000;
		else if (_blesscount < 0)
			_blesscount = 0;
	}

	public int getBless() {
		return _bless;
	}

	public synchronized void setBless(int i) {
		final int next = i >= 1 && i <= 4 ? i : 0;
		if (next != _bless) {
			if (_bless != 0) buffTimes[_bless - 1] = GetAbnormalTime();
			m_nBlessingEndTime = next == 0 ? 0L : System.nanoTime() + buffTimes[next - 1] * SECOND_NS;
			_bless = next;
		}
		blessingGeneration++;
		expiryClanId = 0;
		CClanRegistry.blessingChanged(this);
	}

	/** 2016.11.25 server 앱센터 혈맹 **/
	public String getJoinPassword() {
		return joinPolicy.password();
	}

    public JoinPolicy getJoinPolicy() { return joinPolicy; }
    public void setJoinPolicy(JoinPolicy policy) { joinPolicy = policy; }
    public void suspendJoinPolicy() { joinPolicy = UNAVAILABLE_JOIN_POLICY; }

	/** 2016.11.25 server 앱센터 혈맹 **/

	private volatile long _warPoint;
	private volatile boolean _warPointUncertain;
	public boolean isWarPointUncertain() { return _warPointUncertain; }
	public void markWarPointUncertain() { _warPointUncertain = true; }
	private static final java.util.concurrent.atomic.AtomicLongFieldUpdater<CPledge> WAR_POINT =
		java.util.concurrent.atomic.AtomicLongFieldUpdater.newUpdater(CPledge.class, "_warPoint");

	public int getWarPoint() {
		final long points = _warPoint;
		return points <= 0 ? 0 : points >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) points;
	}

	/** Initial DB load only. Durable point changes use addWarPointCommitted. */
	public void setWarPoint(int i) {
		_warPoint = i;
	}

	/** SQL and its receipt have already committed. Delta updates commute across CIO owners. */
	public void addWarPointCommitted(int delta) {
		WAR_POINT.getAndAdd(this, delta);
	}

	public void incWarPoint() {
		ClanTable.changeWarPoint(this, 1, null);
	}

	public boolean decWarPoint() {
		if (getWarPoint() <= 0) return false;
		return ClanTable.changeWarPoint(this, -1, null);
	}

	public Stream<ClanMember> createMembersStream() {
		return clanMemberList.stream();
	}

	public Stream<ClanMember> createOnlineMembers() {
		return createMembersStream().filter(member -> clanMemberList.isOnlineMember(this, member));
	}

	

	

	

	

	private static final AtomicReferenceFieldUpdater<CPledge, War> CURRENT_WAR =
			AtomicReferenceFieldUpdater.newUpdater(CPledge.class, War.class, "_currentWar");
	private volatile War _currentWar;

	public void setCurrentWar(War war) {
		_currentWar = war;
	}

	public boolean compareAndSetCurrentWar(War expected, War war) {
		return CURRENT_WAR.compareAndSet(this, expected, war);
	}

	public void clearCurrentWar(War expected) {
		CURRENT_WAR.compareAndSet(this, expected, null);
	}

	public War getCurrentWar() {
		return _currentWar;
	}

	private boolean _isRedKnight = false;

	public boolean isRedKnight() {
		return _isRedKnight;
	}

	public void setRedKnight(boolean b) {
		_isRedKnight = b;
	}

	public void outOfWarArea(int castleId) {
		final int[] loc = CCastleLocation.getGetBackLoc(castleId);
        for (ClanMember member : clanMemberList.snapshot()) {
            User pc = FindOnlineMember(member);
            if (pc != null && CCastleLocation.checkInWarArea(castleId, pc)) {
                pc.TeleportToLocation(loc[0], loc[1], (short) loc[2], 5, 169, true, false);
            }
        }
	}

	//TODO 혈맹 버프 리뉴얼 2017-11-12
	private int _BuffFirst = 0;
	private int _BuffSecond = 0;
	private int _BuffThird = 0;
	private int _EinhasadBlessBuff = 0;

	public int getBuffFirst() {
		return _BuffFirst;
	}

	public void setBuffFirst(int i) {
		_BuffFirst = i;
	}

	public int getBuffSecond() {
		return _BuffSecond;
	}

	public void setBuffSecond(int i) {
		_BuffSecond = i;
	}

	public int getBuffThird() {
		return _BuffThird;
	}

	public void setBuffThird(int i) {
		_BuffThird = i;
	}
	
	public int getEinhasadBlessBuff() {
		return _EinhasadBlessBuff;
	}

	public void setEinhasadBlessBuff(int i) {
		_EinhasadBlessBuff = i;
	}

    public void deleteClanRetrieveUser(User pc) {
        final WarehouseManager manager = WarehouseManager.getInstance();
        final ClanWarehouse clanWarehouse = manager.findExistingClanWarehouse(getClanName());
        if (clanWarehouse != null) clanWarehouse.ReleaseWarehouseUser(pc);
        manager.releaseOfflineClanWarehouse(this);
    }

	public void deleteClanRetrieveUser(int targetObjectId){
        final WarehouseManager manager = WarehouseManager.getInstance();
        final ClanWarehouse clanWarehouse = manager.findExistingClanWarehouse(getClanName());
        if (clanWarehouse != null) clanWarehouse.releaseWarehouseUser(targetObjectId);
        manager.releaseOfflineClanWarehouse(this);
	}
	
}

