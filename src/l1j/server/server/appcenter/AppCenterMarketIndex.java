package l1j.server.server.appcenter;

import static l1j.server.server.appcenter.CPrivateStoreMarket.DISPLAY_ORDER;
import static l1j.server.server.appcenter.CPrivateStoreMarket.QUERY_ORDER;
import static l1j.server.server.appcenter.CPrivateStoreMarket.acceptsType;
import static l1j.server.server.appcenter.CPrivateStoreMarket.matches;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.server.appcenter.CPrivateStoreMarket.Shop;
import l1j.server.server.appcenter.AppCenterService.Market;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.shop.PlayerPrivateStore;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;

/** Player shops are captured after game-side publication, on the AppCenter snapshot timer. */
final class AppCenterMarketIndex {
    static final int MAP_ID = AreaBasedRule.MARKET_MAP_ID;
    static final int MAX_ROWS = 30_000;

    private static final Comparator<Market> REVERSE_QUERY_ORDER = QUERY_ORDER.reversed();

    private final CPrivateStoreMarket market = new CPrivateStoreMarket();
    private final Set<Integer> dirty = ConcurrentHashMap.newKeySet();
    private List<Market> npcRows = List.of();
    private List<Market> cappedOrSanitizedPlayers;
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
            int count = Math.min(listings.size(), PlayerPrivateStore.MAX_ITEMS_PER_SIDE);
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
            for (Shop update : changes) market.replace(update);
        }
        if (market.needsDirectoryOrder()) {
            if (changes != null || cappedOrSanitizedPlayers == null) {
                cappedOrSanitizedPlayers = market.playersInLegacyOrder(world);
                cappedOrSanitizedPlayers.sort(DISPLAY_ORDER);
            }
        } else {
            cappedOrSanitizedPlayers = null;
        }
        int players = cappedOrSanitizedPlayers == null ? market.rowCount() : cappedOrSanitizedPlayers.size();
        final List<Market> selectedNpcRows = npcOffers.subList(0, Math.min(npcOffers.size(), MAX_ROWS - players));
        if (cappedOrSanitizedPlayers == null || selectedNpcRows.isEmpty()) {
            npcRows = List.copyOf(selectedNpcRows);
        } else {
            final List<Market> orderedNpcRows = new ArrayList<>(selectedNpcRows);
            orderedNpcRows.sort(DISPLAY_ORDER);
            npcRows = orderedNpcRows;
        }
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
        // Only the first page window from each source can reach the merged result.
        final List<Market> players = market.query(term, compact, type, limit);
        if (npcRows.isEmpty()) return players;
        final PriorityQueue<Market> first = new PriorityQueue<>(limit, REVERSE_QUERY_ORDER);
        first.addAll(players);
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
