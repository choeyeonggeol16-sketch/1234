package l1j.server.server.appcenter;

import static l1j.server.server.appcenter.AppCenterMarketIndex.MAX_ROWS;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.server.appcenter.AppCenterService.Market;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;

/**
 * Merchant and product indexes for a single published market. AppCenterMarketIndex
 * guards both with its publication lock. Rows contain values only, never live players.
 */
final class CPrivateStoreMarket {
    record Shop(int objectId, long identity, boolean sanitizedSeller, List<Market> rows) {}

    static final Comparator<Market> DISPLAY_ORDER = Comparator
            .comparing((Market row) -> row.name)
            .thenComparingLong(row -> row.low)
            .thenComparing(row -> row.seller);
    static final Comparator<Market> QUERY_ORDER = DISPLAY_ORDER
            .thenComparingInt(row -> row.ownerId == 0 ? 1 : 0)
            .thenComparingInt(row -> row.ownerId)
            .thenComparingInt(row -> row.order);

    private final Int2ObjectOpenHashMap<Shop> shops = new Int2ObjectOpenHashMap<>();
    // RKern searches by visible name. Owner and row number in QUERY_ORDER retain
    // distinct offers, including duplicate slots and different IDs with the same name.
    private final TreeMap<String, NavigableSet<Market>> byName = new TreeMap<>();
    private int playerRows;
    private int sanitizedSellers;

    int rowCount() { return playerRows; }

    boolean needsDirectoryOrder() { return playerRows >= MAX_ROWS || sanitizedSellers != 0; }

    void replace(Shop update) {
        Shop previous = shops.remove(update.objectId());
        if (previous != null) {
            playerRows -= previous.rows().size();
            if (previous.sanitizedSeller()) sanitizedSellers--;
            for (int i = 0; i < previous.rows().size(); i++) {
                Market old = previous.rows().get(i);
                if (i < update.rows().size() && old.sameOffer(update.rows().get(i))) {
                    update.rows().set(i, old);
                } else {
                    remove(old);
                }
            }
        }
        if (update.rows().isEmpty()) return;
        shops.put(update.objectId(), update);
        playerRows += update.rows().size();
        if (update.sanitizedSeller()) sanitizedSellers++;
        for (int i = 0; i < update.rows().size(); i++) {
            Market row = update.rows().get(i);
            if (previous == null || i >= previous.rows().size() || previous.rows().get(i) != row) {
                byName.computeIfAbsent(row.name, key -> new TreeSet<>(QUERY_ORDER)).add(row);
            }
        }
    }

    private void remove(Market row) {
        NavigableSet<Market> offers = byName.get(row.name);
        offers.remove(row);
        if (offers.isEmpty()) byName.remove(row.name);
    }

    /** Each label is checked once. A later label cannot displace an earlier result. */
    List<Market> query(String term, String compact, String type, int limit) {
        List<Market> result = new ArrayList<>(Math.min(limit, playerRows));
        for (NavigableSet<Market> offers : byName.values()) {
            if (!matches(offers.first(), term, compact)) continue;
            for (Market row : offers) {
                if (!acceptsType(row, type)) continue;
                result.add(row);
                if (result.size() == limit) return result;
            }
        }
        return result;
    }

    /** Preserve the existing online-directory order for cap selection and sanitized name ties. */
    List<Market> playersInLegacyOrder(CWorld world) {
        List<Market> rows = new ArrayList<>(Math.min(playerRows, MAX_ROWS));
        for (L1PcInstance player : world.getAllPlayers()) {
            Shop shop = shops.get(player.getId());
            if (shop == null || shop.identity() != world.smartIdOf(player)) continue;
            for (Market row : shop.rows()) {
                rows.add(row);
                if (rows.size() == MAX_ROWS) return rows;
            }
        }
        return rows;
    }

    static boolean matches(Market row, String term, String compact) {
        return row.folded.contains(term) || row.compact.contains(compact);
    }

    static boolean acceptsType(Market row, String type) {
        return type == null || type.isEmpty() || (row.type == 0 ? type.equals("0") : type.equals("1"));
    }
}
