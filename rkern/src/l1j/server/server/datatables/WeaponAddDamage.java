package l1j.server.server.datatables;

import java.util.logging.Level;
import java.util.logging.Logger;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;

import l1j.server.server.model.item.ItemScript;
import l1j.server.server.templates.L1Weapon;

/** Hidden PvP weapon adjustments from one immutable script snapshot. */
public final class WeaponAddDamage {
    private static final Logger LOG = Logger.getLogger(WeaponAddDamage.class.getName());
    private static volatile WeaponAddDamage instance;

    private final int[] itemIds;
    private final long[] packedBonuses;
    private final int mask;
    private final int entryCount;
    private final int hitCount;
    private final int damageCount;

    private WeaponAddDamage(Int2LongOpenHashMap rows) {
        int hits = 0;
        int damages = 0;
        int nonzero = 0;
        for (var values = rows.values().iterator(); values.hasNext();) {
            final long packed = values.nextLong();
            if ((int) (packed >> 32) != 0) hits++;
            if ((int) packed != 0) damages++;
            if (packed != 0L) nonzero++;
        }

        final int capacity = HashCommon.arraySize(nonzero, 0.5f);
        itemIds = new int[capacity];
        packedBonuses = new long[capacity];
        mask = capacity - 1;
        for (Int2LongMap.Entry row : rows.int2LongEntrySet()) {
            final long packed = row.getLongValue();
            if (packed == 0L) continue;
            final int id = row.getIntKey();
            int index = slot(id, mask);
            while (itemIds[index] != 0) index = (index + 1) & mask;
            itemIds[index] = id;
            packedBonuses[index] = packed;
        }
        entryCount = rows.size();
        hitCount = hits;
        damageCount = damages;
    }

    private static WeaponAddDamage load() {
        final CObjectDB.ItemData templates = CObjectDB.LoadItem();
        return ItemScript.load("weapon-damage.txt", "rkern.weapon.damage", (source, reader) -> {
            final Int2LongOpenHashMap rows = new Int2LongOpenHashMap();
            ItemScript.readRows(source, reader, fields -> {
                ItemScript.requireFields(fields, 3);
                final int id = Integer.parseInt(fields[0]);
                if (id <= 0 || !(templates.getTemplate(id) instanceof L1Weapon))
                    throw new IllegalArgumentException("Unknown weapon item_id " + id);
                if (rows.containsKey(id))
                    throw new IllegalArgumentException("Duplicate weapon item_id " + id);
                final int hit = Integer.parseInt(fields[1]);
                final int damage = Integer.parseInt(fields[2]);
                rows.put(id, ((long) hit << 32) | (damage & 0xffff_ffffL));
            });
            return new WeaponAddDamage(rows);
        });
    }

    private static int slot(int itemId, int mask) {
        final int hash = itemId * 0x9e3779b9;
        return (hash ^ (hash >>> 16)) & mask;
    }

    public static WeaponAddDamage getInstance() {
        WeaponAddDamage current = instance;
        if (current == null) {
            synchronized (WeaponAddDamage.class) {
                current = instance;
                if (current == null) {
                    current = load();
                    instance = current;
                    LOG.log(Level.INFO, "Loaded {0} PvP weapon adjustment rows", current.getEntryCount());
                }
            }
        }
        return current;
    }

    /** Retain the last published snapshot when the new script cannot be loaded. */
    public static synchronized boolean reload() {
        try {
            instance = load();
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.SEVERE, "PvP weapon adjustment script reload failed; previous snapshot retained", failure);
            return false;
        }
    }

    /** High 32 bits = signed PvP hit bonus, low 32 bits = signed PvP damage bonus. */
    public long getPvpStatsPacked(int itemId) {
        if (itemId <= 0) return 0L;
        int index = slot(itemId, mask);
        while (true) {
            final int id = itemIds[index];
            if (id == itemId) return packedBonuses[index];
            if (id == 0) return 0L;
            index = (index + 1) & mask;
        }
    }

    public int getEntryCount() {
        return entryCount;
    }

    public int getNonZeroHitCount() {
        return hitCount;
    }

    public int getNonZeroDamageCount() {
        return damageCount;
    }
}
