package l1j.server.server.model.character.companion.instance;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.hash.TIntHashSet;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.storage.CacheD;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.SC_UPDATE_INVENTORY_NOTI;

/** Pet metadata is lazy, while the primitive transfer guard remains authoritative.
 * No SQL is executed by is_companion_oblivion (including inside transfer locks).
 * A stripe monitor protects publication only; JDBC runs outside it.
 */
public final class CPetDB {
    private static final int STRIPES = 32;
    private static final int IDLE_PER_STRIPE = 64;
    private static volatile Stripe[] stripes;
    private static final CPetDB MISSING = new CPetDB(null, 0, 0, true, false, false, 0, null, 0, 0);
    public static final CPetDB UNAVAILABLE = new CPetDB(null, 0, 0, false, false, false, 0, null, 0, 0);

    private static final class Stripe {
        final TIntHashSet bound = new TIntHashSet();
        // Existence is independent of the transfer flag. Missing rows for known
        // necklaces must never be treated as a fresh pet after an uncertain write.
        final TIntHashSet known = new TIntHashSet();
        final TIntHashSet pending = new TIntHashSet();
        final TIntHashSet uncertain = new TIntHashSet();
        final TIntObjectHashMap<CPetDB> active = new TIntObjectHashMap<>();
        final LinkedHashMap<Integer, CPetDB> idle = new LinkedHashMap<>(16, 0.75f, true);
        final TIntHashSet recovering = new TIntHashSet();
        long retryAfterNanos;

        CPetDB cached(int id) {
            CPetDB value = active.get(id);
            if (value != null) return value;
            if (pending.contains(id) || uncertain.contains(id)) return UNAVAILABLE;
            return idle.get(id);
        }
        void remember(int id, CPetDB value) {
            idle.put(id, value);
            if (idle.size() > IDLE_PER_STRIPE) idle.pollFirstEntry();
        }
    }

    private static Stripe stripe(Stripe[] table, int id) {
        int hash = id * 0x9e3779b9;
        return table[(hash ^ (hash >>> 16)) & (STRIPES - 1)];
    }

    /** Bootstrap only the transfer-denied IDs, never names or pet instances.
     * Fail startup rather than treating a failed guard load as every pet being tradable.
     */
    public static synchronized void do_load() {
        if (stripes != null) return;
        Stripe[] next = new Stripe[STRIPES];
        for (int i = 0; i < next.length; i++) next[i] = new Stripe();
        try (var connection = DatabaseFactory.getInstance().getConnection();
             var statement = connection.prepareStatement(
                     "SELECT control_object_id, is_oblivion FROM companion_instance");
             var rs = statement.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt(1);
                if (id <= 0) throw new SQLException("Invalid companion control ID: " + id);
                Stripe slot = stripe(next, id);
                slot.known.add(id);
                if (rs.getInt(2) == 0) slot.bound.add(id);
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot initialize companion transfer protection", failure);
        }
        stripes = next;
    }

    /** SQL-free transfer validation. An uncertain state queues at most one
     * reconciliation per necklace in the existing CacheD worker pool. */
    public static boolean is_companion_oblivion(int id) {
        Stripe[] table = stripes;
        if (table == null) return false;
        Stripe slot = stripe(table, id);
        final boolean recover;
        synchronized (slot) {
            if (slot.pending.contains(id) || slot.active.containsKey(id)) return false;
            recover = slot.uncertain.contains(id);
            if (!recover) return !slot.bound.contains(id);
        }
        requestRecovery(id);
        return false; // this attempt never overtakes recovery
    }

    private static CPetDB visible(CPetDB value) { return value == MISSING ? null : value; }

    /** Build the item SELECT used by the existing inventory/warehouse readers.
     * The primary-key LEFT JOIN loads only cards belonging to that owner's
     * loaded items. No second JDBC call, no global detail cache warm-up. */
    public static String itemCardSelect(String table, String ownerColumn) {
        return "SELECT i.*, p.object_id AS pet_object_id, p.is_oblivion AS pet_oblivion, "
                + "p.current_hp AS pet_hp, p.level AS pet_level, p.companion_name AS pet_name, "
                + "p.elixir_use_count AS pet_elixirs, p.name_changed_count AS pet_name_changes "
                + "FROM " + table + " i LEFT JOIN companion_instance p ON p.control_object_id=i.id "
                + "WHERE i." + ownerColumn + "=?";
    }

    /** Called only by the detached item row readers, not packet writers. */
    public static void readItemCard(ResultSet rs, L1ItemInstance item) throws SQLException {
        final int objectId = rs.getInt("pet_object_id");
        if (rs.wasNull()) return;
        if (objectId <= 0) throw new SQLException("Invalid pet object ID: " + item.getId());
        item.SetPetCard(new CPetDB(null, objectId, item.getId(), rs.getInt("pet_oblivion") != 0,
                rs.getInt("pet_hp") <= 0, false, rs.getInt("pet_level"), rs.getString("pet_name"),
                rs.getInt("pet_elixirs"), rs.getInt("pet_name_changes")));
    }

    /** Packet serialization is a pure in-memory read, including when the
     * caller holds an inventory or warehouse lock. An item holds its card
     * for its own loaded lifetime, even after the bounded idle cache evicts it. */
    public static CPetDB get(L1ItemInstance item) {
        int id = item.getId();
        Stripe[] table = stripes;
        if (table == null) return UNAVAILABLE;
        Stripe slot = stripe(table, id);
        synchronized (slot) {
            CPetDB cached = slot.cached(id);
            if (cached != null) {
                if (cached == MISSING) item.SetPetCard(null);
                else if (cached != UNAVAILABLE && !cached.m_is_summoned) item.SetPetCard(cached);
                return visible(cached);
            }
            if (!slot.known.contains(id)) return item.GetPetCard() == null ? null : UNAVAILABLE;
            CPetDB loaded = item.GetPetCard();
            if (loaded == null || loaded.m_control_object_id != id
                    || slot.bound.contains(id) == loaded.m_is_oblivion) return UNAVAILABLE;
            return loaded;
        }
    }

    /** Claim the exact uncertain ID. JDBC runs outside the stripe monitor.
     * A locking read waits for an ambiguous prior COMMIT to settle. Never
     * create a row or replay the old write from this reconciliation path. */
    private static boolean claimRecovery(Stripe slot, int id, boolean respectBackoff) {
        synchronized (slot) {
            if (!slot.uncertain.contains(id) || slot.pending.contains(id)
                    || slot.active.containsKey(id) || slot.recovering.contains(id)) return false;
            if (respectBackoff && slot.retryAfterNanos != 0L
                    && System.nanoTime() - slot.retryAfterNanos < 0L) return false;
            return slot.recovering.add(id);
        }
    }

    private static void requestRecovery(int id) {
        Stripe slot = stripe(stripes, id);
        if (!claimRecovery(slot, id, true)) return;
        try {
            CacheD.getInstance().submitDbJobOrdered(id, () -> reconcile(slot, id, null));
        } catch (RuntimeException failure) {
            synchronized (slot) {
                slot.recovering.remove(id);
                slot.retryAfterNanos = System.nanoTime() + 1_000_000_000L;
            }
            DatabaseFactory.logOperationFailure(CPetDB.class, "requestRecovery", failure);
        }
    }

    /** Explicit necklace use can recover without a restart. A successful
     * recovery is a separate action; the next click follows the usual summon path. */
    public static boolean needsRecovery(int id) {
        Stripe[] table = stripes;
        if (table == null) return false;
        Stripe slot = stripe(table, id);
        synchronized (slot) { return slot.uncertain.contains(id); }
    }

    public static boolean recover(L1ItemInstance item, L1PcInstance owner) {
        int id = item.getId();
        Stripe slot = stripe(stripes, id);
        if (!claimRecovery(slot, id, false)) return false;
        boolean ok = reconcile(slot, id, item);
        if (ok && owner != null && owner.getInventory() != null
                && owner.getInventory().GetByServerID(id) == item) {
            CPetDB card = get(item);
            if (card != null && card != UNAVAILABLE) sendNotice(owner, id, card);
        }
        return ok;
    }

    private static boolean reconcile(Stripe slot, int id, L1ItemInstance item) {
        boolean ok = false;
        try {
            CPetDB loaded;
            try (var connection = DatabaseFactory.getInstance().getConnection(250L)) {
                connection.setAutoCommit(false);
                try {
                    try (var statement = connection.prepareStatement("SELECT object_id, control_object_id, current_hp, "
                             + "is_oblivion, level, companion_name, elixir_use_count, name_changed_count "
                             + "FROM companion_instance WHERE control_object_id=? FOR UPDATE")) {
                        statement.setQueryTimeout(2);
                        statement.setInt(1, id);
                        try (var rs = statement.executeQuery()) {
                            loaded = rs.next() ? fromRow(rs) : MISSING;
                            if (loaded != MISSING && (loaded.m_control_object_id != id || loaded.m_object_id <= 0 || rs.next()))
                                throw new SQLException("Invalid companion necklace: " + id);
                        }
                    }
                    connection.commit();
                } catch (SQLException | RuntimeException | Error failure) {
                    try { connection.rollback(); }
                    catch (SQLException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                    try { DatabaseFactory.discardConnection(connection); }
                    catch (SQLException | RuntimeException discardFailure) { failure.addSuppressed(discardFailure); }
                    throw failure;
                }
            }
            // The old actor must have been fully detached before any recovery.
            if (loaded != MISSING && CWorld.getInstance().findObject(loaded.m_object_id) != null) return false;
            L1ItemInstance worldItem = CWorld.getInstance().findObject(id) instanceof L1ItemInstance found ? found : null;
            synchronized (slot) {
                if (!slot.uncertain.contains(id) || slot.pending.contains(id) || slot.active.containsKey(id)) return false;
                if (loaded == MISSING && slot.known.contains(id)) return false;
                if (loaded == MISSING || loaded.m_is_oblivion) slot.bound.remove(id);
                else slot.bound.add(id);
                if (loaded != MISSING) slot.known.add(id);
                if (item != null && item.getId() == id) item.SetPetCard(visible(loaded));
                if (worldItem != null && worldItem.getId() == id) worldItem.SetPetCard(visible(loaded));
                slot.remember(id, loaded);
                slot.uncertain.remove(id);
                ok = true;
                return true;
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CPetDB.class, "reconcile", failure);
            return false;
        } finally {
            synchronized (slot) {
                slot.recovering.remove(id);
                if (ok) slot.retryAfterNanos = 0L;
                if (!ok) slot.retryAfterNanos = System.nanoTime() + 1_000_000_000L;
            }
        }
    }

    /** Reserve before the full row query. No new owner may open the same necklace
     * until this admission is completed or cancelled. */
    public static boolean beginSummon(int id) {
        Stripe[] table = stripes;
        if (table == null) return false;
        Stripe slot = stripe(table, id);
        synchronized (slot) {
            if (slot.active.containsKey(id) || slot.uncertain.contains(id) || !slot.pending.add(id)) return false;
            slot.idle.remove(id);
            return true;
        }
    }

    public static boolean mayCreate(int id) {
        Stripe slot = stripe(stripes, id);
        synchronized (slot) {
            return slot.pending.contains(id) && !slot.known.contains(id) && !slot.bound.contains(id) && !slot.uncertain.contains(id);
        }
    }

    public static void cancelSummon(int id, boolean uncertain) {
        Stripe slot = stripe(stripes, id);
        synchronized (slot) {
            if (!slot.pending.remove(id)) return;
            if (uncertain) slot.uncertain.add(id);
            slot.idle.remove(id);
        }
    }

    /** Durable binding is recorded before the actor can enter the world. */
    public static void confirmBound(int id) {
        Stripe slot = stripe(stripes, id);
        synchronized (slot) {
            if (!slot.pending.contains(id)) throw new IllegalStateException("Missing summon admission: " + id);
            slot.known.add(id);
            slot.bound.add(id);
        }
    }

    /** Publish after successful initial creation or a successful existing-row load. */
    public static void activate(L1CompanionInstance instance) {
        int id = instance.get_control_object_id();
        CPetDB snapshot = fromInstance(instance, true);
        Stripe slot = stripe(stripes, id);
        synchronized (slot) {
            if (!slot.pending.remove(id) || slot.active.containsKey(id))
                throw new IllegalStateException("Companion summon admission lost: " + id);
            slot.active.put(id, snapshot);
            slot.known.add(id);
            slot.bound.add(id);
            slot.idle.remove(id);
        }
    }

    /** Replace immutable card data; a delayed callback from a removed instance
     * cannot republish an active entry or clear the transfer guard. */
    public static CPetDB update_cache(L1CompanionInstance instance, boolean summoned) {
        if (!summoned) throw new IllegalArgumentException("Use finishRemoval for companion retirement");
        int id = instance.get_control_object_id();
        Stripe slot = stripe(stripes, id);
        synchronized (instance) {
            CPetDB snapshot;
            synchronized (slot) {
                CPetDB current = slot.active.get(id);
                if (current == null || current.source != instance) return current;
                snapshot = fromInstance(instance, true);
                slot.active.put(id, snapshot);
            }
            sendNotice(instance.get_master(), id, snapshot);
            return snapshot;
        }
    }

    /** Retire only this exact instance after persistence and world detachment.
     * On an uncertain write, keep a compact fail-closed marker, not a live NPC.
     */
    public static void finishRemoval(L1CompanionInstance instance, L1PcInstance master, boolean saved) {
        int id = instance.get_control_object_id();
        // If world retirement failed, retain the active guard. Recovery must
        // not reopen a second actor or a transferable necklace.
        if (CWorld.getInstance().findObject(instance.getId()) == instance) return;
        CPetDB snapshot = fromInstance(instance, false);
        L1ItemInstance item = master == null || master.getInventory() == null ? null : master.getInventory().GetByServerID(id);
        Stripe slot = stripe(stripes, id);
        synchronized (slot) {
            CPetDB current = slot.active.get(id);
            if (current == null || current.source != instance) return;
            slot.active.remove(id);
            slot.idle.remove(id);
            // Keep the same ID reserved until the old-instance notice has
            // been queued. A new summon must not overtake that notice.
            slot.pending.add(id);
        }
        try {
            sendNotice(master, id, saved ? snapshot : UNAVAILABLE);
        } finally {
            synchronized (slot) {
                if (saved) {
                    if (item != null && item.getId() == id) item.SetPetCard(snapshot);
                    if (snapshot.m_is_oblivion) slot.bound.remove(id);
                    else slot.bound.add(id);
                    slot.remember(id, snapshot);
                } else {
                    if (item != null && item.getId() == id) item.SetPetCard(null);
                    slot.uncertain.add(id);
                    slot.bound.add(id);
                }
                slot.pending.remove(id);
            }
        }
    }

    private static void sendNotice(L1PcInstance master, int id, CPetDB value) {
        try { SC_UPDATE_INVENTORY_NOTI.send_companion_control_item(master, id, value); }
        catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(CPetDB.class, "sendNotice", failure);
        }
    }

    private static CPetDB fromRow(ResultSet rs) throws SQLException {
        return new CPetDB(null, rs.getInt("object_id"), rs.getInt("control_object_id"),
                rs.getInt("is_oblivion") != 0, rs.getInt("current_hp") <= 0, false,
                rs.getInt("level"), rs.getString("companion_name"), rs.getInt("elixir_use_count"),
                rs.getInt("name_changed_count"));
    }
    private static CPetDB fromInstance(L1CompanionInstance instance, boolean summoned) {
        return new CPetDB(summoned ? instance : null, instance.getId(), instance.get_control_object_id(),
                summoned ? false : instance.get_is_oblivion(), instance.isDead(), summoned,
                instance.getLevel(), instance.getName(), instance.get_elixir_use_count(), instance.get_name_changed_count());
    }

    private final L1CompanionInstance source; // non-null only in an active entry
    private final int m_object_id, m_control_object_id, m_level, m_elixir_use_count, m_name_changed_count;
    private final boolean m_is_oblivion, m_is_dead, m_is_summoned;
    private final String m_name;
    private CPetDB(L1CompanionInstance source, int objectId, int controlId, boolean oblivion,
            boolean dead, boolean summoned, int level, String name, int elixirs, int nameChanges) {
        this.source = source;
        m_object_id = objectId; m_control_object_id = controlId;
        m_is_oblivion = oblivion; m_is_dead = dead; m_is_summoned = summoned;
        m_level = level; m_name = name; m_elixir_use_count = elixirs; m_name_changed_count = nameChanges;
    }
    public int get_object_id() { return m_object_id; }
    public int get_control_object_id() { return m_control_object_id; }
    public boolean get_is_oblivion() { return m_is_oblivion; }
    public boolean get_is_dead() { return m_is_dead; }
    public boolean get_is_summoned() { return m_is_summoned; }
    public int get_level() { return m_level; }
    public String get_name() { return m_name; }
    public int get_elixir_use_count() { return m_elixir_use_count; }
    public int get_name_changed_count() { return m_name_changed_count; }
}
