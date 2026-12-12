package l1j.server.server.model.shop;

import l1j.server.Config;
import l1j.server.server.templates.L1ShopItem;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.security.*;
import java.util.logging.*;
import java.util.concurrent.*;

public final class ShopEquivalence {
    static String prop = "rkern.definition.shop";
    static Path bundled = Path.of(System.getProperty("test.src"),"script/definitions/shop.tsv");
    static List<String> reports = new ArrayList<>();

    static void check(boolean b, String msg) {
        if (!b) throw new AssertionError(msg);
    }
    static void unmodifiable(List<L1ShopItem> items) {
        try { items.clear(); throw new AssertionError("list is mutable"); }
        catch (UnsupportedOperationException ok) {}
    }
    static void dumpCatalog(ShopTable live, Set<Integer> npcIds, String context) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        int[] totals = new int[2];
        try (var data = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), md))) {
            for (int id : npcIds) {
                CBuySell s = live.get(id);
                check(s != null && s.getNpcId() == id && live.get(id) == s, "catalog identity " + id);
                data.writeInt(id);
                data.writeLong(s.revision());
                data.writeUTF(s.policy().name());
                data.writeInt(s.policy().currency(id));
                data.writeInt(s.policy().buybackCurrency(id));
                data.writeBoolean(s.stock() != null);
                check(s.getSellingItems() == s.getSellingItems() && s.getBuyingItems() == s.getBuyingItems(), "list identity");
                for (int dir = 0; dir <= 1; dir++) {
                    var rows = dir == 0 ? s.getSellingItems() : s.getBuyingItems();
                    unmodifiable(rows);
                    data.writeInt(rows.size());
                    totals[dir] += rows.size();
                    var first = new HashMap<Integer, L1ShopItem>();
                    for (var r : rows) {
                        int item = r.getItemId();
                        first.putIfAbsent(item, r);
                        check(first.get(item) == (dir == 0 ? s.getSellItem(item) : s.getBuyItem(item)), "first item identity");
                        data.writeInt(item);
                        data.writeInt(r.getPrice());
                        data.writeInt(r.getPackCount());
                        data.writeInt(r.getEnchant());
                        data.writeInt(r.getCount());
                        data.writeBoolean(r.isTimeLimit());
                        data.writeInt(r.getNpcId());
                        data.writeBoolean(s.canOffer(r, null));
                        data.writeInt(s.baseSalePrice(r));
                        data.writeInt(s.getAssessedPrice(r));
                    }
                }
            }
            for (var msg : reports) data.writeUTF(msg);
        }
        System.out.printf("PASS %s npcs=%d selling=%d purchasing=%d validationMessages=%d SHA-256=%s%n",
            context, npcIds.size(), totals[0], totals[1], reports.size(), HexFormat.of().formatHex(md.digest()));
        reports.clear();
    }
    static void dynamic(ShopTable tab) throws Exception {
        var a = new CBuySell(70035, List.of(new L1ShopItem(40308, 20, 1)), List.of());
        var b = new CBuySell(70035, List.of(), List.of(new L1ShopItem(40308, 30, 1)));
        for (int k : new int[]{0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 70035, 70041, 70042}) {
            tab.addShop(k, a);
            check(tab.get(k) == a, "initial dynamic");
            try { tab.addShop(k, null); throw new AssertionError("null accepted"); } catch (NullPointerException expected) {}
            check(tab.get(k) == a, "null should not mutate");
            tab.addShop(k, b);
            check(tab.get(k) == b, "dynamic replacement");
            tab.delShop(k);
            check(tab.get(k) == null, "delete");
        }
        tab.addShop(70035, a);
        var start = new CyclicBarrier(5);
        try (var pool = Executors.newFixedThreadPool(5)) {
            List<Future<?>> tasks = new ArrayList<>();
            tasks.add(pool.submit(() -> {
                start.await();
                for (int i=0; i<100_000; i++) tab.addShop(70035, (i&1)==0 ? a : b);
                return null;
            }));
            for (int t=0; t<4; t++) tasks.add(pool.submit(() -> {
                start.await();
                for (int i=0; i<100_000; i++) {
                    var c = tab.get(70035);
                    check(c == a || c == b, "incomplete publication");
                }
                return null;
            }));
            for (var task : tasks) task.get();
        }
        check(tab.get(70035) == b, "last dynamic");
        System.out.println("PASS dynamic add, replace, null, remove, 100000 writes + 400000 reads");
    }
    static void stock(ShopTable t) {
        int key = 4000001;
        var offer = new L1ShopItem(40308, 30, 2);
        offer.setCount(10);
        var old = new CBuySell(key, List.of(offer), List.of(new L1ShopItem(40308, 70, 1)));
        t.addShop(key, old);
        var order = new ItemAmountDataStruct(t.get(key));
        order.add(0, 3, null);
        check(order.readyFor(old) && order.lastOffer() == offer && order.orders().getFirst().getCount() == 6, "order");
        check(order.getTotalPrice() == 90 && order.getTotalPriceTaxIncluded() == 90, "checkout");
        check(old.getAssessedPrice(offer) == 15, "buyback cap");
        var reservation = t.get(key).stock().reserve(order.orders());
        check(reservation != null && t.get(key).stock().reserve(order.orders()) == null, "reserve");
        reservation.release();
        var reserved = old.stock().reserve(order.orders());
        check(reserved != null, "release");
        var replacement = new CBuySell(key, List.of(new L1ShopItem(40308, 35, 2)), List.of());
        t.addShop(key, replacement);
        check(t.get(key) == replacement && !order.readyFor(replacement) && replacement.stock().reserve(order.orders()) == null, "stale rows");
        reserved.consume();
        reserved.consume();
        check(offer.getCount() == 4 && replacement.getSellingItems().getFirst().getCount() == 1, "stock isolation");
        System.out.println("PASS order 3x2, checkout 90, capped buyback 15, reserve/release, stale row, consume once");
    }
    static void test(ShopTable initial, Path temp, String header) throws Exception {
        var script = header +
            "90001\t40308\t20\t22\t3\t13\t0\tfalse\tA\n" +
            "90001\t40308\t10\t15\t0\t40\t0\ttrue\tB\n" +
            "90002\t40308\t0\t-1\t0\t-1\t0\tfalse\tC\n" +
            "90001\t40010\t10\t16\t1\t-1\t0\tfalse\tD\n" +
            "90001\t40308\t30\t-1\t1\t8\t2\ttrue\tE\n";
        System.setProperty(prop, temp.toString());
        Files.writeString(temp, script);
        var original = initial.get(5);
        check(ShopTable.reload(), "full reload");
        var cur = ShopTable.getInstance();
        check(cur != initial && cur.get(5) == null && initial.get(5) == original && cur.get(70035) == null, "generation swap");
        dumpCatalog(cur, new TreeSet<>(List.of(90001,90002)), "synthetic");
        var one = cur.get(90001);
        var two = cur.get(90002);
        check(one.getSellingItems().size() == 3 && one.getSellingItems().get(1).getItemId() == 40010, "stable tie sort");
        check(one.getSellItem(40308).getPrice() == 15 && one.getSellItem(40308).isTimeLimit() && one.getSellItem(40308).getPackCount() == 1, "first sale");
        check(one.getBuyingItems().size() == 2 && one.getBuyItem(40308).getPrice() == 40, "purchase dedup");
        initial.Reload(90001);
        var updated = cur.get(90001);
        check(updated != one && updated.revision() > one.revision() && initial.get(90001) == null && cur.get(90002) == two, "reload via stale handle");
        dumpCatalog(cur, new TreeSet<>(List.of(90001,90002)), "single");
        cur.Reload(90002);
        check(cur.get(90002) == null, "empty single removed");
        Files.writeString(temp, script.replace("\t22\t", "\tbad\t"));
        check(!ShopTable.reload() && ShopTable.getInstance() == cur && cur.get(90001) == updated, "full parse failure");
        cur.Reload(90001);
        check(cur.get(90001) == updated, "partial parse failure");
        Files.writeString(temp, header);
        cur.Reload(90001);
        check(cur.get(90001) == null, "absent removed");
        check(ShopTable.reload() && ShopTable.getInstance() != cur, "empty generation");
        System.out.println("PASS full/single reload, order ties, duplicate/enchant, stale handle, failed parse, empty");
    }
    public static void main(String[] args) throws Exception {
        Config.IS_VALIDSHOP = true;
        Config.RATE_SHOP_SELLING_PRICE = Config.RATE_SHOP_PURCHASING_PRICE = 1;
        Logger l = Logger.getLogger(ShopTable.class.getName());
        l.setUseParentHandlers(false);
        l.addHandler(new Handler() {
            public void publish(LogRecord record) { reports.add(record.getMessage()); }
            public void flush() {}
            public void close() {}
        });
        var lines = Files.readAllLines(bundled);
        Set<Integer> ids = new TreeSet<>();
        for (String row : lines.subList(3, lines.size())) ids.add(Integer.valueOf(row.substring(0, row.indexOf('\t'))));
        System.out.println("input rows=" + (lines.size()-3));
        var initial = ShopTable.getInstance();
        dumpCatalog(initial, ids, "bundled");
        dynamic(initial);
        stock(initial);
        Path temp = Files.createTempFile(Path.of("."), "shops", ".tsv");
        try { test(initial, temp, String.join("\n", lines.subList(0,3)) + "\n"); }
        finally { Files.deleteIfExists(temp); System.clearProperty(prop); }
        System.out.println("PASS all");
    }
}
