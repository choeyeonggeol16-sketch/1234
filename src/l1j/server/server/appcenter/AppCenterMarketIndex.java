package l1j.server.server.appcenter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.server.appcenter.AppCenterService.Market;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;

/** Player shops are captured after game-side publication, on the AppCenter snapshot timer. */
final class AppCenterMarketIndex {
    static final int MAP_ID = AreaBasedRule.MARKET_MAP_ID;
    static final int MAX_ROWS = 30_000;

    private static final Comparator<Market> DISPLAY_ORDER = Comparator
            .comparing((Market row) -> row.name)
            .thenComparingLong(row -> row.low)
            .thenComparing(row -> row.seller);
    private static final Comparator<Market> QUERY_ORDER = DISPLAY_ORDER
            .thenComparingInt(row -> row.ownerId == 0 ? 1 : 0)
            .thenComparingInt(row -> row.ownerId)
            .thenComparingInt(row -> row.order);
    private static final Comparator<Market> REVERSE_QUERY_ORDER = QUERY_ORDER.reversed();

    private record Product(int itemId, String name) {}
    private record Shop(int objectId, long identity, boolean sanitizedSeller, List<Market> rows) {}

    private static final class Offers {
        final String folded;
        final String withoutSpaces;
        final Set<Market> rows = new HashSet<>();

        Offers(String name) {
            folded = name.toLowerCase(Locale.ROOT);
            withoutSpaces = folded.replace(" ", "");
        }

        boolean matches(String term, String compact) {
            return folded.contains(term) || withoutSpaces.contains(compact);
        }
    }

    private final Set<Integer> dirty = ConcurrentHashMap.newKeySet();
    private final Int2ObjectOpenHashMap<Shop> shops = new Int2ObjectOpenHashMap<>();
    private final Map<Product, Offers> products = new HashMap<>();
    private List<Market> npcRows = List.of();
    private List<Market> cappedOrSanitizedPlayers;
    private int playerRows;
    private int sanitizedSellers;
    private boolean seeded;

    void mark(int objectId) {
        if (objectId > 0) dirty.add(objectId);
    }

    void refresh(CWorld world, List<Market> npcOffers) {
        if (!seeded) {
            for (L1PcInstance player : world.getOnlinePlayersOnMap(MAP_ID)) {
                if (player.isPrivateShop()) mark(player.getId());
            }
            seeded = true;
        }

        ArrayList<Shop> changes = null;
        for (int id : dirty) {
            // A new notification while a capture is in flight stays pending.
            if (!dirty.remove(id)) continue;
            if (changes == null) changes = new ArrayList<>();
            try {
                changes.add(capture(world, id));
            } catch (RuntimeException failure) {
                mark(id);
                for (Shop captured : changes) mark(captured.objectId());
                throw failure;
            }
        }
        publish(world, changes, npcOffers);
    }

    private static Shop capture(CWorld world, int id) {
        if (world.findObject(id) instanceof L1PcInstance player && player.getMapId() == MAP_ID) {
            final var state = player.privateStoreState();
            final String name = player.getName();
            if (state.open() && !state.displayOnly() && name != null && world.getPlayer(name) == player) {
                final long identity = world.smartIdOf(player);
                final int mapRevision = player.terrainPublicationRevision();
                final int x = player.getX();
                final int y = player.getY();
                final String seller = AppCenterService.validText(name, 32);
                if (!seller.isEmpty()) {
                    final List<Market> rows = new ArrayList<>();
                    append(rows, state.sellings(), id, seller, x, y, 0);
                    append(rows, state.purchasings(), id, seller, x, y, 1);
                    if (identity != 0 && world.smartIdOf(player) == identity && player.privateStoreState() == state
                            && player.getMapId() == MAP_ID && player.terrainPublicationRevision() == mapRevision
                            && player.getX() == x && player.getY() == y && name.equals(player.getName())
                            && world.getPlayer(name) == player) {
                        return new Shop(id, identity, !seller.equals(name), rows);
                    }
                }
            }
        }
        return new Shop(id, 0, false, List.of());
    }

    private static void append(List<Market> rows, List<DynamicShopItem> listings, int ownerId,
            String seller, int x, int y, int type) {
        if (listings == null) return;
        synchronized (listings) {
            int count = Math.min(listings.size(), 7);
            for (int i = 0; i < count; i++) {
                DynamicShopItem item = listings.get(i);
                if (item == null || item.price <= 0 || item.count <= 0) continue;
                String label = AppCenterService.validText(item.name, 80);
                if (!label.isEmpty()) {
                    rows.add(new Market(label, seller, item.enchant, type, item.invId, item.price,
                            item.count, x, y, item.itemId, ownerId, rows.size()));
                }
            }
        }
    }

    private synchronized void publish(CWorld world, List<Shop> changes, List<Market> npcOffers) {
        if (changes != null) {
            for (Shop update : changes) replace(update);
        }
        if (playerRows >= MAX_ROWS || sanitizedSellers != 0) {
            if (changes != null || cappedOrSanitizedPlayers == null) {
                cappedOrSanitizedPlayers = playersInLegacyOrder(world);
                cappedOrSanitizedPlayers.sort(DISPLAY_ORDER);
            }
        } else {
            cappedOrSanitizedPlayers = null;
        }
        int players = cappedOrSanitizedPlayers == null ? playerRows : cappedOrSanitizedPlayers.size();
        final List<Market> selectedNpcRows = npcOffers.subList(0, Math.min(npcOffers.size(), MAX_ROWS - players));
        if (cappedOrSanitizedPlayers == null || selectedNpcRows.isEmpty()) {
            npcRows = List.copyOf(selectedNpcRows);
        } else {
            final List<Market> orderedNpcRows = new ArrayList<>(selectedNpcRows);
            orderedNpcRows.sort(DISPLAY_ORDER);
            npcRows = orderedNpcRows;
        }
    }

    private void replace(Shop update) {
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
                Product key = new Product(row.itemId, row.name);
                products.computeIfAbsent(key, product -> new Offers(product.name())).rows.add(row);
            }
        }
    }

    private void remove(Market row) {
        Product key = new Product(row.itemId, row.name);
        Offers offers = products.get(key);
        offers.rows.remove(row);
        if (offers.rows.isEmpty()) products.remove(key);
    }

    /** Preserve the existing online-directory order for cap selection and sanitized name ties. */
    private List<Market> playersInLegacyOrder(CWorld world) {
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

    synchronized List<Market> find(String term, String type, int limit) {
        final String compact = term.replace(" ", "");
        if (cappedOrSanitizedPlayers != null) {
            // Stable sorting preserves encounter order for identical public keys.
            List<Market> matches = new ArrayList<>(limit);
            collectMatching(matches, cappedOrSanitizedPlayers, term, compact, type, limit);
            collectMatching(matches, npcRows, term, compact, type, matches.size() + limit);
            matches.sort(DISPLAY_ORDER);
            return matches.subList(0, Math.min(limit, matches.size()));
        }
        final PriorityQueue<Market> first = new PriorityQueue<>(limit, REVERSE_QUERY_ORDER);
        for (Offers group : products.values()) {
            if (group.matches(term, compact)) {
                for (Market row : group.rows) addMatch(first, row, type, limit);
            }
        }
        for (Market row : npcRows) {
            if (matches(row, term, compact)) addMatch(first, row, type, limit);
        }
        List<Market> matches = new ArrayList<>(first);
        matches.sort(QUERY_ORDER);
        return matches;
    }

    private static void collectMatching(List<Market> matches, List<Market> rows, String term,
            String compact, String type, int limit) {
        for (Market row : rows) {
            if (acceptsType(row, type) && matches(row, term, compact)) {
                matches.add(row);
                if (matches.size() == limit) return;
            }
        }
    }

    private static boolean matches(Market row, String term, String compact) {
        return row.folded.contains(term) || row.compact.contains(compact);
    }

    private static boolean acceptsType(Market row, String type) {
        return type == null || type.isEmpty() || (row.type == 0 ? type.equals("0") : type.equals("1"));
    }

    private static void addMatch(PriorityQueue<Market> rows, Market row, String type, int limit) {
        if (!acceptsType(row, type)) return;
        if (rows.size() < limit) {
            rows.add(row);
        } else if (QUERY_ORDER.compare(row, rows.peek()) < 0) {
            rows.poll();
            rows.add(row);
        }
    }
}
