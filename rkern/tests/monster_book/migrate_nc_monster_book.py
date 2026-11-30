from pathlib import Path
import re, subprocess, json
root=Path("rkern/src/l1j/server/server")
old=root/"model/BookQuest"
new=root/"model/monsterbook"
mapping={
"BQSInformation":"MonsterBookCard",
"BQSInformationLoader":"MonsterBookScript",
"BQSCharacterCriteriaProgress":"UserCard",
"BQSCharacterData":"UserMonsterBook",
"BQSCharacterDataLoader":"UserMonsterBookDB",
"BQSLoadManager":"MonsterBookManager",
"BQSRewardsLoader":"MonsterBookRewardDB",
"BQSWQInformation":"WeeklyMonsterBookInfo",
"BQSWQInformationLoader":"WeeklyMonsterBookInfoDB",
"BQSWQDecksLoader":"WeeklyMonsterBookDeckDB",
"BQSWQRewardsLoader":"WeeklyMonsterBookRewardDB",
"BQSWQUpdator":"WeeklyMonsterBookTimer",
"BQSAbstractReward":"MonsterBookReward",
"BQSExpReward":"MonsterBookExpReward",
"BQSItemReward":"MonsterBookItemReward",
}
assert old.is_dir() and not new.exists()
files=sorted(old.rglob("*.java"))
assert {p.stem for p in files}==set(mapping)|{"WeeklyMonsterBookRewards"}, [p.stem for p in files]
new.mkdir()
names=dict(mapping, getBqs="GetMonsterBook",setBqs="SetMonsterBook",_bqsData="m_MonsterBook",
           storeCharacterBqs="UpdateMonsterBookToDB",loadCharacterBqs="LoadMonsterBook",
           getInformationsFromNpcId="GetCardsByNpcId")
pattern=re.compile(r"\b("+"|".join(sorted(names,key=len,reverse=True))+r")\b")
def rename(s):
    s=re.sub(r"l1j\.server\.server\.model\.BookQuest(?:\.(?:Loader|Reward|UserSide))?",
             "l1j.server.server.model.monsterbook",s)
    s=pattern.sub(lambda m:names[m.group(0)],s)
    s=re.sub(r"(MonsterBookScript\s*\.\s*getInstance\s*\(\s*\)\s*\.\s*)getInformation\b",r"\1GetCard",s)
    if re.search(r"\bMonsterBookScript\s+loader\b",s):
        s=re.sub(r"(\bloader\s*\.\s*)getInformation\b",r"\1GetCard",s)
    return s
modified=[]
for p in sorted(Path("rkern/src").rglob("*.java"))+sorted(Path("rkern/tests").rglob("*.java")):
    s=p.read_bytes().decode("utf-8")
    n=rename(s)
    if p.is_relative_to(old):
        target=new/(mapping.get(p.stem,p.stem)+".java")
        target.write_bytes(n.encode("utf-8"))
        p.unlink()
        modified.append(str(target))
    elif s!=n:
        p.write_bytes(n.encode("utf-8"));modified.append(str(p))
for p in sorted(old.rglob("*"),reverse=True):
    if p.is_dir():p.rmdir()
old.rmdir()
def edit(path, fn):
    s=path.read_text(encoding="utf-8");n=fn(s)
    assert n!=s, path
    path.write_text(n,encoding="utf-8")
def one(s,a,b):
    assert s.count(a)==1, (a[:140],s.count(a))
    return s.replace(a,b,1)
def section(s,a,b,repl):
    start=s.index(a);end=s.index(b,start+len(a))
    return s[:start]+repl+s[end:]
# Immutable, fully loaded card-generation index. No old map clearing during reload.
(new/"MonsterBookScript.java").write_text('''package l1j.server.server.model.monsterbook;

import java.util.ArrayList;
import java.util.List;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.shared.GameRandom;

/** MonsterBook::Script adapted to L1's one-to-many NPC/criteria mapping. */
public final class MonsterBookScript {
    private static volatile MonsterBookScript instance;

    public static MonsterBookScript getInstance() {
        MonsterBookScript value = instance;
        if (value != null) return value;
        synchronized (MonsterBookScript.class) {
            if (instance == null) instance = new MonsterBookScript();
            return instance;
        }
    }

    public static synchronized void reload() {
        instance = new MonsterBookScript();
    }

    public static synchronized void release() {
        instance = null;
    }

    private final TIntObjectHashMap<MonsterBookCard> cards = new TIntObjectHashMap<>();
    private final TIntObjectHashMap<List<MonsterBookCard>> byNpc = new TIntObjectHashMap<>();
    private final TIntObjectHashMap<List<MonsterBookCard>> byDifficulty = new TIntObjectHashMap<>(3);

    private MonsterBookScript() {
        final TIntObjectHashMap<ArrayList<MonsterBookCard>> npcRows = new TIntObjectHashMap<>();
        final TIntObjectHashMap<ArrayList<MonsterBookCard>> weekRows = new TIntObjectHashMap<>(3);
        try (var connection = DatabaseFactory.getInstance().getConnection();
             var statement = connection.prepareStatement("select * from tb_mbook_information");
             var rs = statement.executeQuery()) {
            while (rs.next()) {
                final MonsterBookCard card = MonsterBookCard.newInstance(rs);
                cards.put(card.getCriteriaId(), card);
                add(npcRows, card.getNpcId(), card);
                final int difficulty = card.getWeekDifficulty();
                if (difficulty >= 0 && difficulty < 3) add(weekRows, difficulty, card);
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(MonsterBookScript.class, "LoadScript", failure);
            throw new IllegalStateException("Monster book card load failed; previous generation retained", failure);
        }
        for (int id : npcRows.keys()) byNpc.put(id, List.copyOf(npcRows.get(id)));
        for (int id : weekRows.keys()) byDifficulty.put(id, List.copyOf(weekRows.get(id)));
        mappedNpcInformation();
    }

    private static void add(TIntObjectHashMap<ArrayList<MonsterBookCard>> map, int id, MonsterBookCard card) {
        ArrayList<MonsterBookCard> values = map.get(id);
        if (values == null) {
            values = new ArrayList<>(2);
            map.put(id, values);
        }
        values.add(card);
    }

    public void mappedNpcInformation() {
        for (MonsterBookCard card : cards.valueCollection()) {
            if (CObjectDB.GetNPC(card.getNpcId()) == null)
                System.out.println("[도감] NPC template missing: criteria=" + card.getCriteriaId()
                        + ", npc=" + card.getNpcId());
        }
    }

    public MonsterBookCard GetCard(int criteriaId) {
        return cards.get(criteriaId);
    }

    public List<MonsterBookCard> GetCardsByNpcId(int npcId) {
        final List<MonsterBookCard> result = byNpc.get(npcId);
        return result == null ? List.of() : result;
    }

    public ArrayList<MonsterBookCard> createWeeks(int difficulty) {
        final List<MonsterBookCard> result = byDifficulty.get(difficulty);
        return result == null ? new ArrayList<>(0) : new ArrayList<>(result);
    }

    public ArrayList<MonsterBookCard> createShuffleWeeks(int difficulty) {
        final ArrayList<MonsterBookCard> result = createWeeks(difficulty);
        GameRandom.shuffle(result);
        return result;
    }
}
''',encoding="utf-8")
# Main per-user book: immediate authoritative progress, coalesced ordinary
# progress packets, immediate completions, retryable snapshot admission.
def userbook(s):
    s=one(s,"import gnu.trove.map.hash.TIntObjectHashMap;",
        "import gnu.trove.map.hash.TIntObjectHashMap;\nimport gnu.trove.set.hash.TIntHashSet;")
    s=one(s,"    private BQSCharacterData(){}", "    private BQSCharacterData(){}") if False else s
    s=one(s,"    private UserMonsterBook(){}","""    // Only touched cards are admitted. The existing user heartbeat drains
    // absolute client quantities; no per-kill callback, queue or worker.
    private transient TIntHashSet m_DirtyCriteria;
    private transient TIntHashSet m_DirtyAchievements;
    private transient volatile boolean m_NeedClientUpdate;
    private transient volatile boolean m_NeedCompletionSave;

    private UserMonsterBook(){}""")
    s=section(s,"    public void onUpdate(MonsterBookCard bqsInfo){","    /**  주간퀘 카드 매칭 보정",'''    /** L1 keeps reward eligibility authoritative immediately; ordinary
     * progress notifications are merged on the existing User timer. */
    public synchronized void IncrementMonsterCardKillCount(L1PcInstance pc, int npcId) {
        if (!Owns(pc)) return;
        final var cards = MonsterBookScript.getInstance().GetCardsByNpcId(npcId);
        boolean completed = false;
        for (int i = 0, size = cards.size(); i < size; i++)
            completed |= ApplyCardKill(pc, cards.get(i));
        if (completed) MergeMonsterBook(pc);
    }

    /** GM progression uses the same checked mutation and completion path. */
    public synchronized void IncrementMonsterCardKillCount(L1PcInstance pc, MonsterBookCard card) {
        if (!Owns(pc) || card == null) return;
        if (ApplyCardKill(pc, card)) MergeMonsterBook(pc);
    }

    private boolean Owns(L1PcInstance pc) {
        return pc != null && !pc.isLogoutStarted() && pc.GetMonsterBook() == this
                && has_object_id() && _object_id == pc.getId();
    }

    private boolean ApplyCardKill(L1PcInstance pc, MonsterBookCard card) {
        final boolean complete = AccumulateCard(card);
        return onDeck(pc, card) || complete;
    }

    private boolean onDeck(L1PcInstance pc, MonsterBookCard card) {
        final int difficulty = card.getWeekDifficulty();
        if (difficulty < 0 || difficulty > 2) return false;
        final MonsterBookV2Info.DeckT deck = get_deck(difficulty);
        if (deck == null) return false;
        int criteriaId = card.getCriteriaId();
        if (deck.findCard(criteriaId) == null) criteriaId = remapForDeck(criteriaId);
        if (!deck.onUpdateIsComplete(pc, criteriaId)) return false;
        deck.set_state(eMonsterBookV2DeckState.DS_COMPLETED);
        m_NeedCompletionSave = true;
        SC_MONSTER_BOOK_V2_UPDATE_STATE_NOTI.send(pc, deck);
        return true;
    }

''')
    s=section(s,"    private void onProgress(MonsterBookCard bqsInfo) {","    /** Remove both indexes",'''    /** Mutation is separate from network/DB dispatch and is shared by all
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
        if (level < 0 || level >= 3 || progress.get_progress() == null) return false;
        final long before = progress.getCurrentQuantity();
        final boolean complete = progress.onUpdateIsComplete(card);
        if (progress.getCurrentQuantity() == before) return false;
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
        if (!m_NeedClientUpdate && !m_NeedCompletionSave) return;
        synchronized (this) {
            if (!Owns(pc)) return;
            if (m_NeedCompletionSave) {
                try {
                    UserMonsterBookDB.UpdateMonsterBookToDB(this, false);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Monster book snapshot admission failed: " + _object_id, failure);
                    return;
                }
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

    /** Called only after the existing ordered CacheD snapshot is admitted. */
    public synchronized void MarkSnapshotAdmitted() {
        m_NeedCompletionSave = false;
    }

''')
    s=one(s,"        _progresses = null;\n        _achievements = null;\n        return ids;","""        _progresses = null;
        _achievements = null;
        if (m_DirtyCriteria != null) m_DirtyCriteria.clear();
        if (m_DirtyAchievements != null) m_DirtyAchievements.clear();
        m_NeedClientUpdate = false;
        m_NeedCompletionSave = true;
        return ids;""")
    s=one(s,"    public UserMonsterBook realloc_decks(L1PcInstance pc){","    public synchronized UserMonsterBook realloc_decks(L1PcInstance pc){")
    s=one(s,"        if(!has_decks_version() || Math.abs(MonsterBookManager.BQS_UPDATE_CALENDAR.getTimeInMillis() - get_decks_version()) > 1000L){","""        final var calendar = MonsterBookManager.BQS_UPDATE_CALENDAR;
        if (calendar == null || !has_object_id()) return this;
        if(!has_decks_version() || Math.abs(calendar.getTimeInMillis() - get_decks_version()) > 1000L){""")
    s=one(s,"set_decks_version(MonsterBookManager.BQS_UPDATE_CALENDAR.getTimeInMillis());","set_decks_version(calendar.getTimeInMillis());")
    s=section(s,"    public synchronized void set_decks(ArrayList<MonsterBookV2Info.DeckT> decks){","    public synchronized void add_decks",'''    public synchronized void set_decks(ArrayList<MonsterBookV2Info.DeckT> decks){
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
    }
''')
    s=section(s,"    public synchronized void dispose(){","\n}",'''    public synchronized void dispose(){
        _progresses = null;
        _achievements = null;
        _decks = null;
        m_DirtyCriteria = null;
        m_DirtyAchievements = null;
        m_NeedClientUpdate = false;
        m_NeedCompletionSave = false;
        _bit = 0;
    }''')
    s=s.replace("import l1j.server.server.model.CWorld;\n","")
    return s
edit(new/"UserMonsterBook.java",userbook)
def usercard(s):
    return one(s,"        long thisAchievementQuantity = bqsInfo.getBookStep(_current_ahcievement_level);",
        """        if (bqsInfo == null || _progress == null || _current_ahcievement_level < 0
                || _current_ahcievement_level >= 3) return false;
        long thisAchievementQuantity = bqsInfo.getBookStep(_current_ahcievement_level);""")
edit(new/"UserCard.java",usercard)
def db(s):
    s=one(s,"                CacheD.getInstance().submitDbJobOrdered(characterId, () -> saveSnapshot(characterId, bytes));",
        """                CacheD.getInstance().submitDbJobOrdered(characterId, () -> saveSnapshot(characterId, bytes));
                bqs.MarkSnapshotAdmitted();""")
    return s
edit(new/"UserMonsterBookDB.java",db)
def pc(s):
    return one(s,"private UserMonsterBook m_MonsterBook;","private volatile UserMonsterBook m_MonsterBook;")
edit(root/"model/Instance/L1PcInstance.java",pc)
def monster(s):
    a=s.index("if (!pc.noPlayerCK && MonsterBookManager.BQS_IS_ONUPDATE_BOOKS)")
    b=s.index("\n\t\t\t\t\tif (getNpcTemplate().get_npcId() == 7320012)",a)
    s=s[:a]+'''if (!pc.noPlayerCK && MonsterBookManager.BQS_IS_ONUPDATE_BOOKS) {
                        final UserMonsterBook book = pc.GetMonsterBook();
                        if (book != null) {
                            try {
                                book.IncrementMonsterCardKillCount(pc, getNpcId());
                            } catch (RuntimeException failure) {
                                // A failed side reward must not strand the NPC at zero HP.
                                DEATH_DROP_LOG.log(java.util.logging.Level.WARNING,
                                        "Monster book kill update failed: " + getNpcId(), failure);
                            }
                        }
                    }
'''+s[b:]
    s=s.replace("import l1j.server.server.model.monsterbook.MonsterBookCard;\n","")
    s=s.replace("import l1j.server.server.model.monsterbook.MonsterBookScript;\n","")
    return s
edit(root/"model/Instance/L1MonsterInstance.java",monster)
def manager(s):
    s=one(s,"public static boolean BQS_IS_ONUPDATE_BOOKS;","public static volatile boolean BQS_IS_ONUPDATE_BOOKS;")
    s=one(s,"public static Calendar BQS_UPDATE_CALENDAR;","public static volatile Calendar BQS_UPDATE_CALENDAR;")
    s=one(s,"bqs.onUpdate(bqsInfo);","bqs.IncrementMonsterCardKillCount(pc, bqsInfo);")
    s=one(s,"        Calendar oldCal = BQS_UPDATE_CALENDAR;\n","")
    s=one(s,"        if(oldCal != null){\n            oldCal.clear();\n            oldCal = null;\n        }\n","")
    return s
edit(new/"MonsterBookManager.java",manager)
def wheel(s):
    return one(s,"\t\t\t\t\trewardTamIfDue(pc);\n",'''\t\t\t\t\trewardTamIfDue(pc);
                    final var monsterBook = pc.GetMonsterBook();
                    if (monsterBook != null) {
                        try {
                            monsterBook.MergeMonsterBook(pc);
                        } catch (RuntimeException failure) {
                            LOGGER.log(Level.WARNING, "Monster book merge failed: " + pc.getId(), failure);
                        }
                    }
''')
edit(root/"model/network/thread/CIOThreadCallback.java",wheel)
def deck(s):
    s=one(s,"private static WeeklyMonsterBookDeckDB _instance;","private static volatile WeeklyMonsterBookDeckDB _instance;")
    s=one(s,"public static WeeklyMonsterBookDeckDB getInstance(){","public static synchronized WeeklyMonsterBookDeckDB getInstance(){")
    s=section(s,"\tpublic static void reload(){","\tpublic static void truncate(){",'''    public static synchronized void reload(){
        _instance = new WeeklyMonsterBookDeckDB();
    }

    public static synchronized void release(){
        _instance = null;
    }

''')
    s=one(s,"private ArrayList<MonsterBookV2Info.DeckT> _decks;","private volatile ArrayList<MonsterBookV2Info.DeckT> _decks;")
    s=section(s,"\tpublic void updateDecks(){","\tpublic int notifyUpdated(){",'''    public synchronized void updateDecks(){
        _decks = createDecks();
        storeDecks();
        // Published deck templates remain readable during login/weekly rollover.
        notifyUpdated();
    }

''')
    return s
edit(new/"WeeklyMonsterBookDeckDB.java",deck)
def wire(s):
    s=one(s,"        public CardT findCard(int criteria_id){\n            for(CardT card : _cards){",
        "        public CardT findCard(int criteria_id){\n            if (_cards == null) return null;\n            for(CardT card : _cards){")
    s=one(s,"            if(!_state.equals(eMonsterBookV2DeckState.DS_IN_PROGRESS))",
        "            if(_state != eMonsterBookV2DeckState.DS_IN_PROGRESS || _cards == null || _cards.isEmpty())")
    s=one(s,"            public static CardT newInstance(MonsterBookCard bqs, int index){\n                CardT card = CardT.newInstance();",
        "            public static CardT newInstance(MonsterBookCard bqs, int index){\n                if (bqs == null) return nullInstance(index);\n                CardT card = CardT.newInstance();")
    return s
edit(root/"packets/Protocol/MainServer/Proto/MonsterBook/MonsterBookV2Info.java",wire)
# All callers, including tests, are rewritten. No removed class or method left.
legacy=re.compile(r"\b(?:BookQuest|"+"|".join(mapping)+r"|getBqs|setBqs|storeCharacterBqs|loadCharacterBqs|getInformationsFromNpcId|getInformationFromNpcId)\b")
remaining=[]
for p in Path("rkern/src").rglob("*.java"):
    if legacy.search(p.read_text(encoding="utf-8")):remaining.append(str(p))
assert not remaining,remaining
print("Migrated MonsterBook Java files:",len(modified))
print("\n".join(modified))
