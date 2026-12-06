package l1j.server.server.model.character.fishing;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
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
        try (var con = DatabaseFactory.getInstance().getConnection();
                var statement = con.prepareStatement("SELECT fishing_type,level_min,level_max,default_exp,"
                        + "addition_exp,ain_ration FROM fishing_exp_info ORDER BY fishing_type,level_min,level_max");
                var rows = statement.executeQuery()) {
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
                definitions.get(type).add(new FishingExperience(min, max,
                        rows.getDouble(4), rows.getDouble(5), rows.getDouble(6)));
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

    record RodSpec(int id, int configuredTier, int fixedSeconds, boolean baitless, boolean unlimited,
            int replacement, int mode, byte expType) {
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
    static final int MODE_NORMAL = 7;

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

    static final int[] DROP_ANCIENT_SILVER = {
            6000, 41297, DROP_MSG_15565,
            8000, 41296, DROP_MSG_15564,
            8040, 49092, DROP_MSG_RED,
            8070, 41298, DROP_MSG_15566,
            8350, 41296, DROP_MSG_15564,
            8351, 41298, DROP_MSG_15566,
            8352, 41300, DROP_MSG_17523
    };

    static final int[] DROP_ANCIENT_GOLD = {
            6000, 41297, DROP_MSG_15565,
            8000, 41296, DROP_MSG_15564,
            8020, 49092, DROP_MSG_RED,
            8050, 41298, DROP_MSG_15566,
            8350, 41296, DROP_MSG_15564,
            8351, 49092, DROP_MSG_RED,
            8352, 41300, DROP_MSG_17523
    };

    static final int[] DROP_GROW = {
            6000, 41296, DROP_MSG_15564,
            8000, 41297, DROP_MSG_15565,
            8020, 41298, DROP_MSG_15566,
            10001, 41296, DROP_MSG_15564
    };

    static final int[] DROP_HIGH_GROW = {
            6000, 41296, DROP_MSG_15564,
            8000, 41297, DROP_MSG_15565,
            8020, 41298, DROP_MSG_15566,
            8350, 49093, DROP_MSG_20462,
            8370, 41298, DROP_MSG_15566,
            10001, 41296, DROP_MSG_15564
    };

    static final int[] DROP_FROG_OR_REEL_HIGH = {
            6000, 41296, DROP_MSG_15564,
            8000, 41297, DROP_MSG_15565,
            8020, 41298, DROP_MSG_15566,
            8350, 41301, DROP_MSG_15815,
            8351, 41299, DROP_MSG_17521,
            8352, 41300, DROP_MSG_17523
    };

    static final int[] DROP_REEL_SILVER = {
            4000, 41296, DROP_MSG_15564,
            8000, 41297, DROP_MSG_15565,
            8040, 41298, DROP_MSG_15566,
            8350, 41301, DROP_MSG_15815,
            8352, 41299, DROP_MSG_17521,
            8353, 41303, DROP_MSG_17522
    };

    static final int[] DROP_REEL_GOLD = {
            3500, 41297, DROP_MSG_15565,
            8000, 41296, DROP_MSG_15564,
            8050, 41298, DROP_MSG_15566,
            8350, 41301, DROP_MSG_15815,
            8352, 41300, DROP_MSG_17523,
            8354, 41304, DROP_MSG_17524
    };

    static final int[] DROP_NORMAL = {
            4000, 41296, DROP_MSG_15564,
            8000, 41297, DROP_MSG_15565,
            8010, 41298, DROP_MSG_15566,
            8350, 41301, DROP_MSG_15815
    };

    private static final RodSpec[] RODS = {
        new RodSpec(9991,    0,  80, false, false, 9993,  4, EXP_NONE),
        new RodSpec(41293,   0, 240, false, false, 0, MODE_NORMAL, EXP_NONE),
        new RodSpec(41294,   0,  80, false, false, 41293, 1, EXP_NONE),
        new RodSpec(41305,   0,  80, false, false, 41293, 2, EXP_NONE),
        new RodSpec(41306,   0,  80, false, false, 41293, 3, EXP_NONE),
        new RodSpec(87058,   0,  90, true,  false, 41293, 5, EXP_ANCIENT_SILVER),
        new RodSpec(87059,   0,  90, true,  false, 41293, 6, EXP_ANCIENT_GOLD),
        new RodSpec(600229,  1,   0, true,  false, 41293, 0, EXP_GROWN_UP),
        new RodSpec(4100293, 2,   0, true,  false, 41293, 0, EXP_HIGH_GROWN_UP),
        new RodSpec(4200293, 2,   0, true,  true,  0,     0, EXP_HIGH_GROWN_UP)
    };

    static RodSpec getRod(int id) {
        int first = 0, last = RODS.length - 1;
        while (first <= last) {
            int mid = (first + last) >>> 1;
            RodSpec rod = RODS[mid];
            if (id == rod.id()) return rod;
            if (rod.id() < id) first = mid + 1;
            else last = mid - 1;
        }
        return null;
    }

    public static boolean hasCharge(L1ItemInstance item) {
        RodSpec spec = getRod(item.getItemId());
        return spec != null && (!spec.requiresCharge() || item.getChargeCount() > 0);
    }

    /** Packed reward: item ID in upper bits, existing message index in low four. */
    private static int selectDrop(final int[] table, final int chance) {
        for (int i = 0; i < table.length; i += 3) {
            if (chance < table[i]) return (table[i + 1] << 4) | table[i + 2];
        }
        return 0;
    }

    private static int selectSpecialDrop(boolean grown, int chance, int limit) {
        return chance < limit ? ((grown ? 667799 : 779988) << 4) | DROP_SPECIAL : 0;
    }

    static int rollFishingDrop(int mode, byte expType) {
        if (mode == 0 && Config.FISH_COMS) {
            final int chance = GameRandom.nextInt(1, 1001);
            final boolean grown = expType == EXP_GROWN_UP;
            final int limit = grown ? Config.Fishchance1 : Config.Fishchance;
            return selectSpecialDrop(grown, chance, limit);
        }
        return selectDrop(fishingRewardTable(mode, expType), GameRandom.nextInt(1, 10001));
    }

    private static int[] fishingRewardTable(int mode, byte expType) {
        return switch (mode) {
            case 0 -> expType == EXP_GROWN_UP ? DROP_GROW : DROP_HIGH_GROW;
            case 1, 4 -> DROP_FROG_OR_REEL_HIGH;
            case 2 -> DROP_REEL_SILVER;
            case 3 -> DROP_REEL_GOLD;
            case 5 -> DROP_ANCIENT_SILVER;
            case 6 -> DROP_ANCIENT_GOLD;
            case MODE_NORMAL -> DROP_NORMAL;
            default -> throw new IllegalArgumentException("Invalid fishing reward mode: " + mode);
        };
    }

}
