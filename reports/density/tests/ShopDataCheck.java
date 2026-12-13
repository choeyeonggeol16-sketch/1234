package l1j.server.server.model.shop;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import l1j.server.Config;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CShopItem;

public final class ShopDataCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation agent) { inst = agent; }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    // Only catalogs and their rows, lists, stock, indexes and arrays. Count shared objects once.
    private static final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private static long bytes;
    private static void measure(Object obj) throws Exception {
        if (obj == null || obj instanceof CItemConstInfo || obj instanceof ShopPolicy || !seen.add(obj)) return;
        bytes += inst.getObjectSize(obj);
        if (obj instanceof Object[] refs) {
            for (Object ref : refs) measure(ref);
        } else if (!obj.getClass().isArray()) {
            for (Class<?> c = obj.getClass(); c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    measure(f.get(obj));
                }
            }
        }
    }

    private static void catalogs() throws Exception {
        var ids = new TreeSet<Integer>();
        int rows = 0;
        try (var data = CDefinitionScript.open("shop")) {
            while (data.next()) {
                ids.add(data.getInt("npc_id"));
                rows++;
            }
        }
        var table = ShopTable.getInstance();
        int sales = 0, buys = 0;
        var sha = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), sha));
        for (int id : ids) {
            var catalog = table.get(id);
            check(catalog != null && catalog.getNpcId() == id);
            measure(catalog);
            out.writeInt(id);
            sales += catalog.getSellingItems().size();
            buys += catalog.getBuyingItems().size();
            for (boolean selling : new boolean[]{true,false}) {
                var offers = selling ? catalog.getSellingItems() : catalog.getBuyingItems();
                var first = new HashMap<Integer, CShopItem>();
                out.writeInt(offers.size());
                for (var item : offers) {
                    int key = item.getItemId();
                    first.putIfAbsent(key, item);
                    check(first.get(key) == (selling ? catalog.getSellItem(key) : catalog.getBuyItem(key)));
                    out.writeInt(key);
                    out.writeInt(item.getEnchant());
                    out.writeInt(item.getPackCount());
                    out.writeInt(item.getCount());
                    out.writeBoolean(item.isTimeLimit());
                    out.writeInt(item.getPrice());
                    out.writeInt(catalog.getAssessedPrice(item));
                    out.writeInt(catalog.getAssessedPrice(new CShopItem(key,1,1,item.getEnchant()+1,false)));
                }
            }
        }
        check(rows == 7683 && sales == 3716 && buys == 3936);
        System.out.printf("PASS catalogs=%d rows=%d sales=%d purchases=%d SHA256=%s%n",
                ids.size(), rows, sales, buys, HexFormat.of().formatHex(sha.digest()));
        System.out.printf("SIZE catalogs bytes=%d objects=%d%n",bytes,seen.size());
        var old = table.get(5);
        table.Reload(5);
        check(table.get(5).revision() != old.revision());
        check(old.getSellingItems().getFirst() != table.get(5).getSellingItems().getFirst());
        check(ShopTable.reload() && ShopTable.getInstance() != table);
        System.out.println("PASS single NPC and entire table reload, independent revisions and stock rows");
    }

    private static CShopItem offer(int id, int price, int level) {
        return new CShopItem(id,price,1,level,false);
    }
    private static void variants() {
        var first = offer(708,300,7);
        var other = offer(708,360,0);
        var third = offer(708,420,-1);
        var cheapest = offer(708,200,0);
        var sales = List.of(offer(708,500,0),cheapest,offer(708,600,7));
        var purchases = List.of(first,other,offer(708,1,7),third,offer(708,2,0),third);
        var shop = new CBuySell(4000001,sales,purchases);
        check(shop.getBuyItem(708) == first && shop.getSellItem(708) == sales.getFirst());
        check(shop.getBuyingItems().equals(List.of(first,other,third)));
        check(shop.getAssessedPrice(first) == 300 && shop.getAssessedPrice(other) == 200);
        check(shop.getAssessedPrice(third) == 420 && shop.getAssessedPrice(offer(708,1,1)) == -1);
        check(shop.getAssessedPrice(null) == -1 && shop.getAssessedPrice(offer(0,1,7)) == -1);
        var order = List.of(new ItemAmountData(cheapest,1,1,false));
        var reservation = shop.stock().reserve(order);
        check(reservation != null && shop.stock().reserve(order) == null);
        reservation.release();
        shop.stock().reserve(order).consume();
        check(cheapest.getCount() == 0 && sales.getFirst().getCount() == 1 && other.getCount() == 1);
        check(shop.getAssessedPrice(other) == 200);
        Config.RATE_SHOP_SELLING_PRICE = 0.5;
        check(shop.getAssessedPrice(other) == 100);
        Config.RATE_SHOP_SELLING_PRICE = 1;
        check(new CBuySell(70035,sales,purchases).getAssessedPrice(other) == 360);
        check(new CBuySell(10,List.of(),List.of(first)).getAssessedPrice(first) == 300);
        check(new CBuySell(10,List.of(),List.of(first)).getAssessedPrice(other) == -1);
        check(new CBuySell(10,List.of(),List.of()).getAssessedPrice(first) == -1);
        for (int id : new int[]{0, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
            var a = offer(id,10,Integer.MAX_VALUE);
            var b = offer(id,20,Integer.MIN_VALUE);
            var c = offer(id,30,0);
            var edge = new CBuySell(10,List.of(),List.of(a,b,c,b,a,c));
            check(edge.getBuyingItems().equals(List.of(a,b,c)) && edge.getBuyItem(id) == a);
            check(edge.getAssessedPrice(a) == 10 && edge.getAssessedPrice(b) == 20 && edge.getAssessedPrice(c) == 30);
        }
        System.out.println("PASS duplicates, enchants, zero and signed boundaries, price ceilings, rate change, stock");
    }

    public static void main(String[] args) throws Exception {
        Config.RATE_SHOP_PURCHASING_PRICE = Config.RATE_SHOP_SELLING_PRICE = 1;
        catalogs();
        variants();
    }
}
