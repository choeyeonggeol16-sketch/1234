// 여러 소지품 변경을 하나의 거래로 묶어 적용하거나 되돌린다.
package l1j.server.server.model.inventory;

import gnu.trove.map.hash.TIntObjectHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemList;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.post.PostUtil;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CCachedItem.ItemSnapshot;
import l1j.server.server.storage.cached.CTransaction;
import l1j.server.server.templates.CItemConstInfo;

public final class CInventoryTransaction implements AutoCloseable, Consumer<Throwable> {
    private static final Logger LOG = Logger.getLogger(CInventoryTransaction.class.getName());
    private static final Entry[] NO_ENTRIES = new Entry[0];
    private static final Comparator<Entry> ROW_ID_ORDER =
            (left, right) -> Integer.compare(left.image.getId(), right.image.getId());
    private static final class Entry {
        final User originalOwner;
        final CItem original;
        final ItemSnapshot before;
        final int rowId;
        User owner;
        CItem image;
        boolean retireEquipped;
        Entry(User pc, CItem item, boolean existing) {
            originalOwner = existing ? pc : null;
            original = existing ? item : null;
            before = existing ? ItemSnapshot.capture(item, pc.getId()) : null;
            rowId = item.getId();
            owner = pc;
            image = existing ? copy(item) : item;
        }
    }
    private final User primary;
    private final InventoryTransactionOwners owners;
    private static final int INDEX_THRESHOLD = 9;
    private Object entries;
    private int entryCount;
    private TIntObjectHashMap<Entry> entryIndex;

    private Entry entryAt(int index) {
        return entryCount == 1 ? (Entry) entries : ((Entry[]) entries)[index];
    }

    private Entry findEntry(int rowId) {
        if (entryCount == 1) {
            Entry e = (Entry) entries;
            return e.rowId == rowId ? e : null;
        }
        if (entryIndex != null) return entryIndex.get(rowId);
        Entry[] rows = (Entry[]) entries;
        for (int i = 0; i < entryCount; i++) {
            Entry e = rows[i];
            if (e.rowId == rowId) return e;
        }
        return null;
    }

    private void addEntry(Entry e) {
        if (findEntry(e.rowId) != null)
            throw new IllegalStateException("Duplicate prepared item row: " + e.rowId);
        if (entryCount == 0) {
            entries = e;
            entryCount = 1;
            return;
        }
        if (entryCount == 1) {
            entries = new Entry[] { (Entry) entries, e };
            entryCount = 2;
            return;
        }
        Entry[] rows = (Entry[]) entries;
        if (entryCount == rows.length) {
            rows = Arrays.copyOf(rows, entryCount << 1);
            entries = rows;
        }
        rows[entryCount++] = e;
        if (entryCount == INDEX_THRESHOLD) {
            entryIndex = new TIntObjectHashMap<>(16);
            for (int i = 0; i < entryCount; i++) entryIndex.put(rows[i].rowId, rows[i]);
        } else if (entryIndex != null) entryIndex.put(e.rowId, e);
    }
    private final CacheD.WarehouseMove move;
    private boolean submitted;
    private boolean closed;
    private boolean invalidated;
    private Runnable failureAction;
    private Runnable failureReplayUnavailable;
    private Runnable durableCommitAction;
    private Runnable terminalFailureAction;
    private CTransaction.Mutation beforeItemWrites;
    private Runnable confirmedRollbackAction;
    private Runnable beforeInventoryReplay;
    private volatile boolean durableCommitted;
    private volatile boolean uncertainFailure;
    private int sqlCount;

    public static CInventoryTransaction beginCharacterStat(User pc) {
        return new CInventoryTransaction(pc);
    }

    private CInventoryTransaction(User pc) {
        primary = Objects.requireNonNull(pc);
        owners = new InventoryTransactionOwners(pc, null, false);
        try {
            var session = owners.session(pc);
            if (session == null || !session.ownsReadyGameSession())
                throw new IllegalStateException("Character stat owner is not in game");
            move = CacheD.beginCharacterStatMove(pc.getId(), pc.getCacheDSessionEpoch());
            move.onError(this);
        } catch (RuntimeException | Error failure) {
            owners.release();
            throw failure;
        }
    }

    public static CInventoryTransaction begin(User pc, int resourceKey) {
        return new CInventoryTransaction(pc, null, resourceKey, false);
    }
    public static CInventoryTransaction begin(User pc, int resourceKey, int[] recipientKeys) {
        return new CInventoryTransaction(pc, null, resourceKey, false,
                Objects.requireNonNull(recipientKeys, "recipientKeys"), false);
    }

    public static CInventoryTransaction beginOrderedResource(User pc, int resourceKey, int... additionalKeys) {
        return new CInventoryTransaction(pc, null, resourceKey, false,
                Objects.requireNonNull(additionalKeys, "additionalKeys"), true);
    }
    public static CInventoryTransaction begin(User first, User second) {
        if (second == null || first == second) throw new IllegalArgumentException("Distinct participants required");
        return new CInventoryTransaction(first, second, second.getId(), false);
    }
    public static CInventoryTransaction beginParty(User[] participants) {
        if (participants == null || participants.length < 3)
            throw new IllegalArgumentException("Dungeon party requires at least three owners");
        return beginParty(participants[0], participants);
    }
    public static CInventoryTransaction beginParty(User coordinator, User[] participants) {
        return new CInventoryTransaction(coordinator, participants);
    }
    private CInventoryTransaction(User coordinator, User[] participants) {
        primary = Objects.requireNonNull(coordinator);
        owners = new InventoryTransactionOwners(primary, participants);
        int second = 0;
        int[] more = new int[participants.length - 2];
        int index = 0;
        for (User participant : participants) {
            if (participant == primary) continue;
            if (second == 0) second = participant.getId();
            else more[index++] = participant.getId();
        }
        try {
            move = CacheD.beginEconomyMove(primary.getId(), second, more);
            move.onError(this);
        } catch (RuntimeException | Error failure) {
            owners.release();
            throw failure;
        }
    }

    static CInventoryTransaction beginTrade(CTrade trade, User first, User second) {
        if (trade == null || first == null || second == null || !trade.ReadyForCommit(first, second))
            throw new IllegalStateException("Unconfirmed trade relation");
        return new CInventoryTransaction(first, second, second.getId(), true);
    }
    private CInventoryTransaction(User first, User second, int resourceKey, boolean trade) {
        this(first, second, resourceKey, trade, null);
    }
    private CInventoryTransaction(User first, User second, int resourceKey,
            boolean trade, int[] recipientKeys) {
        this(first, second, resourceKey, trade, recipientKeys, false);
    }
    private CInventoryTransaction(User first, User second, int resourceKey,
            boolean trade, int[] recipientKeys, boolean orderedResource) {
        primary = Objects.requireNonNull(first);
        owners = new InventoryTransactionOwners(first, second, trade);
        try {
            move = orderedResource
                    ? CacheD.beginOrderedEconomyMove(first.getId(), resourceKey, recipientKeys)
                    : recipientKeys == null
                            ? CacheD.beginEconomyMove(first.getId(), resourceKey)
                            : CacheD.beginEconomyMove(first.getId(), resourceKey, recipientKeys);
            move.onError(this);
        } catch (RuntimeException failure) {
            owners.release();
            throw failure;
        }
    }
    private void open() {
        if (closed || submitted || invalidated)
            throw new IllegalStateException("Inventory transaction is closed or invalidated");
    }
    private void owns(User pc) {
        if (!owners.contains(pc)) throw new IllegalArgumentException("Unreserved inventory owner");
    }
    private Entry entry(User pc, CItem item) {
        open(); owns(pc);
        Entry e = findEntry(item.getId());
        if (e != null) {
            if (e.owner != pc || (e.original != item && e.image != item))
                throw new IllegalStateException("Item owner/identity changed while preparing");
            return e;
        }
        if (pc.getInventory().GetByServerID(item.getId()) != item || item.getCount() <= 0)
            throw new IllegalStateException("Stale inventory object");
        e = new Entry(pc,item,true);
        addEntry(e);
        return e;
    }
    public boolean debit(int templateId, int count) { return debit(primary,templateId,count); }
    public boolean debit(CItem item,int count) { return debit(primary,item,count); }
    public boolean debitItem(User pc,CItem item,int count) { return debit(pc,item,count); }
    public boolean debit(User pc,CItem item,int count) {
        if (item == null || count <= 0 || item.isEquipped()) return false;
        if (requiresEntityDeletion(item.getItemId())) return false;
        open(); owns(pc);
        Entry e = findEntry(item.getId());
        if (e == null) {
            if (pc.getInventory().GetByServerID(item.getId()) != item || item.getCount() <= 0)
                throw new IllegalStateException("Stale inventory object");
            if (item.getCount() < count) return false;
        }
        e = entry(pc,item);
        if (e.image.getCount() < count) return false;
        e.image.setCount(e.image.getCount()-count);
        return true;
    }
    public boolean StageDestroyItem(CItem item, int count) {
        if (item == null || count <= 0 || item.isEquipped()) return false;
        if (!requiresEntityDeletion(item.getItemId())) return debit(item, count);
        open();
        if (primary.getInventory().GetByServerID(item.getId()) != item
                || count != item.getCount() || findEntry(item.getId()) != null) return false;
        final int id = item.getId();
        final int template = item.getItemId();
        if (template >= 49016 && template <= 49025) {
            final int receiver = primary.getId();
            requireTables("character_items", "letter", "characters");
            sql(con -> PostUtil.deleteOwnedItemLetter(con, id, receiver));
        } else {
            requireTables("character_items", "spawnlist_furniture");
            sql(con -> {
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT item_obj_id FROM spawnlist_furniture WHERE item_obj_id=? FOR UPDATE")) {
                    ps.setInt(1, id);
                    try (ResultSet rows = ps.executeQuery()) {
                        if (rows.next()) throw new SQLException("Furniture still deployed: " + id);
                    }
                }
            });
        }
        entry(primary, item).image.setCount(0);
        return true;
    }

    public int GetPreparedItemAmount(User pc, CItem item) {
        open(); owns(pc);
        if (item == null || item.isEquipped() || requiresEntityDeletion(item.getItemId())) return 0;
        final Entry e = findEntry(item.getId());
        if (e != null) {
            if (e.owner != pc || (e.original != item && e.image != item))
                throw new IllegalStateException("Item owner/identity changed while preparing");
            return Math.max(0, e.image.getCount());
        }
        if (pc.getInventory().GetByServerID(item.getId()) != item)
            throw new IllegalStateException("Stale inventory object");
        return Math.max(0, item.getCount());
    }

    private static boolean requiresEntityDeletion(int template) {
        return (template >= 49016 && template <= 49025)
                || (template >= 41383 && template <= 41400);
    }
    public boolean debit(User pc,int templateId,int count) {
        return debitMatchingMaterial(pc, templateId, 0, false, count);
    }

    public boolean DebitRecipeMaterial(int templateId, int enchant, int count) {
        return debitMatchingMaterial(primary, templateId, enchant, true, count);
    }

    private boolean debitMatchingMaterial(User pc, int templateId,
            int enchant, boolean matchEnchant, int count) {
        open(); owns(pc);
        if (count <= 0 || requiresEntityDeletion(templateId)) return false;
        long available=0;
        CItem first = null;
        int firstCount = 0;
        final CItem[] candidates = pc.getInventory().GetUnequippedItemListByClassID(templateId);
        for (CItem item : candidates) {
            if (item == null || item.isEquipped() || item.getItemId()!=templateId
                    || (matchEnchant && item.getEnchantLevel() != enchant)) continue;
            Entry e=findEntry(item.getId());
            if (e != null && e.owner != pc) continue;
            int remaining = e == null ? item.getCount() : e.image.getCount();
            if (remaining <= 0) continue;
            if (first == null) { first = item; firstCount = remaining; }
            available += remaining;
            if (available >= count) break;
        }
        if (available < count) return false;
        if (firstCount >= count) return debit(pc, first, count);
        int left=count;
        for (CItem item : candidates) {
            if (left==0) break;
            if (item == null || item.isEquipped() || item.getItemId()!=templateId
                    || (matchEnchant && item.getEnchantLevel() != enchant)) continue;
            Entry e=findEntry(item.getId());
            if (e!=null && e.owner!=pc) continue;
            final int remaining = e == null ? item.getCount() : e.image.getCount();
            if (remaining <= 0) continue;
            final int take = Math.min(left, remaining);
            if (!debit(pc,item,take)) throw new IllegalStateException("Prepared debit changed");
            left-=take;
        }
        return left==0;
    }
    public CItem grant(int template,int count) { return grant(primary,template,count); }
    public CItem grant(User pc,int template,int count) {
        CItemConstInfo definition=CObjectDB.GetItem(template);
        if (definition==null || count<=0 || count>CInventory.MAX_AMOUNT
                || (!definition.isStackable() && count>CUserInventory.MAX_SIZE)) return null;
        CItem image=new CItem(definition,count);
        image.setId(IdFactory.getInstance().nextId());
        image.setBless(definition.getBless());
        image.setIdentified(true);
        initializeNewGrant(image);
        return grantCopyPrepared(pc,image,count,true);
    }
    public CItem grant(CItem image) {
        open();
        if (image == null || image.getCount() <= 0 || image.getCount()>CInventory.MAX_AMOUNT
                || (!image.isStackable() && image.getCount()>CUserInventory.MAX_SIZE)) return null;
        if (!AccessoryEnchantCap.canCreate(image.getItemId(), image.getEnchantLevel())) {
            invalidated = true;
            throw new IllegalArgumentException(AccessoryEnchantCap.NOTICE);
        }
        CItemList.requireDetached(image);
        if (image.getId() > 0 && CWorld.getInstance().findObject(image.getId()) != null)
            throw new IllegalStateException("Reward must be a detached item: " + image.getId());
        CItem prepared=copy(image);initializeNewGrant(prepared);
        return grantCopyPrepared(primary,prepared,prepared.getCount(),true);
    }
    private static void initializeNewGrant(CItem item) {
        item.setChargeCount(item.GetInitialChargeCount(item.getItemId()));
        CItem.InitializeNewItemLifetimeAndFuel(item, true);
    }
    public CItem grantCopy(User pc,CItem image,int count) {
        return grantCopyPrepared(pc,image,count,false);
    }
    private CItem grantCopyPrepared(User pc,CItem image,int count,boolean fresh) {
        open(); owns(pc);
        if (image==null || count<=0 || count>CInventory.MAX_AMOUNT) return null;
        if (!image.isStackable() && count!=1) {
            if (count > CUserInventory.MAX_SIZE) return null;
            CItem last=null;
            for (int i=0;i<count;i++) {
                CItem single=copy(image);single.setCount(1);
                single.setId(IdFactory.getInstance().nextId());
                last=grantCopyPrepared(pc,single,1,true);
                if (last==null) throw new IllegalStateException("Grant capacity exceeded");
            }
            return last;
        }
        CItem prepared=fresh ? image : copy(image);
        prepared.setCount(count);prepared.setEquipped(false);
        if (prepared.get_bless_level()>0) prepared.setBless(0);
        if (prepared.isStackable()) {
            for (int index = 0; index < entryCount; index++) {
                Entry e = entryAt(index);
                if (e.owner==pc && e.image.getCount()>0 && mergeable(e.image,prepared)) {
                    long total=(long)e.image.getCount()+count;
                    if (total>CInventory.MAX_AMOUNT) return null;
                    e.image.setCount((int)total);
                    return e.image;
                }
            }
            final CItem item = findLiveMergeTarget(pc, prepared);
            if (item != null) {
                final long total = (long) item.getCount() + count;
                if (total > CInventory.MAX_AMOUNT) return null;
                final Entry e = entry(pc, item);
                e.image.setCount((int) total);
                return e.image;
            }
        }
        if (prepared.getId()<=0 || findEntry(prepared.getId()) != null)
            prepared.setId(IdFactory.getInstance().nextId());
        Entry added=new Entry(pc,prepared,false);
        addEntry(added);
        return added.image;
    }
    private CItem findLiveMergeTarget(User pc, CItem image) {
        for (CItem item : pc.getInventory().GetItemListByClassID(image.getItemId())) {
            if (item != null && item.getCount() > 0 && findEntry(item.getId()) == null
                    && mergeable(item, image)) return item;
        }
        return null;
    }

    public CItem transfer(User from,CItem item,int count,User to) {
        open(); owns(from); owns(to);
        if (from==to || count<=0 || item==null || item.isEquipped()
                || (!item.isStackable() && count!=1)) throw new IllegalArgumentException("Transfer item/count");
        Entry prepared = findEntry(item.getId());
        if (prepared == null) {
            if (from.getInventory().GetByServerID(item.getId()) != item || item.getCount() <= 0)
                throw new IllegalStateException("Stale inventory object");
            if (item.getCount() < count) throw new IllegalStateException("Insufficient transfer quantity");
        } else {
            if (prepared.owner != from || (prepared.original != item && prepared.image != item))
                throw new IllegalStateException("Item owner/identity changed while preparing");
            if (prepared.image.getCount() < count)
                throw new IllegalStateException("Insufficient transfer quantity");
        }
        Entry e=entry(from,item);
        if (count==e.image.getCount()) {
            boolean merge=false;
            if (e.image.isStackable()) {
                for (int index = 0; index < entryCount; index++) {
                    Entry other = entryAt(index);
                    if (other.owner==to && other.image.getCount()>0 && mergeable(other.image,e.image)) {merge=true;break;}
                }
                if (!merge) merge = findLiveMergeTarget(to, e.image) != null;
            }
            if (!merge) { e.owner=to;return e.image; }
        }
        CItem carry=copy(e.image);carry.setCount(count);
        e.image.setCount(e.image.getCount()-count);
        carry.setId(IdFactory.getInstance().nextId());
        CItem granted=grantCopyPrepared(to,carry,count,true);
        if (granted==null) throw new IllegalStateException("Transfer capacity exceeded");
        return granted;
    }
    public void changeBless(CItem item, int newBless) {
        if (newBless < 0 || newBless > 255) throw new IllegalArgumentException("Invalid item blessing");
        Entry e = entry(primary, item);
        if (e.image.getCount() <= 0) throw new IllegalStateException("Item was consumed by this transaction");
        e.image.setBless(newBless);
    }
    public void uncursedTemplate(CItem item, CItemConstInfo normal) {
        if (item == null || normal == null) throw new IllegalArgumentException("Missing curse conversion item");
        Entry e = entry(primary, item);
        CItemConstInfo cursed = e.image.getItem();
        if (cursed.getBless() != 2 || cursed.getItemId() - 200000 != normal.getItemId()
                || cursed.getType2() != normal.getType2() || cursed.getType() != normal.getType()
                || cursed.getType1() != normal.getType1()
                || e.image.getBless() < 1 || e.image.getCount() <= 0)
            throw new IllegalStateException("Invalid cursed item conversion");
        e.image.setItem(normal);
        e.image.setBless(e.image.getBless() - 1);
    }
    public void changeChargeCount(CItem item, int charge) {
        if (charge < 0) throw new IllegalArgumentException("Negative charge count");
        Entry e = entry(primary, item);
        if (e.image.getCount() <= 0) throw new IllegalStateException("Consumed inventory item");
        e.image.setChargeCount(charge);
    }
    public boolean stageDiceDaggerConsumption(CItem item, int expectedEnchant) {
        open();
        if (item == null || (item.getItemId() != 2 && item.getItemId() != 200002)
                || item.getItem().getType2() != 1 || primary.getWeapon() != item
                || !item.isEquipped() || item.getCount() != 1 || item.getEnchantLevel() != expectedEnchant
                || primary.getInventory().GetByServerID(item.getId()) != item
                || findEntry(item.getId()) != null) return false;
        final Entry target = entry(primary, item);
        if (!target.image.isEquipped() || target.image.getCount() != 1) return false;
        target.retireEquipped = true;
        target.image.setEquipped(false);
        target.image.setCount(0);
        return true;
    }

    public void changeEnchantLevel(CItem item, int expectedLevel, int nextLevel) {
        final long delta = (long) nextLevel - expectedLevel;
        if (delta != -1 && (delta < 1 || delta > 3))
            throw new IllegalArgumentException("Invalid enchant adjustment " + delta);
        final Entry target = enchantTarget(item, expectedLevel);
        if (delta > 0 && !AccessoryEnchantCap.canCreate(item.getItemId(), nextLevel)) {
            invalidated = true;
            throw new IllegalArgumentException(AccessoryEnchantCap.NOTICE);
        }
        target.image.setEnchantLevel(nextLevel);
    }

    public void changeAttributeEnchantLevel(CItem item, int expectedLevel, int nextLevel) {
        if (item == null || item.getItem() == null || item.getItem().getType2() != 1
                || expectedLevel < 0 || expectedLevel > 20 || nextLevel < 0 || nextLevel > 20
                || item.getAttrEnchantLevel() != expectedLevel) {
            invalidated = true;
            throw new IllegalArgumentException("Invalid attribute enchant target/state");
        }
        final Entry target = enchantTarget(item, item.getEnchantLevel());
        if (target.image.getAttrEnchantLevel() != expectedLevel) {
            invalidated = true;
            throw new IllegalStateException("Invalid prepared attribute enchant state");
        }
        target.image.setAttrEnchantLevel(nextLevel);
    }

    public void stageEnchantFailure(CItem item, int expectedLevel, boolean reset) {
        final Entry target = enchantTarget(item, expectedLevel);
        if (!AccessoryEnchantCap.canStrengthen(item.getItemId(), expectedLevel)) {
            invalidated = true;
            throw new IllegalArgumentException(AccessoryEnchantCap.NOTICE);
        }
        target.retireEquipped = target.image.isEquipped();
        target.image.setEquipped(false);
        if (reset) {
            target.image.setEnchantLevel(0);
        } else {
            target.image.setCount(0);
        }
    }

    private Entry enchantTarget(CItem item, int expectedLevel) {
        open();
        if (item == null || item.getItem() == null || item.getEnchantLevel() != expectedLevel
                || (item.getItem().getType2() != 1 && item.getItem().getType2() != 2)) {
            throw new IllegalStateException("Invalid enchant receipt target/state");
        }
        final Entry e = entry(primary, item);
        if (e.image.getCount() <= 0 || e.image.getEnchantLevel() != expectedLevel
                || e.image.getItemId() != item.getItemId()) {
            throw new IllegalStateException("Invalid prepared enchant target/state");
        }
        return e;
    }

    public void identify(CItem item) {
        Entry e = entry(primary, item);
        if (e.image.getCount() <= 0)
            throw new IllegalStateException("Consumed identification target");
        e.image.setIdentified(true);
    }
    public void repairDurability(CItem item) {
        Entry e = entry(primary, item);
        if (e.image.getCount() <= 0 || e.image.getItem().getType2() == 0
                || e.image.get_durability() <= 0)
            throw new IllegalStateException("Item cannot be repaired");
        e.image.set_durability(e.image.get_durability() - 1);
    }
    public void changeRemainingTime(CItem item, int remaining) {
        if (remaining < 0) throw new IllegalArgumentException("Negative remaining time");
        Entry e = entry(primary, item);
        if (e.image.getCount() <= 0) throw new IllegalStateException("Consumed inventory item");
        e.image.setRemainingTime(remaining);
    }
    public void change(CItem item,Consumer<CItem> mutation) { change(primary,item,mutation); }
    public void change(User pc,CItem item,Consumer<CItem> mutation) {
        open(); owns(pc);
        if (item != null && item.isEquipped()) {
            Entry prepared = findEntry(item.getId());
            if ((prepared == null && pc.getInventory().GetByServerID(item.getId()) == item && item.getCount() > 0)
                    || (prepared != null && prepared.owner == pc
                            && (prepared.original == item || prepared.image == item)))
                throw new IllegalArgumentException("Unequip before changing persistent item fields");
        }
        Entry e=entry(pc,item);
        if (item.isEquipped()) throw new IllegalArgumentException("Unequip before changing persistent item fields");
        final int template = e.image.getItemId();
        try {
            mutation.accept(e.image);
            if (e.image.getId() != e.rowId || e.image.getItemId() != template
                    || e.image.getCount() <= 0 || e.image.getCount() > CInventory.MAX_AMOUNT
                    || e.image.isEquipped())
                throw new IllegalStateException("Invalid item field change");
        } catch (RuntimeException | Error failure) {
            invalidated = true;
            throw failure;
        }
    }
    public void sql(CTransaction.Mutation mutation) { open();move.stageWarehouseSql(Objects.requireNonNull(mutation));sqlCount++; }
    public boolean hasChanges() { return sqlCount != 0 || entryCount != 0; }
    public void requireTables(String... tables) {
        String[] names=tables.clone();sql(con->CTransaction.requireTransactionalTables(con,names));
    }
    public void onFailure(Runnable callback) { open();failureAction=callback; }

    public void onFailureReplayUnavailable(Runnable callback) {
        open();
        failureReplayUnavailable = Objects.requireNonNull(callback);
    }

    public void checkBeforeItemWrites(CTransaction.Mutation check) {
        open();
        if (beforeItemWrites != null) throw new IllegalStateException("Duplicate item write check");
        beforeItemWrites = Objects.requireNonNull(check);
    }

    public void onDurableCommit(Runnable callback) {
        open();
        if (durableCommitAction != null) throw new IllegalStateException("Duplicate durable callback");
        durableCommitAction = Objects.requireNonNull(callback);
    }

    public void onConfirmedRollback(Runnable callback) {
        open();
        confirmedRollbackAction = Objects.requireNonNull(callback);
    }

    void beforeInventoryReplay(Runnable callback) {
        open();
        beforeInventoryReplay = Objects.requireNonNull(callback);
    }

    boolean isDurablyCommitted() { return durableCommitted; }
    public boolean isUncertainFailure() { return uncertainFailure; }

    public void onTerminalFailure(Runnable callback) {
        open();
        terminalFailureAction = Objects.requireNonNull(callback);
    }

    public void commit(Runnable afterCommitted) {
        commitInternal(null, afterCommitted, false);
    }

    public void commitAfterInventoryRelease(Runnable afterCommitted) {
        commitInternal(null, afterCommitted, true);
    }

    public void commitAfterInventoryRelease(Runnable publish, Runnable afterCommitted) {
        commitInternal(Objects.requireNonNull(publish), afterCommitted, true);
    }

    private void commitInternal(Runnable publish, Runnable afterCommitted, boolean releaseBeforeEffects) {
        open();
        validatePreparedRows();
        validateLive();validateCapacity();
        final int orderedCount = entryCount;
        final Entry singleton = orderedCount == 1 ? (Entry) entries : null;
        Entry[] ordered = NO_ENTRIES;
        if (orderedCount > 1) {
            Entry[] rows = (Entry[]) entries;
            boolean sorted = true;
            for (int i = 1; i < orderedCount; i++) {
                if (ROW_ID_ORDER.compare(rows[i - 1], rows[i]) > 0) {
                    sorted = false;
                    break;
                }
            }
            if (sorted) ordered = rows;
            else {
                ordered = Arrays.copyOf(rows, orderedCount);
                Arrays.sort(ordered, ROW_ID_ORDER);
            }
        }
        final Entry[] commitOrder = ordered;

        if (orderedCount == 1) {
            final Entry e = singleton;
            if (e.before != null)
                move.stageWarehouseSql(con -> CTransaction.verifyItemPreimage(con, e.before));
        } else if (orderedCount > 1) {
            boolean hasPreimage = false;
            for (int i = 0; i < orderedCount; i++) {
                if (commitOrder[i].before != null) { hasPreimage = true; break; }
            }
            if (hasPreimage)
                move.stageWarehouseSql(con -> {
                    try (var check = CTransaction.prepareItemPreimageCheck(con)) {
                        for (int i = 0; i < orderedCount; i++) {
                            ItemSnapshot before = commitOrder[i].before;
                            if (before != null) CTransaction.verifyItemPreimage(check, before);
                        }
                    }
                });
        }
        if (beforeItemWrites != null) move.stageWarehouseSql(beforeItemWrites);
        for (int i = 0; i < orderedCount; i++) {
            final Entry e = singleton != null ? singleton : commitOrder[i];
            if (e.image.getCount() == 0) {
                if (e.before != null) move.prepareOwnedDelete(e.originalOwner.getId(), e.image.getId());
            } else move.prepareOwnedWrite(e.owner.getId(), e.image, e.before == null ? 0 : e.originalOwner.getId());
        }
        for (int i = 0; i < orderedCount; i++) {
            final Entry e = singleton != null ? singleton : commitOrder[i];
            e.image = copy(e.image);
        }
        move.commit(()->{
            durableCommitted = true;
            final Runnable durable = durableCommitAction;
            durableCommitAction = null;
            if (durable != null) durable.run();
            post(()->{
                validateLiveRows();
                if (beforeInventoryReplay != null) beforeInventoryReplay.run();
                CacheD.applyCommittedWarehouseMove(move, () -> SendItemList(singleton, commitOrder, orderedCount));
                if (releaseBeforeEffects) {
                    try {
                        if (publish != null) publish.run();
                        if (afterCommitted != null && !owners.beginContinuations())
                            throw new IllegalStateException("Stale inventory effect session");
                    } finally {
                        releaseGates();
                    }
                } else {
                    try {
                        if (afterCommitted != null) afterCommitted.run();
                    } finally {
                        releaseGates();
                    }
                }
            }, failure -> finishReplay(releaseBeforeEffects ? afterCommitted : null, failure));
        });
        submitted=true;
    }

    private void SendItemList(Entry singleton, Entry[] commitOrder, int orderedCount) {
        if (orderedCount == 0) return;
        boolean applied = false;
        try {
            for (int i = 0; i < orderedCount; i++) {
                final Entry e = singleton != null ? singleton : commitOrder[i];
                if (e.original != null && (e.owner != e.originalOwner || e.image.getCount() == 0))
                    e.originalOwner.getInventory().applyEconomyImage(e.original, null);
            }
            for (int i = 0; i < orderedCount; i++) {
                final Entry e = singleton != null ? singleton : commitOrder[i];
                if (e.image.getCount() > 0)
                    e.owner.getInventory().applyEconomyImage(e.originalOwner == e.owner ? e.original : null, e.image);
            }
            applied = true;
        } finally {
            for (int i = 0; i < owners.size(); i++)
                owners.get(i).getInventory().EndInventoryUpdate(owners, applied);
        }
    }

    private void finishReplay(Runnable afterCommitted, Throwable failure) {
        if (afterCommitted == null) {
            move.finishOwnerApply(failure);
            if (failure != null) failReplay(failure);
            return;
        }
        if (failure != null) {
            try { move.finishOwnerApply(failure); }
            finally { finishReleasedEffect(failure); }
            return;
        }
        try {
            move.finishOwnerApply(null, barrierFailure -> {
                if (barrierFailure != null) finishReleasedEffect(barrierFailure);
                else dispatchReleasedEffect(afterCommitted);
            });
        } catch (RuntimeException acknowledgementFailure) {
            finishReleasedEffect(acknowledgementFailure);
        }
    }

    private void dispatchReleasedEffect(Runnable afterCommitted) {
        try {
            CIOThreadCallback.getInstance().completeWarehouseMove(primary, owners.stamp(primary), () -> {
                synchronized (owners.monitor(primary)) {
                    if (!owners.startContinuations())
                        throw new IllegalStateException("Stale inventory effect session");
                    afterCommitted.run();
                }
            }, this::finishReleasedEffect);
        } catch (RuntimeException rejected) {
            finishReleasedEffect(rejected);
        }
    }

    private void finishReleasedEffect(Throwable failure) {
        try {
            if (failure != null) failReplay(failure);
        } finally {
            owners.endContinuations();
        }
    }

    private void failReplay(Throwable failure) {
        try { notifyTerminalFailure(); }
        finally { quarantine(failure); }
    }
    static void ValidatePreparedRow(int rowId, CItem image,
            boolean originallyEquipped, boolean sameOwner) {
        if (image == null || rowId <= 0 || image.getId() != rowId
                || image.getItem() == null || image.getCount() < 0
                || image.getCount() > CInventory.MAX_AMOUNT
                || (originallyEquipped && (!sameOwner || image.getCount() == 0))
                || image.isEquipped() != originallyEquipped)
            throw new IllegalStateException("Invalid prepared inventory row: " + rowId);
    }

    private void validatePreparedRows() {
        for (int i = 0; i < entryCount; i++) {
            final Entry e = entryAt(i);
            owns(e.owner);
            final boolean wasEquipped = e.before != null && e.before.equipped != 0;
            final boolean sameOwner = e.originalOwner == e.owner;
            if (e.retireEquipped && (!wasEquipped || !sameOwner
                    || (e.image.getCount() > 0 && e.image.getEnchantLevel() != 0))) {
                throw new IllegalStateException("Invalid equipped enchant failure: " + e.rowId);
            }
            ValidatePreparedRow(e.rowId, e.image, wasEquipped && !e.retireEquipped, sameOwner);
        }
    }

    private void validateLive() {
        for(int i=0;i<owners.size();i++) {
            User pc=owners.get(i);
            if (!owners.current(pc)) throw new IllegalStateException("Stale economy session");
        }
        validateLiveRows();
    }

    private void validateLiveRows() {
        for (int i = 0; i < entryCount; i++) {
            Entry e = entryAt(i);
            if (e.before == null) continue;
            if(e.originalOwner.getInventory().GetByServerID(e.original.getId())!=e.original
                    || !e.before.matchesCurrent(e.original,e.originalOwner.getId()))
                throw new IllegalStateException("Economy memory preimage changed: "+e.original.getId());
        }
    }
    private void validateCapacity() {
        if (capacityCannotIncrease()) return;
        Int2LongOpenHashMap totals = new Int2LongOpenHashMap(8, 0.8f);
        for(int i=0;i<owners.size();i++) {
            User pc=owners.get(i);
            long slots=0,weight=0;
            if (i != 0) totals.clear();
            for(CItem item:pc.getInventory().getItems()) {
                if(findEntry(item.getId()) != null) continue;
                slots++;weight+=weight(item);
                addProjectedAmount(totals,item.getItemId(),item.getCount());
            }
            for (int j = 0; j < entryCount; j++) {
                Entry e = entryAt(j);
                if (e.owner != pc || e.image.getCount() <= 0) continue;
                slots++;weight+=weight(e.image);
                addProjectedAmount(totals,e.image.getItemId(),e.image.getCount());
            }
            long scaled=(long)(weight/Math.max(1.0,Config.RATE_WEIGHT_LIMIT));
            if(slots>CUserInventory.MAX_SIZE || scaled>Integer.MAX_VALUE
                    || (scaled*100>=240L*Math.max(1,pc.getMaxWeight())))
                throw new IllegalStateException("Projected inventory capacity exceeded");
        }
    }
    private boolean capacityCannotIncrease() {
        for (int index = 0; index < entryCount; index++) {
            Entry e = entryAt(index);
            if (e.before == null || e.owner != e.originalOwner) return false;
            CItem live = e.original;
            CItem prepared = e.image;
            if (prepared.getCount() < 0 || prepared.getCount() > live.getCount()
                    || prepared.getItemId() != live.getItemId()
                    || prepared.getItem().getWeight() != live.getItem().getWeight())
                return false;
        }
        return true;
    }
    private static void addProjectedAmount(Int2LongOpenHashMap totals, int itemId, int count) {
        if (totals.addTo(itemId, count) + count > CInventory.MAX_AMOUNT)
            throw new IllegalStateException("Inventory quantity limit");
    }
    private static long weight(CItem item) {
        int w=item.getItem().getWeight();
        return w==0 ? 0 : Math.max(1L,(long)item.getCount()*w/1000L);
    }
    private void post(Runnable action,Consumer<Throwable> done) {
        User coordinator=primary;
        CIOThreadCallback.getInstance().completeWarehouseMove(coordinator,owners.stamp(coordinator),()->{
            if (owners.size() == 1) {
                synchronized (owners.monitor(coordinator)) { runCurrentOwners(action); }
            } else if (owners.size() == 2) {
                synchronized (owners.monitor(owners.get(0))) {
                    synchronized (owners.monitor(owners.get(1))) { runCurrentOwners(action); }
                }
            } else withOwnersLocked(0, action);
        },done);
    }

    private void runCurrentOwners(Runnable action) {
        for (int i = 0; i < owners.size(); i++) {
            if (!owners.currentForReplay(owners.get(i)))
                throw new IllegalStateException("Stale economy completion participant");
        }
        action.run();
    }

    private void withOwnersLocked(int index, Runnable action) {
        if (index == owners.size()) { runCurrentOwners(action); return; }
        synchronized (owners.monitor(owners.get(index))) {
            withOwnersLocked(index + 1, action);
        }
    }

    @Override public void accept(Throwable failure) { sqlFailed(failure); }

    private void notifyTerminalFailure() {
        final Runnable callback = terminalFailureAction;
        terminalFailureAction = null;
        if (callback != null) callback.run();
    }

    private void sqlFailed(Throwable failure) {
        uncertainFailure = unknown(failure);
        try { notifyTerminalFailure(); }
        catch (RuntimeException callbackFailure) { failure.addSuppressed(callbackFailure); }
        if (uncertainFailure) {
            if (!owners.currentForReplay(primary)) quarantine(failure);
            else post(() -> quarantine(failure), rejected -> {
                if (rejected != null) quarantine(failure);
            });
            return;
        }
        final Runnable rollback = confirmedRollbackAction;
        confirmedRollbackAction = null;
        if (rollback != null) {
            try { rollback.run(); }
            catch (RuntimeException callbackFailure) { failure.addSuppressed(callbackFailure); }
        }
        post(()->{
            releaseGates();
            if (failureAction != null) failureAction.run();
        },rejected->{
            releaseGates();
            if (rejected != null && failureReplayUnavailable != null) failureReplayUnavailable.run();
        });
    }
    private static boolean unknown(Throwable t) {
        for(;t!=null;t=t.getCause()) if(t instanceof CTransaction.OutcomeUnknownException
                || t instanceof CacheD.CommittedReplayException)return true;
        return false;
    }
    private void quarantine(Throwable failure) {
        LOG.log(Level.SEVERE,"Committed/uncertain economy result; owners quarantined",failure);
        owners.quarantine();
    }
    private void releaseGates() {
        owners.release();
    }
    @Override public void close() {
        if(closed)return;closed=true;
        move.close();
        if(!submitted)releaseGates();
    }
    static CItem copy(CItem item) {
        CItem result = item.CopyDetachedImage(item.getId(), item.getCount(), item.getChargeCount());
        result.setEquipped(item.isEquipped());
        return result;
    }
    private static boolean mergeable(CItem a,CItem b) {
        return CItem.CanMergeStack(a,b);
    }
}
