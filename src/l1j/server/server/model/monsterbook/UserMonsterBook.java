package l1j.server.server.model.monsterbook;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.hash.TIntHashSet;

import l1j.server.server.model.monsterbook.MonsterBookCard;
import l1j.server.server.model.monsterbook.UserMonsterBookDB;
import l1j.server.server.model.monsterbook.MonsterBookManager;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookDeckDB;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookRewardDB;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoReader;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ACHIEVEMENT_COMPLETE_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK.eResultCode;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ADD_COMPLETED_ACHIEVEMENT_BATCH;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ADD_CRITERIA_PROGRESS_BATCH;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CRITERIA_UPDATE_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MONSTER_BOOK_V2_INFO_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MONSTER_BOOK_V2_UPDATE_STATE_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.CompletedAchievement;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.eMonsterBookV2DeckState;

/**
 * 캐릭터 도감 데이터 — 도메인 모델 + DB 저장 코덱 + 와이어 발신
 *
 * 저장 포맷 (DB character_data 컬럼, body-only — 구와 바이트 호환):
 *  [1]=object_id uint32, [2]=UserCard repeated msg,
 *  [3]=CompletedAchievement repeated msg, [4]=MonsterBookV2Info.DeckT repeated msg,
 *  [5]=decks_version int64
 */
public class UserMonsterBook {
    private static final Logger LOG = Logger.getLogger(UserMonsterBook.class.getName());
	
    public static UserMonsterBook newInstance(ResultSet rs) throws Exception{
        UserMonsterBook book = load(rs.getBytes("character_data"));
        // The row already exists. Detached loads used by codecs and receipts
        // do not make this promise, and a newly created book still needs an INSERT.
        book.persistenceDirty = false;
        return book;
    }
    
    public static UserMonsterBook newInstance(){
        return new UserMonsterBook();
    }

    /** DB blob → 도메인. protobuf 표준 인코딩이라 구로 저장된 기존 데이터도 그대로 읽힘 */
    public static UserMonsterBook load(byte[] blob){
        UserMonsterBook d = new UserMonsterBook();
        if(blob == null || blob.length == 0)
            return d;
        d.loadFrom(new ProtoReader(blob, 0, blob.length));
        return d;
    }

    private int _object_id;
    private final int persistenceGeneration = UserMonsterBookDB.generation();

    int persistenceGeneration() { return persistenceGeneration; }
    private TIntObjectHashMap<UserCard> _progresses;
    private TIntObjectHashMap<CompletedAchievement> _achievements;
    private volatile ArrayList<MonsterBookV2Info.DeckT> _decks;
    private volatile long _decks_version;
    private volatile int _bit;   // 도메인 내부 has_* 용도로만 유지 (realloc_decks에서 사용)

    // Only touched cards are admitted. The existing user heartbeat drains
    // absolute client quantities; no per-kill callback, queue or worker.
    private transient TIntHashSet m_DirtyCriteria;
    private transient TIntHashSet m_DirtyAchievements;
    private transient volatile boolean m_NeedClientUpdate;
    private transient volatile boolean m_NeedCompletionSave;
    // Guarded by this book's existing monitor. The client batch and save
    // scheduling flags can be cleared without acknowledging DB changes.
    private transient boolean persistenceDirty;
    // Only a reward receipt may advance this stage. Other card kills remain
    // authoritative; their snapshots wait until the receipt's replay.
    private transient int m_PendingAchievementId;
    private transient volatile boolean m_NeedWeeklyNotice;

    private UserMonsterBook(){}

    // ─────────────────────────────────────────────
    // ─────────────────────────────────────────────

    private void loadFrom(ProtoReader r){
        while(!r.isAtEnd()){
            int tag = r.tag();
            switch(tag){
            case (1 << 3) | 0:                       // object_id varint
                set_object_id(r.varint32());
                break;
            case (2 << 3) | 2: {                     // progress submessage
                ProtoReader sub = r.subReader();
                add_progresses(UserCard.loadFrom(sub));
                break;
            }
            case (3 << 3) | 2:                       // achievement submessage
                add_achievements(readAchievement(r.subReader()));
                break;
            case (4 << 3) | 2: {                     // deck submessage
                ProtoReader sub = r.subReader();
                add_decks(MonsterBookV2Info.DeckT.loadFrom(sub));
                break;
            }
            case (5 << 3) | 0:                       // decks_version varint
                set_decks_version(r.varint64());
                break;
            default:
                r.skip(tag & 7);
            }
        }
        if (_decks != null) {
            for (int i = 0, n = _decks.size(); i < n; i++) {
                MonsterBookV2Info.DeckT deck = _decks.get(i);
                if (deck != null) deck.alignWireIndices(i);
            }
        }
    }

    /** CompletedAchievement submessage 파싱 — [1]id uint32, [2]time uint64, [3]get_reward bool */
    private static CompletedAchievement readAchievement(ProtoReader r){
        CompletedAchievement a = CompletedAchievement.newInstance();
        while(!r.isAtEnd()){
            int tag = r.tag();
            switch(tag){
            case (1 << 3) | 0: a.set_achievement_id(r.varint32()); break;
            case (2 << 3) | 0: a.set_completed_time(r.varint64()); break;
            case (3 << 3) | 0: a.set_get_reward(r.varint32() != 0); break;
            default: r.skip(tag & 7);
            }
        }
        return a;
    }

    /** 도메인 → DB body 직렬화. storeCharacterBqs가 이걸 저장 (body-only, 구와 동일 포맷) */
    public synchronized byte[] save(){
        try (ProtoWriter w = ProtoWriter.borrow()) {
            if(has_object_id())
                w.uint32(1, _object_id);
            if (_progresses != null){
                int[] ids = sortedKeys(_progresses);
                for (int id : ids) {
                    UserCard p = _progresses.get(id);
                    w.msg(2);
                    p.saveBody(w);
                    w.end();
                }
            }
            if (_achievements != null){
                int[] ids = sortedKeys(_achievements);
                for (int id : ids) {
                    CompletedAchievement a = _achievements.get(id);
                    w.msg(3);
                    w.uint32(1, a.get_achievement_id())
                     .uint64(2, a.get_completed_time())
                     .bool(3, a.get_get_reward());
                    w.end();
                }
            }
            if(has_decks()){
                for(MonsterBookV2Info.DeckT d : _decks){
                    w.msg(4);
                    d.saveBody(w);
                    w.end();
                }
            }
            if(has_decks_version())
                w.int64(5, _decks_version);
            return w.bodyBytes();
        }
    }

    private static int[] sortedKeys(TIntObjectHashMap<?> index) {
        int[] ids = index.keys();
        Arrays.sort(ids);
        return ids;
    }

    // ─────────────────────────────────────────────
    // 도메인 로직 — 구와 100% 동일, 와이어 발신만 신버전
    // ─────────────────────────────────────────────

    /** L1 keeps reward eligibility authoritative immediately; ordinary
     * progress notifications are merged on the existing User timer. */
    public synchronized void IncrementMonsterCardKillCount(L1PcInstance pc, int npcId) {
        if (!Owns(pc)) return;
        final var cards = MonsterBookScript.getInstance().GetCardsByNpcId(npcId);
        boolean weeklyCompleted = false;
        for (int i = 0, size = cards.size(); i < size; i++) {
            final MonsterBookCard card = cards.get(i);
            AccumulateCard(card);
            weeklyCompleted |= onDeck(pc, card);
        }
        // Ordinary claims can carry live progress in their receipt. The
        // user timer saves and sends it. Weekly claims read the stored deck.
        if (weeklyCompleted) MergeMonsterBook(pc);
    }

    /** GM progression uses the same checked mutation and completion path. */
    public synchronized void IncrementMonsterCardKillCount(L1PcInstance pc, MonsterBookCard card) {
        if (!Owns(pc) || card == null) return;
        final boolean completed = AccumulateCard(card);
        if (onDeck(pc, card) || completed) MergeMonsterBook(pc);
    }

    private boolean Owns(L1PcInstance pc) {
        return pc != null && !pc.isLogoutStarted() && pc.GetMonsterBook() == this
                && persistenceGeneration == UserMonsterBookDB.generation() && !UserMonsterBookDB.resetFenced()
                && has_object_id() && _object_id == pc.getId();
    }

    private boolean onDeck(L1PcInstance pc, MonsterBookCard card) {
        final int difficulty = card.getWeekDifficulty();
        if (difficulty < 0 || difficulty > 2) return false;
        final MonsterBookV2Info.DeckT deck = get_deck(difficulty);
        if (deck == null) return false;
        int criteriaId = card.getCriteriaId();
        var progress = deck.findCard(criteriaId);
        if (progress == null) {
            criteriaId = remapForDeck(criteriaId);
            progress = deck.findCard(criteriaId);
        }
        // A deck can advance even when it does not complete. Mark before
        // publishing the amount packet so send failure cannot hide the change.
        if (progress != null && deck.get_state() == eMonsterBookV2DeckState.DS_IN_PROGRESS
                && !progress.isCompleted())
            persistenceDirty = true;
        if (!deck.onUpdateIsComplete(pc, criteriaId)) return false;
        deck.set_state(eMonsterBookV2DeckState.DS_COMPLETED);
        persistenceDirty = true;
        m_NeedCompletionSave = true;
        SC_MONSTER_BOOK_V2_UPDATE_STATE_NOTI.send(pc, deck);
        return true;
    }

    /**  주간퀘 카드 매칭 보정 —  */
    private static int remapForDeck(int criteria){
        switch(criteria){
        case 648: return 649;
        case 647: return 648;
        default:  return criteria;
        }
    }

    public UserMonsterBook send_decks_noti(L1PcInstance pc){
        MonsterBookV2Info v2Info = MonsterBookV2Info.newInstance();
        v2Info.set_system(WeeklyMonsterBookRewardDB.getInstance().get());
        v2Info.set_decks(_decks);
        SC_MONSTER_BOOK_V2_INFO_NOTI.send(pc, v2Info);
        return this;
    }

    
    /** Mutation is separate from network/DB dispatch and is shared by all
     * kill sources. Saturated/completed criteria do not generate dirty work. */
    private synchronized boolean AccumulateCard(MonsterBookCard card) {
        if (card == null || !has_object_id()) return false;
        final int id = card.getCriteriaId();
        UserCard progress = get_progress(id);
        if (progress == null) {
            progress = UserCard.newInstance(card);
            add_progresses(progress);
        }
        final int level = progress.get_current_ahcievement_level();
        if (level < 0 || level >= 3 || !progress.has_progress()) return false;
        final long before = progress.getCurrentQuantity();
        final boolean complete = progress.onUpdateIsComplete(card);
        if (progress.getCurrentQuantity() == before) return false;
        persistenceDirty = true;
        if (m_DirtyCriteria == null) m_DirtyCriteria = new TIntHashSet(4);
        m_DirtyCriteria.add(id);
        if (complete) {
            final CompletedAchievement achievement = CompletedAchievement.newInstance(card.getAchievementId() + level);
            add_achievements(achievement);
            if (m_DirtyAchievements == null) m_DirtyAchievements = new TIntHashSet(2);
            m_DirtyAchievements.add(achievement.get_achievement_id());
            m_NeedCompletionSave = true;
        }
        m_NeedClientUpdate = true;
        return complete;
    }

    /** Existing User timer/critical completion only. Failed admission or
     * backpressure retains dirty state for the next heartbeat. */
    public void MergeMonsterBook(L1PcInstance pc) {
        final var activeCalendar = MonsterBookManager.BQS_UPDATE_CALENDAR;
        final boolean weeklyDue = activeCalendar != null
                && (!has_decks_version() || Math.abs(activeCalendar.getTimeInMillis() - get_decks_version()) > 1000L);
        if (!m_NeedClientUpdate && !m_NeedCompletionSave && !weeklyDue && !m_NeedWeeklyNotice) return;
        synchronized (this) {
            if (!Owns(pc)) return;
            if (weeklyDue) RefreshWeeklyDecks(pc, false);
            if (m_NeedCompletionSave && m_PendingAchievementId == 0) {
                try {
                    UserMonsterBookDB.UpdateMonsterBookToDB(this, false);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Monster book snapshot admission failed: " + _object_id, failure);
                    return;
                }
            }
            if (m_NeedWeeklyNotice) {
                send_decks_noti(pc);
                m_NeedWeeklyNotice = false;
            }
            if (m_DirtyCriteria != null) {
                for (var it = m_DirtyCriteria.iterator(); it.hasNext();) {
                    final int id = it.next();
                    final UserCard progress = get_progress(id);
                    if (progress == null || SC_CRITERIA_UPDATE_NOTI.sendFields(pc, id, progress.getCurrentQuantity()))
                        it.remove();
                }
            }
            // A completion must not precede its absolute progress notification.
            if ((m_DirtyCriteria == null || m_DirtyCriteria.isEmpty()) && m_DirtyAchievements != null) {
                for (var it = m_DirtyAchievements.iterator(); it.hasNext();) {
                    final CompletedAchievement achievement = get_achievement(it.next());
                    if (achievement == null || SC_ACHIEVEMENT_COMPLETE_NOTI.sendOf(pc, achievement)) it.remove();
                }
            }
            m_NeedClientUpdate = (m_DirtyCriteria != null && !m_DirtyCriteria.isEmpty())
                    || (m_DirtyAchievements != null && !m_DirtyAchievements.isEmpty());
        }
    }

    synchronized eResultCode BeginReward(L1PcInstance pc, MonsterBookCard card, int achievementId) {
        if (!MonsterBookManager.BQS_IS_ONUPDATE_BOOKS || !Owns(pc)
                || card == null || m_PendingAchievementId != 0)
            return eResultCode.REQUEST_REWARD_FAIL;
        final UserCard progress = get_progress(card.getCriteriaId());
        if (progress == null) return eResultCode.REQUEST_REWARD_FAIL;
        final int level = progress.get_current_ahcievement_level();
        if (level < 0 || level >= 3) return eResultCode.REQUEST_REWARD_FAIL;
        if (achievementId != card.getAchievementId() + level)
            return eResultCode.REQUEST_REWARD_FAIL_NOT_COMPLETED;
        final CompletedAchievement achievement = get_achievement(achievementId);
        if (achievement == null) return eResultCode.REQUEST_REWARD_FAIL_NOT_COMPLETED;
        if (achievement.get_get_reward())
            return eResultCode.REQUEST_REWARD_FAIL_ALREADY_GET_REWARD;
        // Reserve only. A separate ordered snapshot here races the receipt's
        // own CacheD admission (which rejects an outstanding character DB job).
        // The receipt itself materializes an unsaved completion atomically.
        m_PendingAchievementId = achievementId;
        return null;
    }

    synchronized boolean HasPendingReward() { return m_PendingAchievementId != 0; }

    synchronized void MarkSnapshotRequired() { m_NeedCompletionSave = true; }

    synchronized void CancelReward(int achievementId) {
        if (m_PendingAchievementId == achievementId) m_PendingAchievementId = 0;
    }

    synchronized void CompleteReward(L1PcInstance pc, int criteriaId, int achievementId, int level) {
        if (pc.GetMonsterBook() != this || m_PendingAchievementId != achievementId)
            throw new IllegalStateException("Monster book receipt owner changed");
        final UserCard progress = get_progress(criteriaId);
        final CompletedAchievement achievement = get_achievement(achievementId);
        if (progress == null || achievement == null || achievement.get_get_reward()
                || progress.get_current_ahcievement_level() != level)
            throw new IllegalStateException("Monster book receipt preimage changed");
        achievement.set_get_reward(true);
        progress.increase_current_achievement_level();
        persistenceDirty = true;
        m_PendingAchievementId = 0;
        // Publish before the owner barrier releases. A later save may include
        // kills or a weekly rollover that arrived while the receipt was pending.
        m_NeedCompletionSave = true;
    }

    synchronized boolean NeedsPersistence() { return persistenceDirty; }

    /** Capture and admission share this monitor, so no intervening mutation
     * can be cleared. CacheD owns retries of the immutable bytes after admission.
     */
    public synchronized void MarkSnapshotAdmitted() {
        persistenceDirty = false;
        m_NeedCompletionSave = false;
    }

    synchronized void CompleteWeeklyReward(L1PcInstance pc, long version, int index) {
        var deck = get_deck(index);
        // The durable reward key is the week and slot. A forced refresh of
        // that same week can replace the object before the receipt replays.
        if (pc.GetMonsterBook() == this && _decks_version == version && deck != null)
            deck.set_state(eMonsterBookV2DeckState.DS_REWARDED);
    }

    synchronized MonsterBookV2Info.DeckT rewardedWeeklyDeck(L1PcInstance pc, long version, int index) {
        var deck = get_deck(index);
        return pc.GetMonsterBook() == this && _decks_version == version && deck != null
                && deck.get_state() == eMonsterBookV2DeckState.DS_REWARDED ? deck : null;
    }

    /** Remove both indexes together and return the criteria IDs for client updates. */
    public synchronized int[] resetProgress() {
        if (m_PendingAchievementId != 0)
            throw new IllegalStateException("Monster book reward is pending");
        final int[] ids = _progresses == null ? new int[0] : sortedKeys(_progresses);
        _progresses = null;
        _achievements = null;
        if (m_DirtyCriteria != null) m_DirtyCriteria.clear();
        if (m_DirtyAchievements != null) m_DirtyAchievements.clear();
        m_NeedClientUpdate = false;
        persistenceDirty = true;
        m_NeedCompletionSave = true;
        return ids;
    }

    public UserMonsterBook send_bqs_batch(L1PcInstance pc){
        return send_bqs_batch(pc, true);
    }

    public UserMonsterBook send_bqs_batch(L1PcInstance pc, boolean persist){
        if (persist) UserMonsterBookDB.UpdateMonsterBookToDB(this, false);
    	  
        ArrayList<SC_ADD_COMPLETED_ACHIEVEMENT_BATCH.Achievement> achievementBatch = new ArrayList<>();
        ArrayList<SC_ADD_CRITERIA_PROGRESS_BATCH.Progress> criteriaBatch = new ArrayList<>();

        synchronized (this) {
            if (_progresses != null) {
                for (int id : sortedKeys(_progresses)) {
                    UserCard progress = _progresses.get(id);
                    criteriaBatch.add(new SC_ADD_CRITERIA_PROGRESS_BATCH.Progress(
                            progress.get_criteria_id(), progress.getCurrentQuantity()));
                }
            }
            if (_achievements != null) {
                for (int id : sortedKeys(_achievements))
                    achievementBatch.add(SC_ADD_COMPLETED_ACHIEVEMENT_BATCH.Achievement.of(_achievements.get(id)));
            }
        }

        SC_ADD_COMPLETED_ACHIEVEMENT_BATCH.sendFields(pc, 0, 0, achievementBatch);
        SC_ADD_CRITERIA_PROGRESS_BATCH.sendFields(pc, 0, 0, criteriaBatch);

        return this;
    }

    // ─────────────────────────────────────────────
    // getter/setter — 순수 도메인 (has_* 유지)
    // ─────────────────────────────────────────────

    public int get_object_id(){
        return _object_id;
    }
    public synchronized void set_object_id(int id){
        if (!has_object_id() || _object_id != id) persistenceDirty = true;
        _bit |= 0x01;
        _object_id = id;
    }
    public boolean has_object_id(){
        return (_bit & 0x01) == 0x01;
    }
    public synchronized UserCard get_progress(int criteria_id){
        return _progresses != null ? _progresses.get(criteria_id) : null;
    }
    public synchronized void add_progresses(UserCard progress){
        if (_progresses == null) _progresses = new TIntObjectHashMap<>();
        _progresses.put(progress.get_criteria_id(), progress);
        persistenceDirty = true;
    }
    public synchronized CompletedAchievement get_achievement(int achievement_id){
        return _achievements != null ? _achievements.get(achievement_id) : null;
    }
    public synchronized void add_achievements(CompletedAchievement achievement){
        if (_achievements == null) _achievements = new TIntObjectHashMap<>();
        _achievements.put(achievement.get_achievement_id(), achievement);
        persistenceDirty = true;
    }
    public MonsterBookV2Info.DeckT get_deck(int difficulty){
        final var decks = _decks;
        return decks != null && difficulty >= 0 && difficulty < decks.size() ? decks.get(difficulty) : null;
    }
    public ArrayList<MonsterBookV2Info.DeckT> get_decks(){
        return _decks;
    }
    public synchronized UserMonsterBook realloc_decks(L1PcInstance pc){
        final var week = WeeklyMonsterBookDeckDB.GetWeekGeneration();
        if (week == null || !has_object_id()) return this;
        if(!has_decks_version() || Math.abs(week.version() - get_decks_version()) > 1000L){
            drain_decks(week.decks(), pc.getLevel());
            set_decks_version(week.version());
            m_NeedCompletionSave = true;
            UserMonsterBookDB.UpdateMonsterBookToDB(this, false);
        }
        return this;
    }

    /** The rollover publisher never holds its definition lock while entering
     * a user book. Login and timer copy a single committed date/deck pair. */
    public synchronized boolean RefreshWeeklyDecks(L1PcInstance pc, boolean force) {
        if (!Owns(pc)) return false;
        final var week = WeeklyMonsterBookDeckDB.GetWeekGeneration();
        if (week == null) return false;
        if (!force && has_decks_version() && Math.abs(week.version() - get_decks_version()) <= 1000L)
            return false;
        drain_decks(week.decks(), pc.getLevel());
        set_decks_version(week.version());
        m_NeedCompletionSave = true;
        m_NeedWeeklyNotice = true;
        UserMonsterBookDB.UpdateMonsterBookToDB(this, false);
        send_decks_noti(pc);
        m_NeedWeeklyNotice = false;
        return true;
    }

    public void drain_decks(ArrayList<MonsterBookV2Info.DeckT> decks, int level){
        ArrayList<MonsterBookV2Info.DeckT> replace_decks = new ArrayList<MonsterBookV2Info.DeckT>(MonsterBookManager.BQS_WQ_HEIGHT);
        for(MonsterBookV2Info.DeckT deck : decks)
            replace_decks.add(deck.deepCopy(level));
        set_decks(replace_decks);
    }
    public synchronized void set_decks(ArrayList<MonsterBookV2Info.DeckT> decks){
        if (decks != null) {
            for (int i = 0, n = decks.size(); i < n; i++) {
                final var deck = decks.get(i);
                if (deck != null) deck.alignWireIndices(i);
            }
            _bit |= 0x08;
        } else {
            _bit &= ~0x08;
        }
        // Old readers/receipt callbacks may still hold the prior generation.
        // Let GC retire it instead of mutating its cards in place.
        _decks = decks;
        persistenceDirty = true;
    }
    public synchronized void add_decks(MonsterBookV2Info.DeckT deck){
        if(!has_decks()){
            _decks = new ArrayList<MonsterBookV2Info.DeckT>(MonsterBookManager.BQS_WQ_HEIGHT);
            _bit |= 0x08;
        }
        if (deck != null) deck.alignWireIndices(_decks.size());
        _decks.add(deck);
        persistenceDirty = true;
    }
    public boolean has_decks(){
        return (_bit & 0x08) == 0x08;
    }
    public long get_decks_version(){
        return _decks_version;
    }
    public synchronized UserMonsterBook set_decks_version(long val){
        if (!has_decks_version() || _decks_version != val) persistenceDirty = true;
        _bit |= 0x10;
        _decks_version = val;
        return this;
    }
    public boolean has_decks_version(){
        return (_bit & 0x10) == 0x10;
    }

    /** 자원 정리 — 서브메시지들의 dispose는 각 클래스 변환 후 재정비 */
    public synchronized void dispose(){
        if (m_PendingAchievementId != 0)
            throw new IllegalStateException("Monster book reward is pending");
        m_NeedWeeklyNotice = false;
        _progresses = null;
        _achievements = null;
        _decks = null;
        m_DirtyCriteria = null;
        m_DirtyAchievements = null;
        m_NeedClientUpdate = false;
        m_NeedCompletionSave = false;
        persistenceDirty = false;
        _bit = 0;
    }
}
