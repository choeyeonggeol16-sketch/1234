package l1j.server.server.model.character.combat.statistics;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.statistics.chart.KdaChartScheduler;
import l1j.server.server.model.gametime.CDateTime;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.gametime.CTimeListener;
import l1j.server.server.storage.CacheD;
import l1j.server.server.utils.SQLUtil;

public final class CUserKillDeathDB implements CTimeListener {
    private static final int ORDER_KEY = CacheD.accountOrderKey("$kda-store-global");
    private static final int RETRY_BATCH_SIZE = 64;
    private static final byte ACTIVE = 0;
    private static final byte HELD = 1;
    private static final byte DELETING = 2;
    private static final byte ARCHIVED = 3;
    private static volatile CUserKillDeathDB instance;

    private final ConcurrentHashMap<Integer, CUserKillDeathInfo> records;
    // Only rows rejected before CacheD admission. Admitted rows keep their
    // FIFO position and immutable image until CacheD confirms persistence.
    private final Int2ObjectLinkedOpenHashMap<Row> pendingSaves = new Int2ObjectLinkedOpenHashMap<>();
    private boolean erasing;

    public static CUserKillDeathDB getInstance() {
        CUserKillDeathDB loaded = instance;
        if (loaded != null) return loaded;
        synchronized (CUserKillDeathDB.class) {
            if (instance == null) instance = new CUserKillDeathDB();
            return instance;
        }
    }

    public static CUserKillDeathDB getLoadedInstance() {
        return instance;
    }

    private CUserKillDeathDB() {
        try (var con = DatabaseFactory.getInstance().getConnection();
             var stmt = con.prepareStatement("SELECT objid,name,killing,death,is_chart FROM tb_kda");
             var rows = stmt.executeQuery()) {
            // Preserve the ranking snapshot traversal used for tied records.
            records = new ConcurrentHashMap<>(SQLUtil.calcRows(rows) * 2);
            while (rows.next()) {
                int id = rows.getInt("objid");
                records.put(id, new CUserKillDeathInfo(id, rows.getString("name"),
                        rows.getInt("killing"), rows.getInt("death"), false,
                        "true".equalsIgnoreCase(rows.getString("is_chart"))));
            }
        } catch (SQLException failure) {
            // Never publish an empty registry over existing counters when load fails.
            throw new IllegalStateException("K/D load failed", failure);
        }
    }

    public static int orderKey() { return ORDER_KEY; }

    void startRetry() {
        CGameTime.addRealListener(this, Calendar.SECOND);
    }

    @Override
    public void onSecondChanged(CDateTime time) {
        retryPending();
    }

    public ArrayList<CUserKillDeathInfo> createSnapshot() {
        return new ArrayList<>(records.values());
    }

    public void install(L1PcInstance pc, boolean bot) {
        if (pc == null) return;
        CUserKillDeathInfo record;
        synchronized (this) {
            if (erasing) return;
            int id = pc.getId();
            String name = pc.getName();
            record = records.get(id);
            if (record == null) {
                record = new CUserKillDeathInfo(id, name, 0, 0, bot, true);
                records.put(id, record);
                saveChanged(record, null);
            } else if (record.saveState == ACTIVE && !Objects.equals(record.getName(), name)) {
                record.setName(name);
                saveChanged(record, null);
            }
            pc.setKillDeathInfo(record);
        }
        if (KdaLoadManager.KDA_CHART_RUN && record.isChartView())
            KdaChartScheduler.getInstance().onLoginUser(pc);
    }

    synchronized boolean acceptKill(CUserKillDeathInfo attacker, CUserKillDeathInfo victim, long now) {
        return !erasing && attacker.saveState < DELETING && victim.saveState < DELETING
                && attacker.acceptKillAgainst(victim, now);
    }

    synchronized boolean recordKill(CUserKillDeathInfo attacker, CUserKillDeathInfo victim) {
        if (erasing || attacker.saveState >= DELETING || victim.saveState >= DELETING) return false;
        attacker.incKillCount();
        victim.incDeathCount();
        saveChanged(attacker, attacker.getObjectId() == victim.getObjectId() ? null : victim);
        KdaLoadManager.KDA_TOTAL_PVP++;
        return true;
    }

    public synchronized void setChartView(L1PcInstance pc, boolean shown) {
        CUserKillDeathInfo record = pc.getKillDeathInfo();
        if (!isRegistered(record) || record.saveState >= DELETING || record.isChartView() == shown) return;
        record.setChartView(shown);
        saveChanged(record, null);
    }

    synchronized void resetByGm(CUserKillDeathInfo record) {
        if (!isRegistered(record) || record.saveState != ACTIVE
                || CacheD.getInstance().hasPendingOwnerApply(record.getObjectId()))
            throw new IllegalStateException("K/D record has a pending change");
        record.resetKillDeathCount();
        saveChanged(record, null);
    }

    public synchronized boolean beginPaidReset(CUserKillDeathInfo record) {
        if (!isRegistered(record) || record.isBot() || record.saveState != ACTIVE
                || CacheD.getInstance().hasPendingOwnerApply(record.getObjectId())) return false;
        Row before = new Row(record);
        // Reserve the ordered predecessor before the paid receipt can enter
        // the same lane. This job owns only the K/D lane, not the inventory.
        enqueue(before, null);
        pendingSaves.remove(before.objectId());
        record.saveState = HELD;
        return true;
    }

    public synchronized void finishPaidReset(L1PcInstance owner, CUserKillDeathInfo record,
            int beforeKill, int beforeDeath, boolean resetKill, boolean resetDeath) {
        if (record.saveState != HELD || owner.getKillDeathInfo() != record)
            throw new IllegalStateException("K/D reset owner changed");
        record.applyPaidReset(beforeKill, beforeDeath, resetKill, resetDeath);
        releaseRecord(record, false);
    }

    public synchronized void abortPaidReset(CUserKillDeathInfo record) {
        releaseRecord(record, false);
    }

    public synchronized boolean beginDeathRestore(CUserKillDeathInfo record) {
        return isRegistered(record) && record.getDeathCount() > 0
                && !CacheD.getInstance().hasPendingOwnerApply(record.getObjectId()) && holdRecord(record);
    }

    public synchronized int finishDeathRestore(CUserKillDeathInfo record, boolean restored) {
        if (restored) record.restoreDeathCount();
        releaseRecord(record, restored);
        return record.getDeathCount();
    }

    public synchronized boolean beginRename(int id) {
        CUserKillDeathInfo record = records.get(id);
        return !erasing && (record == null || holdRecord(record));
    }

    public synchronized void finishRename(int id, String name) {
        CUserKillDeathInfo record = records.get(id);
        if (record == null) return;
        if (name != null) record.setName(name);
        releaseRecord(record, false);
    }

    public synchronized boolean beginDelete(int id) {
        CUserKillDeathInfo record = records.get(id);
        if (record == null || erasing) return true;
        if (record.saveState != ACTIVE) return false;
        record.saveState = DELETING;
        return true;
    }

    public synchronized void finishDelete(int id, boolean committed) {
        CUserKillDeathInfo record = records.get(id);
        if (record != null && record.saveState == DELETING)
            record.saveState = committed ? ARCHIVED : ACTIVE;
    }

    private boolean holdRecord(CUserKillDeathInfo record) {
        if (record.saveState != ACTIVE) return false;
        record.saveState = HELD;
        record.saveAfterHold = !pendingSaves.isEmpty() && pendingSaves.remove(record.getObjectId()) != null;
        return true;
    }

    private void releaseRecord(CUserKillDeathInfo record, boolean changed) {
        if (record.saveState != HELD) return;
        record.saveState = ACTIVE;
        boolean save = changed || record.saveAfterHold;
        record.saveAfterHold = false;
        if (save) saveChanged(record, null);
    }

    private boolean isRegistered(CUserKillDeathInfo record) {
        return !erasing && record != null && records.get(record.getObjectId()) == record;
    }

    private Row captureChange(CUserKillDeathInfo record) {
        if (!isRegistered(record) || record.isBot()) return null;
        if (record.saveState == HELD) {
            record.saveAfterHold = true;
            return null;
        }
        return record.saveState == ACTIVE ? new Row(record) : null;
    }

    private void saveChanged(CUserKillDeathInfo first, CUserKillDeathInfo second) {
        Row one = captureChange(first);
        Row two = captureChange(second);
        if (one == null) {
            one = two;
            two = null;
        }
        if (one == null) return;
        try {
            enqueue(one, two);
            if (!pendingSaves.isEmpty()) {
                pendingSaves.remove(one.objectId());
                if (two != null) pendingSaves.remove(two.objectId());
            }
        } catch (RejectedExecutionException rejected) {
            pendingSaves.put(one.objectId(), one);
            if (two != null) pendingSaves.put(two.objectId(), two);
        }
    }

    private static void enqueue(Row first, Row second) {
        CacheD.getInstance().submitDbJobRetryOrdered(ORDER_KEY, () -> persistRows(first, second, null));
    }

    private synchronized void retryPending() {
        if (erasing || pendingSaves.isEmpty()) return;
        ArrayList<Row> batch = new ArrayList<>(Math.min(RETRY_BATCH_SIZE, pendingSaves.size()));
        for (Row row : pendingSaves.values()) {
            batch.add(row);
            if (batch.size() == RETRY_BATCH_SIZE) break;
        }
        try {
            CacheD.getInstance().submitDbJobRetryOrdered(ORDER_KEY, () -> persistRows(null, null, batch));
        } catch (RejectedExecutionException rejected) {
            return;
        }
        for (Row row : batch) pendingSaves.remove(row.objectId());
    }

    /** Explicit administrative checkpoint; ordinary kills never touch this scan. */
    synchronized void storeAll() {
        if (erasing) return;
        ArrayList<Row> batch = new ArrayList<>();
        for (CUserKillDeathInfo record : records.values()) {
            if (record.saveState == ACTIVE && !record.isBot()) batch.add(new Row(record));
        }
        if (batch.isEmpty()) return;
        CacheD.getInstance().submitDbJobRetryOrdered(ORDER_KEY, () -> persistRows(null, null, batch));
        for (Row row : batch) pendingSaves.remove(row.objectId());
    }

    /** The terminal server reset owns this lane before it clears the SQL table. */
    public synchronized void eraseAll() {
        if (erasing) return;
        erasing = true;
        try {
            CacheD.getInstance().submitDbJobRetryOrdered(ORDER_KEY, () -> {
                try (var con = DatabaseFactory.getInstance().getConnection();
                     var stmt = con.prepareStatement("DELETE FROM tb_kda")) {
                    stmt.executeUpdate();
                } catch (SQLException failure) {
                    throw new IllegalStateException("K/D reset failed", failure);
                }
                synchronized (this) {
                    records.clear();
                    pendingSaves.clear();
                    KdaLoadManager.KDA_TOTAL_PVP = 0;
                }
            });
        } catch (RejectedExecutionException rejected) {
            erasing = false;
            throw rejected;
        }
    }

    public boolean flushPending(long timeoutMs) {
        for (;;) {
            retryPending();
            synchronized (this) {
                if (erasing || pendingSaves.isEmpty()) return true;
            }
            if (!CacheD.getInstance().flushDbOwner(ORDER_KEY, timeoutMs)) return false;
            // The global lane can be idle while the shared queue is still full.
            // Let the existing CacheD drain release shared admission slots.
            if (!CacheD.getInstance().drainBeforeOwnerShutdown(timeoutMs)) return false;
        }
    }

    private record Row(int objectId, String name, int killCount, int deathCount, boolean chartView) {
        Row(CUserKillDeathInfo record) {
            this(record.getObjectId(), record.getName(), record.getKillCount(),
                    record.getDeathCount(), record.isChartView());
        }

        void addTo(PreparedStatement stmt) throws SQLException {
            stmt.setInt(1, objectId);
            stmt.setString(2, name);
            stmt.setInt(3, killCount);
            stmt.setInt(4, deathCount);
            stmt.setString(5, chartView ? "true" : "false");
            stmt.addBatch();
        }
    }

    private static void persistRows(Row first, Row second, ArrayList<Row> batch) {
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement stmt = con.prepareStatement(
                        "INSERT INTO tb_kda (objid,name,killing,death,is_chart) VALUES (?,?,?,?,?) "
                      + "ON DUPLICATE KEY UPDATE name=VALUES(name),killing=VALUES(killing),"
                      + "death=VALUES(death),is_chart=VALUES(is_chart)")) {
                    if (batch != null) {
                        for (Row row : batch) row.addTo(stmt);
                    } else {
                        first.addTo(stmt);
                        if (second != null) second.addTo(stmt);
                    }
                    stmt.executeBatch();
                }
                con.commit();
            } catch (SQLException | RuntimeException failure) {
                try { con.rollback(); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("K/D snapshot save failed", failure);
        }
    }
}
