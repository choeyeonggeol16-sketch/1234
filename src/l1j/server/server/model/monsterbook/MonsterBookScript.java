package l1j.server.server.model.monsterbook;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.ArrayList;
import java.util.HashMap;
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
        // The TSV repeats thresholds on every row. Share equal tables only within
        // this load so replacing definitions cannot retain obsolete combinations.
        final var tables = new HashMap<TrophyTable, TrophyTable>();
        try (var rs = CDefinitionScript.open("mbook_information")) {
            final TrophyTable.Columns columns = rs::getInt;
            while (rs.next()) {
                final TrophyTable thresholds = TrophyTable.read(columns);
                final MonsterBookCard card = MonsterBookCard.newInstance(rs,
                        tables.computeIfAbsent(thresholds, key -> key));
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
