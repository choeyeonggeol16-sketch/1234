package l1j.server.server.model.Instance;

import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

import static l1j.server.server.model.inventory.CUserInventory.*;

/** No world, database, instrumentation agent or production changes. Run each version in a fresh JVM. */
public final class ItemMemoryCheck {
    private static final int N = 128, WARM = 1000, ROUNDS = 2000;
    private static final boolean AFTER = Boolean.getBoolean("rkern.after");
    private static final MethodHandle INIT = initializer();
    private static final Timestamp TIME = Timestamp.valueOf("2024-04-03 15:22:13.635241178");
    private static final Timestamp OTHER = Timestamp.valueOf("2024-04-03 15:22:13.635241179");
    private static volatile ArrayList<CItem> escaped;
    private enum Kind { EMPTY, BASIC, PLAIN, MIXED, EXTENDED, FRESH }

    private static MethodHandle initializer() {
        if (!AFTER) return null;
        try {
            Class<?> factory = Class.forName(CItem.class.getPackageName() + ".CItemFactory");
            return MethodHandles.publicLookup().findStatic(factory, "InitInventory",
                    MethodType.methodType(void.class, ArrayList.class));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private static void initialize(ArrayList<CItem> items) throws Throwable {
        if (AFTER) INIT.invokeExact(items);
        else for (int i = 0; i < items.size(); ++i) items.get(i).getLastStatus().updateAll();
    }

    private static ArrayList<CItem> inventory(Kind mode) throws Throwable {
        var items = new ArrayList<CItem>(N);
        for (int i = 0; i < N; ++i) {
            var item = new CItem();
            items.add(item);
            if (mode == Kind.EMPTY) continue;
            item.setId(700000 + i);
            item.setItemId(41000 + i);
            item.setCount(i == 0 ? Integer.MAX_VALUE : i * 337 + 1);
            if (mode == Kind.BASIC) {
                item.setHotel_Town((i & 1) == 0 ? null : "");
                continue;
            }
            item.setEquipped((i & 16) != 0);
            item.setIdentified((i & 8) != 0);
            item.setEnchantLevel(i % 25 - 8);
            item.set_durability(i);
            item.setChargeCount(i * 307);
            item.setRemainingTime(86400 * (i + 1));
            item.setBless(i % 3);
            item.setAttrEnchantLevel(i % 21);
            item.setSpecialEnchant(i * 0x61243b77);
            item.set_bless_level(i % 11);
            item.set_bless_level2(i % 7);
            item.setPackage((i & 32) != 0);
            item.set_item_level(i % 19);
            item.setHotel_Town((i & 1) == 0 ? null : "");
            if (mode == Kind.EXTENDED || mode == Kind.MIXED && i % 4 == 3) {
                switch ((mode == Kind.MIXED ? i / 4 : i) % 3) {
                    case 0 -> item.setLastUsed(TIME);
                    case 1 -> item.setEndTime(TIME);
                    case 2 -> item.setHotel_Town("Giran");
                }
            }
        }
        if (mode != Kind.EMPTY && mode != Kind.FRESH) initialize(items);
        return items;
    }

    // The legacy LastStatus default has isIdentified=true and all other fields zero/null.
    private static int initialMask(CItem v) {
        return (v.getCount() != 0 ? COL_COUNT : 0)
                | (v.getItemId() != 0 ? COL_ITEMID : 0)
                | (v.isEquipped() ? COL_EQUIPPED : 0)
                | (!v.isIdentified() ? COL_IS_ID : 0)
                | (v.getEnchantLevel() != 0 ? COL_ENCHANTLVL : 0)
                | (v.get_durability() != 0 ? COL_DURABILITY : 0)
                | (v.getChargeCount() != 0 ? COL_CHARGE_COUNT : 0)
                | (v.getRemainingTime() != 0 ? COL_REMAINING_TIME : 0)
                | (v.getBless() != 0 ? COL_BLESS : 0)
                | (v.getAttrEnchantLevel() != 0 ? COL_ATTRENCHANTLVL : 0)
                | (v.getSpecialEnchant() != 0 ? COL_SPECIAL_ENCHANT : 0)
                | (v.get_bless_level() != 0 ? COL_BLESS_LEVEL : 0)
                | (v.get_bless_level2() != 0 ? COL_BLESS_LEVEL2 : 0)
                | (v.isPackage() ? COL_PACKAGE : 0)
                | (v.get_item_level() != 0 ? COL_ITEM_LEVEL : 0)
                | (v.getHotel_Town() != null ? COL_HOTEL_TOWN : 0)
                | (v.HasLastUsed() ? COL_DELAY_EFFECT : 0)
                | (v.HasEndTime() ? COL_END_TIME : 0);
    }

    private static long batch(Kind mode) throws Throwable {
        var items = inventory(mode);
        long checksum = 1;
        for (int i = 0; i < N; ++i) {
            CItem v = items.get(i);
            int dirty = mode == Kind.EMPTY ? 0 : v.getRecordingColumns();
            checksum = checksum * 31 + v.getId();
            checksum = checksum * 31 + v.getCount();
            checksum = checksum * 31 + dirty;
        }
        escaped = items; // every graph escapes through a volatile publication
        return checksum;
    }

    private static long repeat(Kind mode, int iterations) throws Throwable {
        long sum = 0;
        for (int i = 0; i < iterations; i++) sum += batch(mode);
        return sum;
    }

    private static long imageHash(CItem item) {
        long h = item.getId();
        h = h * 31 + item.getItemId();
        h = h * 31 + item.getCount();
        h = h * 31 + (item.isIdentified() ? 1 : 0);
        h = h * 31 + (item.isEquipped() ? 1 : 0);
        h = h * 31 + (item.isPackage() ? 1 : 0);
        h = h * 31 + item.getEnchantLevel();
        h = h * 31 + item.get_durability();
        h = h * 31 + item.getChargeCount();
        h = h * 31 + item.getRemainingTime();
        h = h * 31 + item.getBless();
        h = h * 31 + item.getAttrEnchantLevel();
        h = h * 31 + item.getSpecialEnchant();
        h = h * 31 + item.get_bless_level();
        h = h * 31 + item.get_bless_level2();
        h = h * 31 + item.get_item_level();
        h = h * 31 + (item.getHotel_Town() == null ? -1 : item.getHotel_Town().hashCode());
        h = h * 31 + java.util.Objects.hashCode(item.GetLastUsedValue());
        return h * 31 + java.util.Objects.hashCode(item.GetEndTimeValue());
    }

    private static void measure(ThreadMXBean bean, Kind mode) throws Throwable {
        long warm = repeat(mode, WARM);
        long start = bean.getCurrentThreadAllocatedBytes();
        long sum = repeat(mode, ROUNDS);
        long bytes = bean.getCurrentThreadAllocatedBytes() - start;
        check(bytes > 0 && warm * ROUNDS == sum * WARM, "unstable batch checksum");
        System.out.printf(Locale.ROOT,
                "ALLOC mode=%s items=%d batches=%d bytes=%d B/batch=%.3f B/item=%.4f%n",
                mode, N, ROUNDS, bytes, bytes / (double) ROUNDS, bytes / (double) ROUNDS / N);
        var items = escaped;
        escaped = null;
        int dirty = 0;
        long image = 1;
        for (var v : items) {
            image = image * 31 + imageHash(v);
            if (mode == Kind.EMPTY) continue;
            int mask = v.getRecordingColumns();
            check(mask == (mode == Kind.FRESH ? initialMask(v) : 0), "unexpected initial mask");
            if (mask != 0) dirty++;
        }
        System.out.printf("CHECK mode=%s checksum=%016x image=%016x dirty=%d%n", mode, sum, image, dirty);
        inspect(mode, items);
    }

    private static void mask(CItem item, int bit) {
        int got = item.getRecordingColumns();
        if (got != bit) throw new AssertionError("item " + item.getId() + " expected " + bit + ", got " + got);
    }

    private static void change(CItem item, int bit, Runnable mutate, Runnable restore) {
        mutate.run();
        mask(item, bit);
        restore.run();
        mask(item, 0);
    }

    private static void verifyChanges(Kind mode) throws Throwable {
        var items = inventory(mode);
        for (var v : items) {
            mask(v, 0);
            int count = v.getCount(), id = v.getItemId(), enchant = v.getEnchantLevel();
            int durability = v.get_durability(), charge = v.getChargeCount(), remain = v.getRemainingTime();
            int bless = v.getBless(), attr = v.getAttrEnchantLevel(), special = v.getSpecialEnchant();
            int b1 = v.get_bless_level(), b2 = v.get_bless_level2(), level = v.get_item_level();
            boolean equipped = v.isEquipped(), identified = v.isIdentified(), pack = v.isPackage();
            Timestamp used = v.getLastUsed(), end = v.getEndTime();
            String town = v.getHotel_Town();
            change(v, COL_COUNT, () -> v.setCount(count ^ 4), () -> v.setCount(count));
            change(v, COL_ITEMID, () -> v.setItemId(id + 1), () -> v.setItemId(id));
            change(v, COL_EQUIPPED, () -> v.setEquipped(!equipped), () -> v.setEquipped(equipped));
            change(v, COL_IS_ID, () -> v.setIdentified(!identified), () -> v.setIdentified(identified));
            change(v, COL_ENCHANTLVL, () -> v.setEnchantLevel(~enchant), () -> v.setEnchantLevel(enchant));
            change(v, COL_DURABILITY, () -> v.set_durability(durability ^ 1), () -> v.set_durability(durability));
            change(v, COL_CHARGE_COUNT, () -> v.setChargeCount(charge + 1), () -> v.setChargeCount(charge));
            change(v, COL_REMAINING_TIME, () -> v.setRemainingTime(remain - 1), () -> v.setRemainingTime(remain));
            change(v, COL_BLESS, () -> v.setBless(bless + 1), () -> v.setBless(bless));
            change(v, COL_ATTRENCHANTLVL, () -> v.setAttrEnchantLevel((attr + 1) % 21),
                    () -> v.setAttrEnchantLevel(attr));
            change(v, COL_SPECIAL_ENCHANT, () -> v.setSpecialEnchant(~special), () -> v.setSpecialEnchant(special));
            change(v, COL_BLESS_LEVEL, () -> v.set_bless_level(b1 + 1), () -> v.set_bless_level(b1));
            change(v, COL_BLESS_LEVEL2, () -> v.set_bless_level2(b2 + 1), () -> v.set_bless_level2(b2));
            change(v, COL_PACKAGE, () -> v.setPackage(!pack), () -> v.setPackage(pack));
            change(v, COL_ITEM_LEVEL, () -> v.set_item_level(level + 1), () -> v.set_item_level(level));
            change(v, COL_HOTEL_TOWN, () -> v.setHotel_Town(town == null ? "" : null),
                    () -> v.setHotel_Town(town));
            change(v, COL_DELAY_EFFECT, () -> v.setLastUsed(OTHER), () -> v.setLastUsed(used));
            change(v, COL_END_TIME, () -> v.setEndTime(OTHER), () -> v.setEndTime(end));
        }
        for (var v : items) mask(v, 0);
        for (var v : items) {
            v.setCount(v.getCount() ^ 8);
            mask(v, COL_COUNT);
            var prior = v.getLastStatus();
            check(prior.count == (v.getCount() ^ 8), "lost original image");
            mask(v, COL_COUNT);
            prior.updateCount();
            mask(v, 0);
        }
        System.out.println("PASS mode=" + mode + " items=128 columns=18 change/revert and lazy status update");
    }
    // All reflection, weak probes and explicit collection happen outside measured intervals.
    private static Field savedField() throws Exception {
        var field = CItem.class.getDeclaredField("_lastStatus");
        field.setAccessible(true);
        return field;
    }

    private static void inspect(Kind mode, ArrayList<CItem> items) throws Exception {
        var field = savedField();
        var pages = new IdentityHashMap<int[], Integer>();
        var statuses = new IdentityHashMap<CItem.LastStatus, Boolean>();
        int rows = 0, words = 0, missing = 0;
        for (var v : items) {
            Object data = field.get(v);
            if (data == null) ++missing;
            else if (data instanceof CItem.LastStatus status) {
                check(statuses.put(status, Boolean.TRUE) == null, "mutable status shared");
            } else if (data instanceof int[] page) {
                ++rows;
                int users = pages.merge(page, 1, Integer::sum);
                if (users == 1) words += page.length;
                check(users <= 16 && page.length <= 16 * 13, "oversized page");
            } else throw new AssertionError("unexpected backing type");
        }
        int expectedRows = !AFTER ? 0 : switch (mode) {
            case BASIC, PLAIN -> N;
            case MIXED -> N * 3 / 4;
            default -> 0;
        };
        int expectedMissing = mode == Kind.EMPTY || AFTER && mode == Kind.FRESH ? N : 0;
        check(missing == expectedMissing && rows == expectedRows && pages.size() == (rows == 0 ? 0 : 8)
                && statuses.size() == N - rows - missing, "unexpected layout " + mode);
        System.out.printf("SHAPE mode=%s pageRows=%d pages=%d intWords=%d expanded=%d absent=%d%n",
                mode, rows, pages.size(), words, statuses.size(), missing);
    }

    private record Probe(List<WeakReference<?>> siblings, List<WeakReference<?>> retained) {}

    private static Probe holdOne() throws Throwable {
        var items = inventory(Kind.MIXED);
        var field = savedField();
        var survivor = items.getFirst();
        Object liveState = field.get(survivor);
        List<WeakReference<?>> retained = List.of(new WeakReference<>(survivor), new WeakReference<>(liveState));
        List<WeakReference<?>> siblings = new ArrayList<>();
        siblings.add(new WeakReference<>(items));
        var states = new IdentityHashMap<Object, Boolean>();
        for (int i = 1; i < N; ++i) {
            var v = items.get(i);
            siblings.add(new WeakReference<>(v));
            Object state = field.get(v);
            if (state != liveState && states.put(state, Boolean.TRUE) == null)
                siblings.add(new WeakReference<>(state));
        }
        var one = new ArrayList<CItem>(1);
        one.add(survivor);
        escaped = one;
        return new Probe(siblings, retained);
    }

    private static int live(List<WeakReference<?>> references) {
        int n = 0;
        for (var r : references) if (!r.refersTo(null)) ++n;
        return n;
    }

    private static void awaitClear(List<WeakReference<?>> refs) throws Exception {
        for (int i = 0; i < 12 && live(refs) != 0; ++i) {
            System.gc();
            Thread.sleep(20);
        }
        check(live(refs) == 0, "unexpected retained objects or disabled explicit GC");
    }

    private static void weakProbe() throws Throwable {
        Probe probe = holdOne();
        awaitClear(probe.siblings);
        check(live(probe.retained) == 2, "survivor or backing lost");
        escaped = null;
        awaitClear(probe.retained);
        System.out.println("PASS weak references, container and 127 siblings cleared with one survivor, "
                + "survivor and its backing cleared after final release");
    }

    public static void main(String[] args) throws Throwable {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        check(bean.isThreadAllocatedMemorySupported(), "thread allocation tracking unavailable");
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        System.out.printf("JVM=%s after=%s warmup=%d%n", System.getProperty("java.runtime.version"), AFTER, WARM);
        for (Kind mode : Kind.values()) measure(bean, mode);
        for (Kind mode : List.of(Kind.BASIC, Kind.PLAIN, Kind.MIXED, Kind.EXTENDED)) verifyChanges(mode);
        weakProbe();
        if (AFTER) {
            var batch=inventory(Kind.MIXED);
            batch.get(3).setCount(1);
            try { initialize(batch); throw new AssertionError("repeated initialization"); }
            catch (IllegalStateException expected) { }
            check(batch.get(3).getRecordingColumns()==COL_COUNT, "duplicate init overwrote original values");
            // Even without a map, a serialized item must not contain its siblings.
            var field = CItem.class.getSuperclass().getDeclaredField("_map");
            field.setAccessible(true);
            field.set(batch.get(0),null);
            try(var out=new java.io.ObjectOutputStream(new java.io.ByteArrayOutputStream())) {
                try { out.writeObject(batch.get(0)); throw new AssertionError("shared page leaked into stream"); }
                catch (java.io.NotSerializableException expected) {
                    check(expected.getMessage().contains("LastStatus"),"wrong serialization guard");
                }
            }
            System.out.println("PASS duplicate initialization rejected, shared page excluded from Java serialization");
        }
        System.out.println("PASS item memory");
    }
}
