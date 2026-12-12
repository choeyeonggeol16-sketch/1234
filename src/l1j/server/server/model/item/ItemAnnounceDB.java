package l1j.server.server.model.item;

import l1j.server.Config;
import l1j.server.server.model.item.L1TreasureBox.TYPE;
import l1j.server.server.utils.TYUtil;

/** Resolves one broadcast rule for a committed box reward. */
final class ItemAnnounceDB {
    private ItemAnnounceDB() {}

    enum Rule {
        NONE, ARMOR, SANTA, GOLD, POLYMORPH, RUNESTONE, ERZABE, SANDWORM, DEATH_KNIGHT, BOSS
    }

    private static final int[] RUNESTONE = {40222, 41148, 210125, 5559, 210130, 210131,
            210132, 3000094, 40346, 40354, 40362, 40370};
    private static final int[] ERZABE = {3000090, 3000096, 41148, 20049, 20050, 222306, 222304, 20271};
    private static final int[] SANDWORM = {3000092, 3000091, 3000095, 3000094, 210125, 5559,
            20049, 20050, 222306, 222304, 20271};
    private static final int[] DEATH_KNIGHT = {505011, 505015, 505012, 620, 625, 626,
            623, 618, 619, 616, 622, 617};

    static Rule select(int boxId, int itemId, TYPE type, boolean randomReward) {
        switch (boxId) {
            case 4100177 -> { return itemId >= 900155 && itemId <= 900163 ? Rule.ARMOR : Rule.NONE; }
            case 736 -> { return itemId == 737 ? Rule.SANTA : Rule.NONE; }
            case 4100138 -> {
                return (itemId >= 900156 && itemId <= 900163) || itemId == 4100136 || itemId == 900168
                        ? Rule.GOLD : Rule.NONE;
            }
            case 4100020 -> { return itemId >= 4100023 && itemId <= 4100032 ? Rule.POLYMORPH : Rule.NONE; }
            case 30152, 30153, 30154, 30155 -> { return contains(RUNESTONE, itemId) ? Rule.RUNESTONE : Rule.NONE; }
            case 30102 -> { return contains(ERZABE, itemId) ? Rule.ERZABE : Rule.NONE; }
            // Other sandworm drops and fixed Death Knight grants can still match the boss list.
            case 30103 -> { if (contains(SANDWORM, itemId)) return Rule.SANDWORM; }
            case 4100145 -> {
                if (randomReward) return contains(DEATH_KNIGHT, itemId) ? Rule.DEATH_KNIGHT : Rule.NONE;
            }
        }
        if (!randomReward && type == TYPE.RANDOM_SPECIFIC) return Rule.NONE;
        int[] boxes = BOSS_BOXES.read(Config.BossAreaDropBossIds3);
        int[] rewards = BOSS_REWARDS.read(Config.BossAreaDropBossIds2);
        return contains(boxes, boxId) && contains(rewards, itemId) ? Rule.BOSS : Rule.NONE;
    }

    private static boolean contains(int[] ids, int id) {
        for (int value : ids) if (value == id) return true;
        return false;
    }

    private static final ConfiguredIds BOSS_BOXES = new ConfiguredIds();
    private static final ConfiguredIds BOSS_REWARDS = new ConfiguredIds();

    /** Keep only the latest parsed value of each setting. A failed parse never publishes a result. */
    private static final class ConfiguredIds {
        private record Parsed(String source, int[] ids) {}
        private volatile Parsed current;

        int[] read(String source) {
            Parsed parsed = current;
            if (parsed != null && parsed.source().equals(source)) return parsed.ids();
            int[] ids = TYUtil.GetIntTokenizeIntArray(source);
            current = new Parsed(source, ids);
            return ids;
        }
    }
}
