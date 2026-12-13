package l1j.server.server.model.character.fishing;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.shared.GameRandom;

/** Existing L1 rod policies and reward distributions. */
public final class CFishingDB {
    private CFishingDB() {}

    private static final Logger LOG = Logger.getLogger(CFishingDB.class.getName());
    private static volatile FishingExperience[][] experience = new FishingExperience[5][];

    record FishingExperience(int minLevel, int maxLevel, double baseExp, double multiplier, double ainRatio) {}

    public static synchronized boolean ReloadExperience() {
        final List<List<FishingExperience>> definitions = new ArrayList<>(experience.length);
        for (int i = 0; i < experience.length; i++) definitions.add(new ArrayList<>());
        try (var rows = CDefinitionScript.open("fishing_exp_info")) {
            while (rows.next()) {
                final int type = switch (rows.getString(1)) {
                    case "성장낚시" -> EXP_GROWN_UP;
                    case "고급성장낚시" -> EXP_HIGH_GROWN_UP;
                    case "고대은빛낚시" -> EXP_ANCIENT_SILVER;
                    case "고대금빛낚시" -> EXP_ANCIENT_GOLD;
                    default -> throw new SQLException("Unknown fishing experience type: " + rows.getString(1));
                };
                final int min = rows.getInt(2), max = rows.getInt(3);
                if (min > max) throw new SQLException("Invalid fishing experience range: " + min + "-" + max);
                appendExperience(definitions.get(type), min, max,
                        rows.getDouble(4), rows.getDouble(5), rows.getDouble(6));
            }
        } catch (SQLException failure) {
            LOG.log(Level.WARNING, "Fishing experience reload failed", failure);
            return false;
        }
        final FishingExperience[][] loaded = new FishingExperience[definitions.size()][];
        for (int i = 0; i < loaded.length; i++) loaded[i] = definitions.get(i).toArray(FishingExperience[]::new);
        experience = loaded;
        return true;
    }

    // Only consecutive equal bands can be joined without changing the first
    // matching row of an overlapping or out-of-order administrator table.
    private static void appendExperience(List<FishingExperience> rates, int min, int max,
            double base, double multiplier, double ainRatio) {
        if (!rates.isEmpty()) {
            final FishingExperience last = rates.getLast();
            if ((long) last.maxLevel() + 1 == min
                    && Double.compare(last.baseExp(), base) == 0
                    && Double.compare(last.multiplier(), multiplier) == 0
                    && Double.compare(last.ainRatio(), ainRatio) == 0) {
                min = last.minLevel();
                rates.removeLast();
            }
        }
        rates.add(new FishingExperience(min, max, base, multiplier, ainRatio));
    }

    static FishingExperience getExperience(int type, int level) {
        final FishingExperience[] rates = experience[type];
        if (rates != null) {
            for (FishingExperience rate : rates)
                if (level >= rate.minLevel() && level <= rate.maxLevel()) return rate;
        }
        return null;
    }

    public static final int FISHING_MAX_SLOTS = 164;
    static final int BAIT_ITEM_ID = 41295;

    record CFishingRodInfo(int id, int configuredTier, int fixedSeconds, boolean baitless, boolean unlimited,
            int replacement, CFishingDistributionInfo distribution, byte expType) {
        boolean growth() {
            return expType == EXP_GROWN_UP || expType == EXP_HIGH_GROWN_UP;
        }

        boolean normal() {
            return distribution == DROP_NORMAL;
        }

        boolean hasCharge(CItem rod) {
            return !requiresCharge() || rod.getChargeCount() > 0;
        }

        int rollFishingDrop() {
            if (growth() && Config.FISH_COMS) {
                final int chance = GameRandom.nextInt(1, 1001);
                final boolean grown = expType == EXP_GROWN_UP;
                final int limit = grown ? Config.Fishchance1 : Config.Fishchance;
                return selectSpecialDrop(grown, chance, limit);
            }
            return distribution.selectDrop(GameRandom.nextInt(1, 10001));
        }

        int seconds() {
            return switch (configuredTier) {
                case 1 -> Config.FISH_TIME1;
                case 2 -> Config.FISH_TIME2;
                default -> fixedSeconds;
            };
        }

        int directExp() {
            return switch (configuredTier) {
                case 1 -> Config.FISH_EXP1;
                case 2 -> Config.FISH_EXP2;
                default -> 0;
            };
        }

        boolean requiresCharge() {
            return replacement != 0 && !unlimited;
        }

        boolean showIcon() {
            return baitless;
        }
    }

    static final byte EXP_NONE = 0;
    static final byte EXP_GROWN_UP = 1;
    static final byte EXP_HIGH_GROWN_UP = 2;
    static final byte EXP_ANCIENT_SILVER = 3;
    static final byte EXP_ANCIENT_GOLD = 4;

    static final int DROP_MSG_15564 = 0;
    static final int DROP_MSG_15565 = 1;
    static final int DROP_MSG_15566 = 2;
    static final int DROP_MSG_RED = 3;
    static final int DROP_MSG_17523 = 4;
    static final int DROP_MSG_20462 = 5;
    static final int DROP_MSG_15815 = 6;
    static final int DROP_MSG_17521 = 7;
    static final int DROP_MSG_17522 = 8;
    static final int DROP_MSG_17524 = 9;
    static final int DROP_SPECIAL = 10;
    static final int DROP_FULL = -1;

    static final String[] DROP_MESSAGES = {
            "$15564",
            "$15565",
            "$15566",
            "레드 베리아나",
            "$17523",
            "$20462",
            "$15815",
            "$17521",
            "$17522",
            "$17524"
    };

    // Distribution entries are pairs of exclusive upper bound and the same
    // packed item/message value consumed by the L1 inventory receipt.
    private static final class CFishingDistributionInfo {
        private final int[] pairs;

        private CFishingDistributionInfo(int... pairs) {
            this.pairs = pairs;
        }

        int selectDrop(int chance) {
            for (int i = 0; i < pairs.length; i += 2) {
                if (chance < pairs[i]) return pairs[i + 1];
            }
            return 0;
        }
    }

    private static int reward(int item, int message) {
        return (item << 4) | message;
    }

    private static final CFishingDistributionInfo DROP_ANCIENT_SILVER = new CFishingDistributionInfo(
            6000, reward(41297, DROP_MSG_15565),
            8000, reward(41296, DROP_MSG_15564),
            8040, reward(49092, DROP_MSG_RED),
            8070, reward(41298, DROP_MSG_15566),
            8350, reward(41296, DROP_MSG_15564),
            8351, reward(41298, DROP_MSG_15566),
            8352, reward(41300, DROP_MSG_17523));

    private static final CFishingDistributionInfo DROP_ANCIENT_GOLD = new CFishingDistributionInfo(
            6000, reward(41297, DROP_MSG_15565),
            8000, reward(41296, DROP_MSG_15564),
            8020, reward(49092, DROP_MSG_RED),
            8050, reward(41298, DROP_MSG_15566),
            8350, reward(41296, DROP_MSG_15564),
            8351, reward(49092, DROP_MSG_RED),
            8352, reward(41300, DROP_MSG_17523));

    private static final CFishingDistributionInfo DROP_GROW = new CFishingDistributionInfo(
            6000, reward(41296, DROP_MSG_15564),
            8000, reward(41297, DROP_MSG_15565),
            8020, reward(41298, DROP_MSG_15566),
            10001, reward(41296, DROP_MSG_15564));

    private static final CFishingDistributionInfo DROP_HIGH_GROW = new CFishingDistributionInfo(
            6000, reward(41296, DROP_MSG_15564),
            8000, reward(41297, DROP_MSG_15565),
            8020, reward(41298, DROP_MSG_15566),
            8350, reward(49093, DROP_MSG_20462),
            8370, reward(41298, DROP_MSG_15566),
            10001, reward(41296, DROP_MSG_15564));

    private static final CFishingDistributionInfo DROP_FROG_OR_REEL_HIGH = new CFishingDistributionInfo(
            6000, reward(41296, DROP_MSG_15564),
            8000, reward(41297, DROP_MSG_15565),
            8020, reward(41298, DROP_MSG_15566),
            8350, reward(41301, DROP_MSG_15815),
            8351, reward(41299, DROP_MSG_17521),
            8352, reward(41300, DROP_MSG_17523));

    private static final CFishingDistributionInfo DROP_REEL_SILVER = new CFishingDistributionInfo(
            4000, reward(41296, DROP_MSG_15564),
            8000, reward(41297, DROP_MSG_15565),
            8040, reward(41298, DROP_MSG_15566),
            8350, reward(41301, DROP_MSG_15815),
            8352, reward(41299, DROP_MSG_17521),
            8353, reward(41303, DROP_MSG_17522));

    private static final CFishingDistributionInfo DROP_REEL_GOLD = new CFishingDistributionInfo(
            3500, reward(41297, DROP_MSG_15565),
            8000, reward(41296, DROP_MSG_15564),
            8050, reward(41298, DROP_MSG_15566),
            8350, reward(41301, DROP_MSG_15815),
            8352, reward(41300, DROP_MSG_17523),
            8354, reward(41304, DROP_MSG_17524));

    private static final CFishingDistributionInfo DROP_NORMAL = new CFishingDistributionInfo(
            4000, reward(41296, DROP_MSG_15564),
            8000, reward(41297, DROP_MSG_15565),
            8010, reward(41298, DROP_MSG_15566),
            8350, reward(41301, DROP_MSG_15815));

    private static final CFishingRodInfo[] RODS = {
        new CFishingRodInfo(9991,    0,  80, false, false, 9993,  DROP_FROG_OR_REEL_HIGH, EXP_NONE),
        new CFishingRodInfo(41293,   0, 240, false, false, 0, DROP_NORMAL, EXP_NONE),
        new CFishingRodInfo(41294,   0,  80, false, false, 41293, DROP_FROG_OR_REEL_HIGH, EXP_NONE),
        new CFishingRodInfo(41305,   0,  80, false, false, 41293, DROP_REEL_SILVER, EXP_NONE),
        new CFishingRodInfo(41306,   0,  80, false, false, 41293, DROP_REEL_GOLD, EXP_NONE),
        new CFishingRodInfo(87058,   0,  90, true,  false, 41293, DROP_ANCIENT_SILVER, EXP_ANCIENT_SILVER),
        new CFishingRodInfo(87059,   0,  90, true,  false, 41293, DROP_ANCIENT_GOLD, EXP_ANCIENT_GOLD),
        new CFishingRodInfo(600229,  1,   0, true,  false, 41293, DROP_GROW, EXP_GROWN_UP),
        new CFishingRodInfo(4100293, 2,   0, true,  false, 41293, DROP_HIGH_GROW, EXP_HIGH_GROWN_UP),
        new CFishingRodInfo(4200293, 2,   0, true,  true,  0,     DROP_HIGH_GROW, EXP_HIGH_GROWN_UP)
    };

    static CFishingRodInfo FindFishingRod(int id) {
        int first = 0, last = RODS.length - 1;
        while (first <= last) {
            int mid = (first + last) >>> 1;
            CFishingRodInfo rod = RODS[mid];
            if (id == rod.id()) return rod;
            if (rod.id() < id) first = mid + 1;
            else last = mid - 1;
        }
        return null;
    }

    public static boolean hasCharge(CItem item) {
        CFishingRodInfo spec = FindFishingRod(item.getItemId());
        return spec != null && spec.hasCharge(item);
    }

    private static int selectSpecialDrop(boolean grown, int chance, int limit) {
        return chance < limit ? reward(grown ? 667799 : 779988, DROP_SPECIAL) : 0;
    }
}
