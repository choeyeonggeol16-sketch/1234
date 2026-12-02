package l1j.server.server.model.inventory;

import java.io.DataInputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.management.ObjectName;

import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.Account;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CIOServer;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.utill.CConnectionState;
import l1j.server.server.shared.EPcStatus;
import l1j.server.server.templates.L1Armor;
import sun.misc.Unsafe;

/** Runs against the real inventory, equipment and CIO owner wheel on loopback. */
public final class EquipmentDurationRegression {
    private static final int TIMED_SECONDS = 20;
    private static final int LOAD_ITEMS = 24;
    private static final int FIRST_OBJECT_ID = 190028000;
    private static final ThreadMXBean THREAD_CPU = ManagementFactory.getThreadMXBean();
    private static int nextId = FIRST_OBJECT_ID;
    private static Method timerStart;
    private static boolean playerStartsTimer;

    public static void main(String[] args) throws Exception {
        boolean baseline = args.length == 1 && "--baseline".equals(args[0]);
        check(args.length == 0 || baseline, "expected --baseline");
        bindTimerEntryPoint();
        prepareWorld();
        var cio = CIOThreadCallback.getInstance();
        var address = new InetSocketAddress("127.0.0.1", 0);
        var config = new CIOConfig(address);
        config.packetExecutorShardCount = 1;
        config.usePreLoginTimeout = false;
        CIOConfig.NETWORK_CLIENT_PERMISSION = 8;
        int owners = cio.bindNetworkIngress(config);
        var pool = new CIOBufferPool(8, 16, 4, 4, owners);
        try (var server = new CIOServer(address, 8, owners, 8, pool, cio, config);
                var peer = new Socket()) {
            CUserSocket socket = accept(server, peer);
            Player pc = new Player();
            pc.setId(nextId++);
            pc.setName("EquipmentDuration");
            pc.setLevel(30);
            pc.setMaxHp(100);
            pc.set_instance_status(EPcStatus.WORLD);
            pc.nextSessionStamp();
            var account = new Account();
            account.setAccountId(pc.getId());
            account.setName("equipmentduration");
            socket.setAccount(account);
            socket.setActiveChar(pc);
            socket.setConnectionState(CConnectionState.IN_GAME);
            CWorld.getInstance().storeObject(pc);
            try {
                basicRegistrationAndDenial(pc);
                pc.setNetConnection(socket);
                socket.publishGameSessionReady(pc);
                check(socket.ownsReadyGameSession(), "live game session");
                staggerAndExpire(pc, socket);
                resumeAndRejectStale(pc, socket);
                gateBusyWithoutCatchup(pc);
                replacementCannotInheritTimer(pc, socket);
                if (!baseline) {
                    retryRejectedDeletion(pc, socket);
                    rejectRearmWithoutLeavingBonuses(pc);
                }
                pc.stopEquipmentTimer();
                pc.inventory.clearItems();
                manyItems(pc, socket, baseline);
                System.out.println("PASS equipment cadence, pause, stale session, gate retry, expiry and many-item owner load");
            } finally {
                pc.stopEquipmentTimer();
                pc.inventory.clearItems();
                socket.setActiveChar(null);
                pc.setNetConnection(null);
                socket.setAccount(null);
                CWorld.getInstance().removeObject(pc);
            }
        } finally {
            cio.shutdown();
            check(cio.awaitTermination(5, TimeUnit.SECONDS), "CIO owner shutdown");
        }
    }

    private static void basicRegistrationAndDenial(Player pc) {
        var ordinary = item(0, 0, 2, 0);
        var expired = item(30, 0, 3, 0);
        var rejected = item(30, TIMED_SECONDS, 4, 5);
        pc.inventory.loadItems(List.of(ordinary, expired, rejected));
        check(startTimer(pc, ordinary), "ordinary item requires no connection or timer");
        check(!startTimer(pc, expired), "zero-duration equipment rejected");
        pc.EquipItem(rejected);
        check(!rejected.isEquipped() && pc.getMaxHp() == 100,
                "initial timer admission failure leaves equipment and bonus unapplied");
    }

    private static void staggerAndExpire(Player pc, CUserSocket socket) throws Exception {
        var expiring = item(30, 2, 3, 15);
        var later = item(30, TIMED_SECONDS, 4, 0);
        // Feed the normal restored-equipment path with a persisted equipped row.
        expiring.setEquipped(true);
        expiring.getLastStatus().updateAll();
        var restored = new ArrayList<L1ItemInstance>();
        pc.inventory.loadItems(List.of(expiring, later), restored);
        long started = System.nanoTime();
        synchronized (socket) {
            pc.RestoreEquippedItems(restored);
            check(expiring.isEquipped() && pc.getMaxHp() == 115, "restore applied the timed armor bonus");
            check(startTimer(pc, expiring) && startTimer(pc, expiring), "duplicate registration succeeds");
        }
        Thread.sleep(350);
        long laterStarted = System.nanoTime();
        pc.EquipItem(later);
        check(later.isEquipped(), "second timed item equipped");
        await(() -> pc.inventory.ticks(expiring) == 1, "first expiry countdown");
        check(pc.inventory.value(expiring) == 1, "2 remaining became 1 exactly once");
        check((expiring.getRecordingColumns() & CUserInventory.COL_REMAINING_TIME) != 0,
                "decrement still marks the remaining-time persistence column dirty");
        await(() -> pc.inventory.ticks(later) == 1, "staggered second countdown");
        long firstTick = pc.inventory.firstTick(expiring);
        long laterTick = pc.inventory.firstTick(later);
        check(firstTick - started >= 925_000_000L && laterTick - laterStarted >= 925_000_000L,
                "each item kept its own first one-second deadline");
        check(laterTick - firstTick >= 200_000_000L, "different equip times did not collapse into one tick");
        await(() -> pc.inventory.GetByServerID(expiring.getId()) == null
                && CWorld.getInstance().findObject(expiring.getId()) == null, "expired item removed");
        check(pc.inventory.deletes.get() == 1 && pc.inventory.ticks(expiring) == 1
                && !expiring.isEquipped() && pc.getMaxHp() == 100
                && CWorld.getInstance().findObject(expiring.getId()) == null,
                "expiry deleted one item and retired its applied bonus");
        check(later.isEquipped() && pc.inventory.GetByServerID(later.getId()) == later,
                "reentrant expiry did not remove the other timer");
        pc.UnequipItem(later);
    }

    private static void resumeAndRejectStale(Player pc, CUserSocket socket) throws Exception {
        var item = item(30, TIMED_SECONDS, 3, 0);
        pc.inventory.loadItems(List.of(item));
        pc.EquipItem(item);
        Thread.sleep(600);
        pc.UnequipItem(item);
        long reequippedAt = System.nanoTime();
        pc.EquipItem(item);
        await(() -> pc.inventory.ticks(item) == 1, "re-equipped timer resumed");
        check(pc.inventory.firstTick(item) - reequippedAt >= 925_000_000L
                && pc.inventory.value(item) == TIMED_SECONDS - 1, "old callback cannot tick re-equipped item");

        pc.nextSessionStamp();
        socket.publishGameSessionReady(pc);
        Thread.sleep(1150);
        check(pc.inventory.ticks(item) == 1, "session rotation alone retires the previous deadline");
        check(startTimer(pc, item), "reconnected session registered the still-equipped item");
        await(() -> pc.inventory.ticks(item) == 2, "reconnected countdown resumed");
        check(pc.inventory.value(item) == TIMED_SECONDS - 2, "reconnect retained old remaining seconds");
        pc.stopEquipmentTimer();
        Thread.sleep(1100);
        check(pc.inventory.ticks(item) == 2, "logout timer cleanup stopped the current deadline");
        pc.UnequipItem(item);
    }

    private static void gateBusyWithoutCatchup(Player pc) throws Exception {
        var item = item(30, TIMED_SECONDS, 3, 0);
        pc.inventory.loadItems(List.of(item));
        pc.EquipItem(item);
        check(pc.inventory.tryBeginEquipmentChange(), "reserve the actual transfer gate");
        try {
            Thread.sleep(2180);
            check(pc.inventory.ticks(item) == 0, "busy gate prevents duration changes");
        } finally {
            pc.inventory.endEquipmentChange();
        }
        await(() -> pc.inventory.ticks(item) == 1, "gate retry eventually ticks");
        check(pc.inventory.value(item) == TIMED_SECONDS - 1, "busy durations are never caught up in one callback");
        pc.UnequipItem(item);
    }

    private static void replacementCannotInheritTimer(Player pc, CUserSocket socket) throws Exception {
        var previous = item(30, TIMED_SECONDS, 3, 0);
        var replacement = item(30, TIMED_SECONDS, 3, 0);
        var peer = item(30, TIMED_SECONDS, 4, 0);
        replacement.setId(previous.getId());
        pc.inventory.loadItems(List.of(previous, peer));
        synchronized (socket) {
            previous.setEquipped(true);
            check(startTimer(pc, previous), "previous object registered its timer");
            pc.inventory.replaceFixtureObject(previous, replacement);
            replacement.setEquipped(true);
            pc.EquipItem(peer);
        }
        await(() -> pc.inventory.ticks(peer) >= 1, "elapsed old object's deadline");
        check(pc.inventory.ticks(previous) == 0 && pc.inventory.ticks(replacement) == 0
                && previous.getRemainingTime() == TIMED_SECONDS && replacement.getRemainingTime() == TIMED_SECONDS,
                "stale timer could not spend time on a replacement with the same object ID");
        check(startTimer(pc, replacement), "valid replacement can register its own timer");
        await(() -> pc.inventory.ticks(replacement) == 1, "replacement's own timer ticked");
        pc.UnequipItem(peer);
        replacement.setEquipped(false);
        pc.stopEquipmentTimer();
    }

    private static void retryRejectedDeletion(Player pc, CUserSocket socket) throws Exception {
        var expired = item(30, 1, 3, 10);
        var peer = item(30, TIMED_SECONDS, 4, 0);
        pc.inventory.loadItems(List.of(expired, peer));
        int previousDeletes = pc.inventory.deletes.get();
        pc.inventory.rejectDeleteFor = expired;
        synchronized (socket) {
            pc.EquipItem(expired);
            pc.EquipItem(peer);
        }
        await(() -> pc.inventory.rejectedDeletes.get() == 1 && pc.inventory.ticks(peer) >= 1,
                "peer tick continued after rejected expiry persistence admission");
        check(pc.inventory.GetByServerID(expired.getId()) == expired && expired.isEquipped()
                && pc.getMaxHp() == 110 && expired.getRemainingTime() == 1,
                "failed persistence admission did not apply partial expiry");
        await(() -> pc.inventory.GetByServerID(expired.getId()) == null, "failed expiry was retried");
        check(pc.inventory.deletes.get() == previousDeletes + 1 && !expired.isEquipped()
                && pc.getMaxHp() == 100 && pc.inventory.ticks(expired) == 0,
                "retried deletion removed bonus once and never decremented below one");
        pc.inventory.rejectDeleteFor = null;
        pc.UnequipItem(peer);
    }

    private static void rejectRearmWithoutLeavingBonuses(Player pc) throws Exception {
        var ordinary = item(0, 0, 2, 3);
        var first = item(30, TIMED_SECONDS, 3, 5);
        var peer = item(30, TIMED_SECONDS, 4, 7);
        pc.inventory.loadItems(List.of(ordinary, first, peer));
        var wheel = ownerWheel(pc);
        pc.inventory.rejectRearm = first;
        try {
            pc.EquipItem(ordinary);
            pc.EquipItem(first);
            Thread.sleep(350);
            pc.EquipItem(peer);
            check(pc.getMaxHp() == 115, "ordinary and timed bonuses applied");
            await(() -> pc.inventory.ticks(first) == 1 && !first.isEquipped() && !peer.isEquipped()
                            && pc.getMaxHp() == 103,
                    "rearm rejection retired both timed items");
            check(ordinary.isEquipped() && pc.getMaxHp() == 103 && pc.inventory.ticks(peer) == 0
                    && first.getRemainingTime() == TIMED_SECONDS - 1 && peer.getRemainingTime() == TIMED_SECONDS,
                    "rearm failure preserved untimed bonus and each timed item's remaining duration");
        } finally {
            pc.inventory.rejectRearm = null;
            setWheelClosed(wheel, false);
        }
        pc.EquipItem(first);
        check(first.isEquipped(), "timed equipment can register again after admission recovers");
        await(() -> pc.inventory.ticks(first) == 2, "recovered timer resumed from saved remaining time");
        pc.UnequipItem(first);
        pc.UnequipItem(ordinary);
    }

    private static void manyItems(Player pc, CUserSocket socket, boolean baseline) throws Exception {
        var items = new ArrayList<L1ItemInstance>(LOAD_ITEMS);
        for (int i = 0; i < LOAD_ITEMS; i++) items.add(item(500, 500, 3, 0));
        pc.inventory.loadItems(items);
        long timersBefore = histogramTimerCount();
        long collectionsBefore = collectionCount();
        int gateStart = pc.ownerGateAttempts.get();
        pc.measureOwnerCpu = THREAD_CPU.isCurrentThreadCpuTimeSupported() && THREAD_CPU.isThreadCpuTimeEnabled();
        long armedAt;
        long timerObjects;
        long wheelNodes;
        synchronized (socket) {
            armedAt = System.nanoTime();
            for (var item : items) {
                // Deconstrain physical armor slots for a controlled same-character load.
                item.setEquipped(true);
                check(startTimer(pc, item), "many-item timer admission");
            }
            wheelNodes = wheelTimerCount(pc);
            timerObjects = histogramTimerCount() - timersBefore;
        }
        await(() -> items.stream().allMatch(item -> pc.inventory.ticks(item) == 1), "all timed load items ticked once");
        if (pc.measureOwnerCpu) {
            await(() -> pc.measuredGateCompletions.get() == pc.ownerGateAttempts.get() - gateStart,
                    "owner completed its first-tick inventory scopes");
            pc.measureOwnerCpu = false;
        }
        long lastUpdate = items.stream().mapToLong(pc.inventory::firstTick).max().orElseThrow();
        int gateAttempts = pc.ownerGateAttempts.get() - gateStart;
        long collections = collectionCount() - collectionsBefore;
        pc.stopEquipmentTimer();
        for (var item : items) check(pc.inventory.value(item) == 499, "one second decreased per item");
        System.out.printf("timed_items=%d timer_objects=%d wheel_nodes=%d owner_gate_attempts=%d"
                        + " owner_gate_cpu_us=%.1f gc_collections=%d all_first_ticks_ms=%.1f%n",
                LOAD_ITEMS, timerObjects, wheelNodes, gateAttempts, pc.measuredGateCpuNanos / 1_000.0,
                collections, (lastUpdate - armedAt) / 1_000_000.0);
        if (baseline) {
            check(timerObjects == LOAD_ITEMS && wheelNodes == LOAD_ITEMS && gateAttempts == LOAD_ITEMS,
                    "baseline used one timer, wheel node and gate acquisition per item");
        } else {
            check(timerObjects <= 1 && wheelNodes == 1 && gateAttempts < LOAD_ITEMS,
                    "shared timer replaces per-item objects, wheel nodes and gate acquisitions");
        }
    }

    private static long histogramTimerCount() throws Exception {
        String histogram = (String) ManagementFactory.getPlatformMBeanServer().invoke(
                new ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
                new Object[] { new String[] { "-all" } }, new String[] { String[].class.getName() });
        String timerClass = CEquipmentTimer.class.getName();
        for (String row : histogram.split("\n")) {
            String[] columns = row.trim().split("\\s+");
            if (columns.length >= 4 && timerClass.equals(columns[3])) return Long.parseLong(columns[1]);
        }
        return 0;
    }

    private static long collectionCount() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(collector -> collector.getCollectionCount()).filter(count -> count >= 0).sum();
    }

    private static long wheelTimerCount(Player pc) throws Exception {
        Object wheel = ownerWheel(pc);
        int count = 0;
        synchronized (wheel) {
            for (Object head : (Object[]) field(wheel.getClass(), "buckets").get(wheel)) {
                for (Object slot = head; slot != null; slot = field(slot.getClass(), "next").get(slot)) {
                    Object[] entries = (Object[]) field(slot.getClass(), "entries").get(slot);
                    for (Object node : entries) {
                        if (node == null) continue;
                        Object payload = field(node.getClass(), "payload").get(node);
                        if (!(payload instanceof CEquipmentTimer)) continue;
                        if (payload instanceof CIOThreadCallback.WheelTask task) {
                            if (!task.isCancelled()) count++;
                        } else {
                            long generation = field(node.getClass(), "l0").getLong(node);
                            if (generation != 0 && generation == field(payload.getClass(), "pendingGeneration").getLong(payload))
                                count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    private static Object ownerWheel(L1PcInstance pc) throws ReflectiveOperationException {
        var cio = CIOThreadCallback.getInstance();
        Object[] shards = (Object[]) field(CIOThreadCallback.class, "shards").get(cio);
        Object shard = shards[cio.ownerShardIndex(pc)];
        return field(shard.getClass(), "threadLocalTimer").get(shard);
    }

    private static void setWheelClosed(Object wheel, boolean closed) throws ReflectiveOperationException {
        synchronized (wheel) { field(wheel.getClass(), "closed").setBoolean(wheel, closed); }
    }

    private static CUserSocket accept(CIOServer server, Socket peer) throws Exception {
        peer.connect(server.localAddress());
        peer.setSoTimeout(3000);
        var wire = new DataInputStream(peer.getInputStream());
        int greeting = wire.readUnsignedByte() | wire.readUnsignedByte() << 8;
        check(greeting > 2 && wire.readNBytes(greeting - 2).length == greeting - 2, "real socket greeted");
        synchronized (server) {
            return (CUserSocket) ((Set<?>) field(CIOServer.class, "sockets").get(server)).iterator().next();
        }
    }

    private static L1ItemInstance item(int maximum, int remaining, int slot, int hp) {
        var template = new L1Armor();
        int id = nextId++;
        template.setItemId(id - FIRST_OBJECT_ID + 830000);
        template.setName("Duration fixture " + id);
        template.setType2(2);
        template.setType(slot);
        template.set_addhp(hp);
        template.setMaxUseTime(maximum);
        var item = new L1ItemInstance(template, 1);
        item.setId(id);
        item.setRemainingTime(remaining);
        item.getLastStatus().updateAll();
        return item;
    }

    private static void bindTimerEntryPoint() throws ReflectiveOperationException {
        try {
            timerStart = L1PcInstance.class.getMethod("startEquipmentTimer", L1ItemInstance.class);
            playerStartsTimer = true;
        } catch (NoSuchMethodException baseline) {
            timerStart = L1ItemInstance.class.getMethod("startEquipmentTimer", L1PcInstance.class);
        }
    }

    private static boolean startTimer(Player pc, L1ItemInstance item) {
        try {
            return (boolean) (playerStartsTimer ? timerStart.invoke(pc, item) : timerStart.invoke(item, pc));
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("fixture could not invoke timed equipment registration", failure);
        }
    }

    private static void prepareWorld() throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        var maps = (MapsTable) unsafe.allocateInstance(MapsTable.class);
        field(MapsTable.class, "_maps").set(maps, Map.of());
        field(MapsTable.class, "_instance").set(null, maps);
        Config.STANDBY_SERVER = false;
        Config.MAX_ONLINE_USERS = 8;
        CPacketFilter.getInstance().load();
        Field pool = field(DatabaseFactory.class, "DATABASE_POOL");
        try (var definitions = new HikariDataSource() {
            @Override public Connection getConnection() {
                return emptyQuery(Connection.class, "prepareStatement", emptyQuery(PreparedStatement.class,
                        "executeQuery", emptyQuery(ResultSet.class, "next", false)));
            }
        }) {
            pool.set(null, definitions);
            CObjectDB.LoadSetItem();
        } finally {
            pool.set(null, null);
        }
    }

    private static <T> T emptyQuery(Class<T> type, String operation, Object value) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (obj, method, args) -> {
            if (method.getName().equals(operation)) return value;
            if (method.getName().equals("close")) return null;
            throw new UnsupportedOperationException(method.toString());
        }));
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void await(BooleanSupplier ready, String message) throws InterruptedException {
        long deadline = System.nanoTime() + 4_000_000_000L;
        while (!ready.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(5);
        check(ready.getAsBoolean(), message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Player extends L1PcInstance {
        final FixtureInventory inventory = new FixtureInventory(this);
        final AtomicInteger ownerGateAttempts = new AtomicInteger();
        final AtomicInteger measuredGateCompletions = new AtomicInteger();
        volatile boolean measureOwnerCpu;
        private long gateStartedCpuNanos = -1;
        long measuredGateCpuNanos;

        @Override public CUserInventory getInventory() { return inventory; }

        @Override public boolean tryBeginItemTransfer() {
            boolean owner = CIOThreadCallback.currentShardIndex() >= 0;
            long started = owner && measureOwnerCpu ? THREAD_CPU.getCurrentThreadCpuTime() : -1;
            if (owner) ownerGateAttempts.incrementAndGet();
            boolean admitted = super.tryBeginItemTransfer();
            if (started >= 0 && admitted) gateStartedCpuNanos = started;
            return admitted;
        }

        @Override public void endItemTransfer() {
            try {
                super.endItemTransfer();
            } finally {
                if (CIOThreadCallback.currentShardIndex() >= 0 && gateStartedCpuNanos >= 0) {
                    measuredGateCpuNanos += THREAD_CPU.getCurrentThreadCpuTime() - gateStartedCpuNanos;
                    gateStartedCpuNanos = -1;
                    measuredGateCompletions.incrementAndGet();
                }
            }
        }
    }

    private static final class FixtureInventory extends CUserInventory {
        private final Map<L1ItemInstance, Tick> updates = new ConcurrentHashMap<>();
        final AtomicInteger deletes = new AtomicInteger();
        final AtomicInteger rejectedDeletes = new AtomicInteger();
        volatile L1ItemInstance rejectDeleteFor;
        volatile L1ItemInstance rejectRearm;

        FixtureInventory(Player pc) { super(pc); }

        int ticks(L1ItemInstance item) { return updates.getOrDefault(item, Tick.NONE).count(); }
        int value(L1ItemInstance item) { return updates.getOrDefault(item, Tick.NONE).remaining(); }
        long firstTick(L1ItemInstance item) { return updates.getOrDefault(item, Tick.NONE).firstNanos(); }

        synchronized void replaceFixtureObject(L1ItemInstance old, L1ItemInstance replacement) {
            // Publish the replacement without cancelling the old timer so its identity check must run.
            _items.Pop(old);
            loadItems(List.of(replacement));
        }

        @Override public void updateItem(L1ItemInstance item, int column) {
            super.updateItem(item, column);
            if (column == COL_REMAINING_TIME) {
                check(CIOThreadCallback.currentShardIndex() == getOwner().getNetConnection().affinityShard(),
                        "remaining-time update executed on the actual connection owner");
                updates.compute(item, (key, previous) -> new Tick(previous == null ? 1 : previous.count() + 1,
                        item.getRemainingTime(), previous == null ? System.nanoTime() : previous.firstNanos()));
                if (item == rejectRearm) {
                    try { setWheelClosed(ownerWheel(getOwner()), true); }
                    catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
            }
        }

        @Override void persistOwnedItemDelete(L1ItemInstance item) {
            check(Thread.holdsLock(this), "timer used the actual inventory deletion path");
            if (item == rejectDeleteFor && rejectedDeletes.compareAndSet(0, 1))
                throw new RejectedExecutionException("fixture rejects one expiry admission");
            deletes.incrementAndGet();
        }
    }

    private record Tick(int count, int remaining, long firstNanos) {
        static final Tick NONE = new Tick(0, 0, 0);
    }
}
