
package l1j.server.server.model.inventory;

import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.shared.GameRandom;
import java.util.List;

import l1j.server.server.datatables.NoDropItem;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CItemList;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.sc.packet.SC_Ability;
import l1j.server.server.model.network.core.sc.packet.SC_DeleteInventoryItem;
import l1j.server.server.model.network.core.sc.packet.SC_ItemColor;
import l1j.server.server.model.network.core.sc.packet.SC_ItemName;
import l1j.server.server.model.network.core.sc.packet.SC_ItemStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_Weight;
import l1j.server.server.packets.Protocol.MainServer.Inventory.Proto.SC_ADD_INVENTORY_NOTI;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.BookmarkSlot;
import l1j.server.server.templates.CItemConstInfo;

public class CUserInventory extends CInventory {
    // A durable receipt has already committed when these inventory notices are sent.
    // Never turn an output exception into a partial in-memory replay/quarantine.
    private static final java.util.logging.Logger RECEIPT_NOTICE_LOG =
            java.util.logging.Logger.getLogger(CUserInventory.class.getName());

    private static void receiptNoticeFailed(String notice, RuntimeException failure) {
        RECEIPT_NOTICE_LOG.log(java.util.logging.Level.WARNING,
                "Committed inventory notice failed: " + notice, failure);
    }


	private static final long serialVersionUID = 1L;

	public static final int MAX_SIZE = 180;

	private final User _owner;

    // Reserve the existing transfer gate for a short, synchronous equipment
    // change. Only this thread may nest changes (slot swap -> setEquipped).
    // This is not a CacheD replay scope and does not suppress persistence.
    private volatile Thread equipmentChangeOwner;
    private int equipmentChangeDepth;

    public final boolean tryBeginEquipmentChange() {
        final Thread current = Thread.currentThread();
        if (equipmentChangeOwner == current) {
            equipmentChangeDepth++;
            return true;
        }
        if (!_owner.tryBeginItemTransfer()) return false;
        equipmentChangeDepth = 1;
        equipmentChangeOwner = current;
        return true;
    }

    /** Claim the short synchronous inventory gate before a combat reagent debit.
     * A pending CacheD receipt/equipment change wins instead of allowing a
     * partial debit or a free defensive proc. The owner's scope permits only
     * this thread to perform the ordinary inventory persistence operations.
     */
    public final boolean tryConsumeCombatReagent(int itemId, int count) {
        if (count <= 0 || !tryBeginEquipmentChange()) return false;
        try {
            return DeleteItemInInventory(itemId, count);
        } finally {
            endEquipmentChange();
        }
    }

    public final void endEquipmentChange() {
        if (!isEquipmentChangeOwner())
            throw new IllegalStateException("Equipment change released by non-owner");
        if (--equipmentChangeDepth == 0) {
            equipmentChangeOwner = null;
            _owner.endItemTransfer();
        }
    }

    final boolean isEquipmentChangeOwner() {
        return equipmentChangeOwner == Thread.currentThread();
    }

	// PC 전용 빠른 조회 캐시
	private final CItemCountTable _itemCountMap = new CItemCountTable();
	private final CItemCountTable _equippedCountMap = new CItemCountTable();

	private int _arrowId;

	private int _stingId;


	public CUserInventory(User owner) {
		_owner = owner;
		_items.enablePersistenceTracking();
		_arrowId = 0;
		_stingId = 0;
	}

	public User getOwner() {
		return _owner;
	}

    // Only this caller's row notifications (including nested equipment
    // callbacks) share a final weight frame. Other threads remain immediate.
    // The transaction clears this marker in finally, before any continuation.
    private transient volatile Thread m_weightUpdateOwner;

    public final boolean IsInventoryUpdatePending() {
        return m_weightUpdateOwner == Thread.currentThread();
    }

    final void EndInventoryUpdate(InventoryTransactionOwners owners, boolean applied) {
        if (!IsInventoryUpdatePending()) return;
        m_weightUpdateOwner = null;
        if (!applied) return;
        try {
            // Send only to the original active participant, never to a later
            // connection or an offline shop. The transfer gate is still held.
            final var session = owners.session(_owner);
            if (!_owner.isItemTransferSession(session, owners.stamp(_owner))) return;
            final int weight = GetCarryingWeight();
            final int maximum = _owner.getMaxWeight();
            SC_Weight.send(session, calcWeight100(weight, maximum), weight, maximum);
        } catch (RuntimeException failure) {
            receiptNoticeFailed("weight", failure);
        }
    }

    /** Only the receipt-confirmed owner replay may install prepared images.
     * Do not call insertItem/deleteItem here: they contain independent SQL and
     * initialization side effects which are not part of the prepared image.
     */
    void applyEconomyImage(CItem original, CItem image) {
        if (!l1j.server.server.storage.CacheD.isWarehouseApplying())
            throw new IllegalStateException("Economy replay scope required");
        if (m_weightUpdateOwner == null) m_weightUpdateOwner = Thread.currentThread();
        if (original != null) {
            if (GetByServerID(original.getId()) != original)
                throw new IllegalStateException("Economy source object changed");
            if (image == null) {
                retireCommittedEquipment(original);
                _owner.stopEquipmentTimer(original);
                removeItemCountCache(original.getItemId(), original.getCount());
                _items.Pop(original);
                if (original.HasEndTime()) {
                    l1j.server.server.model.character.scheduler.CInventoryExpiry
                            .getInstance().cancelItem(_owner, original);
                }
                CWorld.getInstance().removeObject(original);
                try { SC_DeleteInventoryItem.send(_owner, original); }
                catch (RuntimeException failure) { receiptNoticeFailed("delete", failure); }
                if (original.getItemId() == 900075) {
                    try { SC_Ability.send(_owner, 2, false); }
                    catch (RuntimeException failure) { receiptNoticeFailed("ability-off-2", failure); }
                    try { SC_Ability.send(_owner, 7, false); }
                    catch (RuntimeException failure) { receiptNoticeFailed("ability-off-7", failure); }
                    _owner.setPolyRingMaster(false);
                    if (_owner.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
                        // End callback owns both modifier retirement and visual reversal.
                        _owner.removeSkillEffect(CSkillId.POLY_RING_MASTER);
                    }
                }
                return;
            }
            // Preserve an existing object's identity for timers/equipment refs.
            if (!image.isEquipped()) retireCommittedEquipment(original);
            final int oldTemplate = original.getItemId();
            final int oldEnchant = original.getEnchantLevel();
            final int oldAttrEnchant = original.getAttrEnchantLevel();
            final int oldDurability = original.get_durability();
            final boolean newTemplate = oldTemplate != image.getItemId();
            final boolean recalcEquipped = newTemplate && original.isEquipped();
            final CUserEquipment equipment = _owner.getEquipment();
            final boolean restorePrimary = recalcEquipped && equipment.getSecondWeapon() != null
                    && equipment.getWeapon() == original;
            if (recalcEquipped) equipment.unequipItem(original);
            // Keep the old row indexed while its old equipment effects retire.
            // Reindex before new equipment and expiry callbacks can query it.
            removeItemCountCache(oldTemplate, original.getCount());
            if (newTemplate) {
                // A curse conversion changes the item template in place. Keep
                // the equipped-template count index consistent with the item.
                final int newTemplateId = image.getItemId();
                if (original.isEquipped()) {
                    _equippedCountMap.subtract(oldTemplate, 1);
                    _equippedCountMap.add(newTemplateId, 1);
                }
                original.setItem(image.getItem());
                original.set_main_set_armor(false);
            }
            // Expiry remains below, after cancellation of the previous timer.
            original.CopyItemAttributesFrom(image, image.getCount(), image.getChargeCount(), true, false);
            addItemCountCache(original.getItemId(), original.getCount());
            final var previousExpiry = original.GetEndTimeValue();
            final var nextExpiry = image.GetEndTimeValue();
            if (previousExpiry != null && !previousExpiry.equals(nextExpiry)) {
                l1j.server.server.model.character.scheduler.CInventoryExpiry
                        .getInstance().cancelItem(_owner, original);
            }
            original.SetEndTimeValue(nextExpiry);
            original._cha = _owner;
            if (original.HasEndTime() && !_owner.isLogoutStarted()) {
                l1j.server.server.model.character.scheduler.CInventoryExpiry
                        .getInstance().scheduleItem(_owner, original);
            }
            if (recalcEquipped) {
                // The old template's equipment modifiers were removed above.
                // Reapply the new template without toggling equipped or issuing
                // an independent inventory SQL update inside receipt replay.
                equipment.ValidateSetItemAfterUnequip(oldTemplate);
                if (original.isEquipped()) equipment.equipItem(original);
                if (restorePrimary) equipment.restorePrimaryWeapon(original);
            }
            original.getLastStatus().updateAll();
            // Publish the worn stats while the receipt still owns the equipment gate.
            if (!newTemplate) {
                if (equipment.applyArmorDurabilityChange(original, oldDurability)) {
                    try { SC_OwnCharAttrDef.send(_owner); }
                    catch (RuntimeException failure) { receiptNoticeFailed("repair-defense", failure); }
                }
                if (equipment.applyEquippedEnchantChange(original, oldEnchant)) {
                    try { SC_SPMR.send(_owner); }
                    catch (RuntimeException failure) { receiptNoticeFailed("enchant-sp-mr", failure); }
                }
            }
            original.setLastWeight(original.getWeight());
            SetInventoryChanged(original, true, true, true,
                    oldEnchant != original.getEnchantLevel()
                            || oldAttrEnchant != original.getAttrEnchantLevel(), false);
        } else {
            if (image == null || GetByServerID(image.getId()) != null)
                throw new IllegalStateException("Economy destination object exists");
            image._cha = _owner;
            image.getLastStatus().updateAll();
            _items.Push(image);
            addItemCountCache(image.getItemId(), image.getCount());
            CWorld.getInstance().storeObject(image);
            try { SC_ADD_INVENTORY_NOTI.sendItem(_owner, image, false, _owner.getId()); }
            catch (RuntimeException failure) { receiptNoticeFailed("item-added", failure); }
            if (image.getItemId() == 900075) {
                try { SC_Ability.send(_owner, 2, true); }
                    catch (RuntimeException failure) { receiptNoticeFailed("ability-on-2", failure); }
                try { SC_Ability.send(_owner, 7, true); }
                    catch (RuntimeException failure) { receiptNoticeFailed("ability-on-7", failure); }
                _owner.setPolyRingMaster(true);
            }
            if (!image.getItem().isEndedTimeMessage()
                    && (image.getEnchantLevel() > 0 || image.getAttrEnchantLevel() > 0)) {
                try { SC_ItemStatus.send(_owner, image); }
                catch (RuntimeException failure) { receiptNoticeFailed("new-item-status", failure); }
                try { SC_PacketBox.send(_owner, SC_PacketBox.ITEM_ENCHANT_UPDATE, image); }
                catch (RuntimeException failure) { receiptNoticeFailed("new-item-enchant", failure); }
            }
            if (image.getItemId() == 700024) notifyEconomyBookmark(image);
            if (image.HasEndTime() && !_owner.isLogoutStarted()) {
                l1j.server.server.model.character.scheduler.CInventoryExpiry
                        .getInstance().scheduleItem(_owner, image);
            }
        }
    }

    private void retireCommittedEquipment(CItem item) {
        if (!item.isEquipped()) return;
        // The committed receipt already owns the equipped flag/delete. Retire
        // the original item's options before changing its enchant or unlinking it.
        _owner.getEquipment().retireDeletedEquipment(item);
        if (item.isEquipped())
            throw new IllegalStateException("Committed equipment retirement failed: " + item.getId());
    }

    private void notifyEconomyBookmark(CItem image) {
        final var session = _owner.getNetConnection();
        final int stamp = _owner.getSessionStamp(), objectId = image.getId(), templateId = image.getItemId();
        if (session == null || !session.isConnected()) return;
        // Template lookup stays on the existing DB worker; only the prepared
        // packet returns to the original session, after the economy lane clears.
        try {
            l1j.server.server.storage.CacheD.getInstance().submitDbJobOrdered(_owner.getId(), () -> {
                final var bookmarks = BookmarkSlot.LoadItemSlots(null, templateId);
                l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().completeSessionReply(session, () -> {
                    if (_owner.getNetConnection() == session && session.getActiveChar() == _owner
                            && _owner.getSessionStamp() == stamp && GetByServerID(objectId) == image)
                        SC_PacketBox.send(_owner, SC_PacketBox.BOOKMARK, objectId, "$13719", bookmarks);
                });
            });
        } catch (RuntimeException rejected) {
            java.util.logging.Logger.getLogger(CUserInventory.class.getName()).log(
                    java.util.logging.Level.WARNING, "Committed bookmark display could not be queued", rejected);
        }
    }

	@Override
	public int GetItemAmount(int itemId) {
		return _itemCountMap.getOrDefault(itemId, 0);
	}

	@Override
	public boolean IsEquippedByClassIDCached(int itemId) {
		return _equippedCountMap.getOrDefault(itemId, 0) > 0;
	}

	@Override
	protected void addItemCountCache(int itemId, int amount) {
		if (amount <= 0) return;
		_itemCountMap.add(itemId, amount);
	}

	@Override
	protected void removeItemCountCache(int itemId, int amount) {
		if (amount <= 0) return;

		_itemCountMap.subtract(itemId, amount);
	}

    public void sendEquipmentWindow() {
        _owner.getEquipment().sendEquipmentWindow(this);
    }

	public int getWeight100() {
		return calcWeight100(GetCarryingWeight());
	}

	public int calcWeight100(int weight) {
		return calcWeight100(weight, _owner.getMaxWeight());
	}

	private static int calcWeight100(int weight, int maximum) {
		return (int) Math.clamp((long) weight * 100L / maximum,
				Integer.MIN_VALUE, Integer.MAX_VALUE);
	}

	@Override
	public int CheckAddable(CItemConstInfo item, int count) {
		int code = super.CheckAddable(item, count);
		if (code == OK) {
			final long addedWeight = (long) item.getWeight() * count / 1000L;
			final long weight = GetCarryingWeight() + addedWeight + 1L;
			final int maxWeight = _owner.getMaxWeight();
			if (weight < 0 || addedWeight < 0 || maxWeight <= 0 || weight * 100L >= 240L * maxWeight)
				return WEIGHT_OVER;
		}
		return code;
	}

	@Override
	public int CheckAddable(CItem item, int count) {
		return CheckAddable(item, count, true);
	}

	public int CheckAddable(CItem item, int count, boolean message) {
        return CheckAddable(item, count, message, false);
    }

    /** Transfer admission uses the same compatible stack as the committed replay. */
    public int CheckAddableTransfer(CItem item, int count) {
        return CheckAddableTransfer(item, count, true);
    }

    /** Candidate selection must not send a rejection to every potential recipient. */
    public int CheckAddableTransfer(CItem item, int count, boolean message) {
        return CheckAddable(item, count, message, true);
    }

    private int CheckAddable(CItem item, int count, boolean message, boolean transfer) {
		if (item == null) {
			return -1;
		}

		if (count < 0 || count > MAX_AMOUNT) {
			return AMOUNT_OVER;
		}

        final CItem itemExist = transfer && item.isStackable()
                ? findMergeItem(item) : GetFirstItemByClassID(item.getItemId());
		if (getSize() > MAX_SIZE || (getSize() == MAX_SIZE && (!item.isStackable()
                || (transfer ? itemExist == null : !HaveItemByClassId(item.getItem().getItemId()))))) {
			if (message) {
				sendOverMessage(263);
			}
			return SIZE_OVER;
		}

		final long addedWeight = (long) item.getItem().getWeight() * count / 1000L;
		final long weight = GetCarryingWeight() + addedWeight + 1L;
		final int maxWeight = _owner.getMaxWeight();
		if (weight < 0 || addedWeight < 0 || maxWeight <= 0 || weight * 100L >= 240L * maxWeight) {
			if (message) sendOverMessage(82);
			return WEIGHT_OVER;
		}

		if (itemExist != null && (itemExist.getCount() < 0 || (long) itemExist.getCount() + count > 1_800_000_000L)) {
			if (message) SC_ServerMessage.send(getOwner(), 166, "소지하고 있는 아데나", "2,000,000,000을 초과하고 있습니다.");
			return AMOUNT_OVER;
		}

		return OK;
	}

	public void sendOverMessage(int message_id) {
		SC_ServerMessage.send(_owner, message_id);
	}

    @Override
    public void loadItems() {
        try {
            loadItems(CDB.RequestLoadItems(_owner.getId()));
        } catch (Exception e) {
            throw new IllegalStateException("CacheD character inventory load failed: " + _owner.getId(), e);
        }
    }

    public synchronized void loadItems(List<CItem> loadedItems) {
        loadItems(loadedItems, null);
    }

    /** Collect only persisted equipment while installing the login snapshot. */
    public synchronized void loadItems(List<CItem> loadedItems, List<CItem> loadedEquipment) {
        if (loadedItems == null) throw new IllegalArgumentException("loadedItems");
        final boolean freshInventory = _items.isEmpty();
        try {
            // Restore exactly what was committed to the DB. The previous path
            // deleted duplicate ADENA rows while loading, from inside a CacheD
            // job. That called the synchronous CacheD item-command API on its
            // own worker (and could destroy a row before checking overflow).
            for (CItem item : loadedItems) {
                if (item == null) continue;
                final int itemId = item.getItemId();
                final int count = item.getCount();
                if (count <= 0) {
                    throw new IllegalStateException("Invalid stored item amount: " + item.getId());
                }
                final int previousCount = _itemCountMap.getOrDefault(itemId, 0);
                final long total = (long) previousCount + count;
                if (total > MAX_AMOUNT) {
                    throw new IllegalStateException("Stored item amount overflow: " + itemId);
                }
                if (GetByServerID(item.getId()) != null)
                    throw new IllegalStateException("Duplicate stored item identity: " + item.getId());
                final User previousOwner = item._cha;
                final CWorld world = CWorld.getInstance();
                _items.Push(item);
                item._cha = _owner;
                try {
                    _itemCountMap.put(itemId, (int) total);
                    world.storeObject(item);
                } catch (RuntimeException failure) {
                    _items.Pop(item);
                    _itemCountMap.put(itemId, previousCount);
                    item._cha = previousOwner;
                    try { world.removeObject(item); }
                    catch (RuntimeException cleanup) {
                        if (cleanup != failure) failure.addSuppressed(cleanup);
                    }
                    throw failure;
                }
                if (loadedEquipment != null && item.isEquipped()) loadedEquipment.add(item);
                if (itemId == 900075) {
                    _owner.setPolyRingMaster(true);
                    try { SC_Ability.send(_owner, 2, true); }
                    catch (RuntimeException notice) { receiptNoticeFailed("restore-ability-2", notice); }
                    try { SC_Ability.send(_owner, 7, true); }
                    catch (RuntimeException notice) { receiptNoticeFailed("restore-ability-7", notice); }
                }
            }
            if (freshInventory) _items.invalidateObjectIdIndex();
		} catch (Exception e) {
			throw new IllegalStateException("CacheD character inventory restore failed: " + _owner.getId(), e);
		}
	}

    /** Logout cleanup: membership and both primitive indexes retire together.
     * Equipment restore still owns initial equipped-state publication.
     */
    @Override
    public synchronized void clearItems() {
        super.clearItems();
        _itemCountMap.clear();
        _equippedCountMap.clear();
        _owner.getEquipment().clearGrantedSkills();
        _owner.getEquipment().clearEquipmentWindow();
    }

	@Override
	public synchronized void insertItem(CItem item) {
        if (rejectPendingItemTransfer())
            throw new IllegalStateException("Item mutation refused while CacheD transfer pending");
		final User previousOwner = item._cha;
        final int previousBless = item.getBless();
		final int itemId = item.getItemId();
		final int amount = item.getCount();
		if (amount <= 0 || (long) _itemCountMap.getOrDefault(itemId, 0) + amount > MAX_AMOUNT)
			throw new IllegalArgumentException("Invalid inventory insert quantity");
		item._cha = _owner;
		
		if (item.get_bless_level() > 0) {
			item.setBless(0);
		}
		if (item.get_item_level() > 0) {
			item.set_item_level(item.get_item_level());
		}
		try {
			CCachedItem.Store(_owner.getId(), item);
		} catch (Exception e) {
			item._cha = previousOwner;
            item.setBless(previousBless);
			throw new IllegalStateException("CacheD inventory insert failed: item=" + item.getId(), e);
		}
				
	    _itemCountMap.add(itemId, amount);
	    
	    // [디버그 로그]
	  //  System.out.println(String.format("[아이템추가] ID: %d, 수량: %d, 맵총량: %d", itemId, amount, _itemCountMap.get(itemId)));
	    
	    
	    if (itemId == 900075) _owner.setPolyRingMaster(true);
	    // Admission succeeded: notification errors must not unlink the item.
	    try {
	        SC_ADD_INVENTORY_NOTI.sendItem(_owner, item, false, _owner.getId());

		// _owner.sendPackets(new S_AddItem(item));
		if (item.getItem().getWeight() != 0) {
			SC_Weight.send(_owner);
		}

		if (item.getItemId() == 900075) {
			SC_Ability.send(_owner, 2, true);
			SC_Ability.send(_owner, 7, true);
		}
		
		if (!item.getItem().isEndedTimeMessage()) {
			if (item.getEnchantLevel() > 0 || item.getAttrEnchantLevel() > 0) {
				SC_ItemStatus.send(_owner, item);
				SC_PacketBox.send(_owner, SC_PacketBox.ITEM_ENCHANT_UPDATE, item);
			}
		}
		
		if (item.getItemId() == 700024){
			SC_PacketBox.send(_owner, SC_PacketBox.BOOKMARK, item.getId(), "$13719",
					BookmarkSlot.LoadItemSlots(_owner, item.getItemId()));
		}
	    } catch (RuntimeException notice) {
	        RECEIPT_NOTICE_LOG.log(java.util.logging.Level.WARNING, "Accepted inventory insert notice failed", notice);
	    }
        // Expiry registration is independent of packet delivery.
        if (item.HasEndTime() && !_owner.isLogoutStarted()
                && GetByServerID(item.getId()) == item) {
            try {
                l1j.server.server.model.character.scheduler.CInventoryExpiry
                        .getInstance().scheduleItem(_owner, item);
            } catch (RuntimeException expiry) {
                RECEIPT_NOTICE_LOG.log(java.util.logging.Level.SEVERE, "Accepted inventory expiry registration failed", expiry);
            }
        }
    }

	// Explicit masks for formerly untracked persisted fields. Use unused
	// inventory-side bits; CacheD SQL uses its own independent bit layout.
	public static final int COL_END_TIME = 1 << 16;
	public static final int COL_PACKAGE = 1 << 17;
	public static final int COL_ITEM_LEVEL = 1 << 18;
	public static final int COL_HOTEL_TOWN = 1 << 19;
	public static final int COL_SAVE_ALL = 4096;
	public static final int COL_SPECIAL_ENCHANT = 2048;
	public static final int COL_ATTRENCHANTLVL = 1024;
	public static final int COL_BLESS_LEVEL = 8192;
	public static final int COL_BLESS_LEVEL2 = 16384;
	public static final int COL_BLESS = 512;
	public static final int COL_BLESS2 = 32768;
	public static final int COL_REMAINING_TIME = 256;
	public static final int COL_CHARGE_COUNT = 128;
	public static final int COL_ITEMID = 64;
	public static final int COL_DELAY_EFFECT = 32;
	public static final int COL_COUNT = 16;
	public static final int COL_EQUIPPED = 8;
	public static final int COL_ENCHANTLVL = 4;
	public static final int COL_IS_ID = 2;
	public static final int COL_DURABILITY = 1;

	@Override
	protected void persistTransferCount(CItem item) {
		saveItem(item, COL_COUNT);
	}

	@Override
	protected void persistTransferCharge(CItem item) {
		saveItem(item, COL_CHARGE_COUNT);
	}

	@Override
	public void updateItem(CItem item) {
        // Persist admission precedes packets; rejection leaves client unchanged.
        saveItem(item, COL_COUNT);
        try { updateItem(item, COL_COUNT); }
        catch (RuntimeException notice) {
            RECEIPT_NOTICE_LOG.log(java.util.logging.Level.WARNING,
                    "Accepted inventory count notice failed", notice);
        }
	}

    @Override
    protected void updateStoredCharge(CItem item) {
        saveItem(item, COL_CHARGE_COUNT);
        try { updateItem(item, COL_COUNT | COL_CHARGE_COUNT); }
        catch (RuntimeException notice) {
            RECEIPT_NOTICE_LOG.log(java.util.logging.Level.WARNING,
                    "Accepted inventory charge notice failed", notice);
        }
    }

	private static final int MASK_STATUS  = COL_EQUIPPED | COL_BLESS_LEVEL | COL_BLESS_LEVEL2 | COL_DURABILITY
			| COL_ENCHANTLVL | COL_ATTRENCHANTLVL | COL_IS_ID | COL_ITEMID;

	private static final int MASK_NAME    = COL_EQUIPPED | COL_SPECIAL_ENCHANT
			| COL_REMAINING_TIME | COL_CHARGE_COUNT;

	private static final int MASK_COLOR   = COL_BLESS | COL_BLESS2 | COL_IS_ID | COL_ITEMID;

	private static final int MASK_ENCHANT = COL_ENCHANTLVL | COL_ATTRENCHANTLVL;

    /** Combat damage must not mutate a row while an equipped enchant (or another
     * receipt) owns its durable preimage. Use the existing inventory gate.
     * A refused mutation returns null before touching either item or armor AC.
     */
    @Override
    public CItem receiveDamage(CItem item, int count) {
        if (item == null || !tryBeginEquipmentChange()) return null;
        try {
            if (GetByServerID(item.getId()) != item || item.getCount() <= 0) return null;
            return super.receiveDamage(item, count);
        } finally {
            endEquipmentChange();
        }
    }

    @Override
    public CItem recoveryDamage(CItem item) {
        if (item == null || !tryBeginEquipmentChange()) return null;
        try {
            if (GetByServerID(item.getId()) != item || item.getCount() <= 0) return null;
            return super.recoveryDamage(item);
        } finally {
            endEquipmentChange();
        }
    }

	@Override
	public void updateDurability(CItem item, int previousDurability) {
		final boolean defenseChanged = _owner.getEquipment().applyArmorDurabilityChange(item, previousDurability);
		super.updateDurability(item, previousDurability);
		if (defenseChanged) {
            try { SC_OwnCharAttrDef.send(_owner); }
            catch (RuntimeException failure) { receiptNoticeFailed("durability-defense", failure); }
        }
	}

	@Override
	public void updateItem(CItem item, int column) {
        if (rejectPendingItemTransfer())
            throw new IllegalStateException("Item mutation refused while CacheD transfer pending");
		if (column <= 0) return;

        // During a preset, ordinary gear needs only its equipped-name marker.
        // Slot packets still follow through CUserEquipment; all other item
        // columns and dynamic equipment retain the original status/name path.
        if (column == COL_EQUIPPED) {
            try {
                if (_owner.getEquipment().canUsePresetNameOnly(item)
                        && SC_ItemName.send(_owner, item)) return;
            } catch (RuntimeException failure) {
                receiptNoticeFailed("preset-item-name", failure);
            }
            // Failed admission retains the existing full-status/name fallback.
        }

		boolean sendStatus  = (column & MASK_STATUS) != 0;
		boolean sendName    = (column & MASK_NAME) != 0;
		boolean sendColor   = (column & MASK_COLOR) != 0;
		boolean sendEnchant = (column & MASK_ENCHANT) != 0;
		boolean sendWeight  = (column & COL_ITEMID) != 0;

		if ((column & COL_IS_ID) != 0) {
			item._cha = _owner;
		}

		if ((column & COL_COUNT) != 0) {
			sendStatus = true; 
			sendWeight = true; 

			int weight = item.getWeight();
			if (weight != item.getLastWeight()) {
				item.setLastWeight(weight);
			} else {
				sendName = true; 
			}
		}

        // A template conversion can reduce the item's weight to zero.
        // The resulting total must still be published in that case.
        SetInventoryChanged(item, sendStatus, sendName, sendColor, sendEnchant,
                sendWeight && ((column & COL_ITEMID) != 0 || item.getItem().getWeight() != 0));
    }

    /**
     * Single output path for ordinary and receipt-confirmed item changes.
     * OFF SetInventoryChanged records the change kind; L1 sends its existing
     * protocol-specific frames immediately at the established owner boundary.
     * No delayed item reference, collection, or second execution lane.
     */
    private void SetInventoryChanged(CItem item, boolean status, boolean name,
            boolean color, boolean enchant, boolean weight) {
        if (status) {
            try { SC_ItemStatus.send(_owner, item); }
            catch (RuntimeException failure) { receiptNoticeFailed("item-status", failure); }
        }
        if (name) {
            try { SC_ItemName.send(_owner, item); }
            catch (RuntimeException failure) { receiptNoticeFailed("item-name", failure); }
        }
        if (color) {
            try { SC_ItemColor.send(_owner, item); }
            catch (RuntimeException failure) { receiptNoticeFailed("item-color", failure); }
        }
        if (enchant) {
            try { SC_PacketBox.send(_owner, SC_PacketBox.ITEM_ENCHANT_UPDATE, item); }
            catch (RuntimeException failure) { receiptNoticeFailed("item-enchant", failure); }
        }
        if (weight) {
            try { SC_Weight.send(_owner); }
            catch (RuntimeException failure) { receiptNoticeFailed("weight", failure); }
        }
    }

	/**
	 * 목록내의 아이템 상태를 DB에 보존한다.
	 * 
	 * @param item
	 *            - 갱신 대상의 아이템
	 * @param column
	 *            - 갱신하는 스테이터스의 종류
	 */
	public void saveItem(CItem item, int column) {
		if (item == null || column == 0) return;

		// Inventory column flags and CacheD SQL column flags have different
		// bit assignments. Translate the complete set once, then capture one
		// coherent item snapshot rather than submitting one snapshot per field.
		long mask = 0L;
		if ((column & COL_SAVE_ALL) != 0) {
			mask = ALL_ITEM_SAVE_COLUMNS;
		} else {
			if ((column & COL_ITEMID) != 0) mask |= 1L;
			if ((column & COL_COUNT) != 0) mask |= 2L;
			if ((column & COL_IS_ID) != 0) mask |= 4L;
			if ((column & COL_EQUIPPED) != 0) mask |= 8L;
			if ((column & COL_ENCHANTLVL) != 0) mask |= 16L;
			if ((column & COL_DURABILITY) != 0) mask |= 32L;
			if ((column & COL_CHARGE_COUNT) != 0) mask |= 64L;
			if ((column & COL_REMAINING_TIME) != 0) mask |= 128L;
			if ((column & COL_DELAY_EFFECT) != 0) mask |= 256L;
			if ((column & COL_BLESS) != 0) mask |= 512L;
			if ((column & COL_ATTRENCHANTLVL) != 0) mask |= 1024L;
			if ((column & COL_SPECIAL_ENCHANT) != 0) mask |= 1L << 17;
			if ((column & COL_END_TIME) != 0) mask |= 1L << 11;
			if ((column & COL_PACKAGE) != 0) mask |= 1L << 12;
			if ((column & COL_ITEM_LEVEL) != 0) mask |= 1L << 15;
			if ((column & COL_HOTEL_TOWN) != 0) mask |= 1L << 16;
			if ((column & COL_BLESS_LEVEL) != 0) mask |= 1L << 13;
			if ((column & COL_BLESS_LEVEL2) != 0) mask |= 1L << 14;
			// Legacy COL_BLESS2 has no dedicated character_items column;
			// retain the old full-save behavior instead of silently dropping it.
			if ((column & COL_BLESS2) != 0) mask = ALL_ITEM_SAVE_COLUMNS;
		}
		if (mask == 0L) return;
		try {
			CacheD.getInstance().saveItem(item, mask);
		} catch (RuntimeException e) {
			java.util.logging.Logger.getLogger(CUserInventory.class.getName())
				.log(java.util.logging.Level.SEVERE, "CacheD inventory dirty submission failed: item=" + item.getId(), e);
			throw e;
		}
	}

    private static final long ALL_ITEM_SAVE_COLUMNS = (1L << 18) - 1L;
    private static final int AUTOSAVE_BATCH_SIZE = 8;

    /** Full save, including logout. A rejected row must not prevent later admissions. */
    public void SendSaveItemInfo() {
        RuntimeException firstFailure = null;
        for (CItem item : getItems()) {
            try {
                if (item == null || item.getRecordingColumns() == 0) continue;
                CacheD.getInstance().saveInventoryItem(_items, _owner, item, ALL_ITEM_SAVE_COLUMNS);
            } catch (RuntimeException failure) {
                if (firstFailure == null) firstFailure = failure;
            }
        }
        if (firstFailure != null) throw firstFailure;
    }

    public boolean SendSaveItemInfo(long sessionEpoch) {
        if (CItemList.AUDIT_PERSISTENCE) return auditAndSaveDirtyItems(sessionEpoch);
        final CItem[] candidates = _items.dirtyPersistenceCandidates();
        final int ownerId = _owner.getId();
        boolean ready = true;
        RuntimeException firstFailure = null;
        int staged = 0;
        for (int read = 0; read < candidates.length; read++) {
            final CItem item = candidates[read];
            RuntimeException preparationFailure = null;
            try {
                // Only overwrite entries already consumed by this traversal.
                if (prepareAutosaveItem(item)) candidates[staged++] = item;
            } catch (RuntimeException failure) {
                preparationFailure = failure;
            }
            if (staged != 0 && (staged == AUTOSAVE_BATCH_SIZE || preparationFailure != null
                    || read == candidates.length - 1)) {
                try {
                    if (!CacheD.getInstance().saveItemsIfReady(
                            _items, candidates, 0, staged, ownerId, sessionEpoch, ALL_ITEM_SAVE_COLUMNS))
                        ready = false;
                } catch (RuntimeException failure) {
                    if (firstFailure == null) firstFailure = failure;
                }
                staged = 0;
            }
            // Admission errors for the preceding rows take priority.
            if (firstFailure == null && preparationFailure != null) firstFailure = preparationFailure;
        }
        if (firstFailure != null) throw firstFailure;
        return ready;
    }

    private boolean auditAndSaveDirtyItems(long sessionEpoch) {
        boolean ready = true;
        RuntimeException firstFailure = null;
        for (CItem item : getItemSnapshot()) {
            try {
                if (prepareAutosaveItem(item) && !CacheD.getInstance().saveItemIfReady(
                        item, _owner.getId(), sessionEpoch, ALL_ITEM_SAVE_COLUMNS))
                    ready = false;
            } catch (RuntimeException failure) {
                if (firstFailure == null) firstFailure = failure;
            }
        }
        if (firstFailure != null) throw firstFailure;
        return ready;
    }

    /** The autosave membership snapshot may contain an item which has since moved. */
    private boolean prepareAutosaveItem(CItem item) {
        if (item == null) return false;
        final long revision = _items.persistenceRevision();
        final int columns = item.getRecordingColumns();
        if (_items.hasMissedPersistenceChange(item, columns, revision) && CItemList.AUDIT_PERSISTENCE) {
            System.getLogger(CUserInventory.class.getName()).log(System.Logger.Level.WARNING,
                    "Dirty audit missed item {0}, columns {1}", item.getId(), columns);
        }
        // A full dirty image keeps reversions while earlier SQL is in flight.
        return columns != 0 && Have(item);
    }

	@Override
	public synchronized void Pop(CItem item) {
        if (rejectPendingItemTransfer())
            throw new IllegalStateException("Item mutation refused while CacheD transfer pending");
        if (item == null || !_items.Have(item)) return;

        // Acquire the same short reservation used by setEquipped before
        // accepting a deletion that also needs to retire equipped state.
        final boolean reserve = item.isEquipped()
                && !l1j.server.server.storage.CacheD.isItemTransferReplaying();
        if (reserve && !tryBeginEquipmentChange())
            throw new IllegalStateException("Equipment change busy during inventory delete");
        try {
            deleteOwnedItem(item);
        } finally {
            if (reserve) endEquipmentChange();
        }
    }

    private void deleteOwnedItem(CItem item) {
        persistOwnedItemDelete(item);
        finishOwnedItemDeletion(item);
    }

    /** The ordinary drop path stages ground membership before admitting this command. */
    void persistOwnedItemDelete(CItem item) {
        assert Thread.holdsLock(this);
        try {
            CCachedItem.Delete(item);
        } catch (Exception e) {
            throw new IllegalStateException("CacheD inventory delete failed: item=" + item.getId(), e);
        }
    }

    void finishOwnedItemDeletion(CItem item) {
        assert Thread.holdsLock(this);
        if (item.isEquipped()) {
            _owner.getEquipment().retireDeletedEquipment(item);
        }

        final int itemId = item.getItemId();
        _itemCountMap.subtract(itemId, item.getCount());
        _items.Pop(item);

        if (item.HasEndTime()) {
            try {
                l1j.server.server.model.character.scheduler.CInventoryExpiry
                        .getInstance().cancelItem(_owner, item);
            } catch (RuntimeException failure) {
                RECEIPT_NOTICE_LOG.log(java.util.logging.Level.SEVERE,
                        "Accepted inventory expiry cancellation failed", failure);
            }
        }

        if (itemId == 900075) {
            _owner.setPolyRingMaster(false);
            if (_owner.hasSkillEffect(CSkillId.POLY_RING_MASTER)) {
                // The skill end callback owns modifier and visual retirement.
                try { _owner.removeSkillEffect(CSkillId.POLY_RING_MASTER); }
                catch (RuntimeException failure) { receiptNoticeFailed("poly-ring retirement", failure); }
            }
        }

        // Notifications cannot undo an accepted deletion or prevent the
        // caller from unregistering or transferring the detached object.
        try { SC_DeleteInventoryItem.send(_owner, item); }
        catch (RuntimeException failure) { receiptNoticeFailed("delete", failure); }
        if (item.getItem().getWeight() != 0) {
            try { SC_Weight.send(_owner); }
            catch (RuntimeException failure) { receiptNoticeFailed("weight", failure); }
        }
        if (itemId == 900075) {
            try { SC_Ability.send(_owner, 2, false); }
            catch (RuntimeException failure) { receiptNoticeFailed("ability-off-2", failure); }
            try { SC_Ability.send(_owner, 7, false); }
            catch (RuntimeException failure) { receiptNoticeFailed("ability-off-7", failure); }
        }
    }


    /** Compare applied slots with the equipped-instance index under the item gate. */
    public CItem GetRegisteredItemByServerID(int objectId) {
        return _items.GetRegisteredItemByServerID(objectId);
    }

    public boolean SortSelectedByInventoryOrder(CItem[] selected, int count) {
        return _items.SortSelectedByInventoryOrder(selected, count);
    }

    public long GetEquippedObjectCount() {
        return _equippedCountMap.countAll();
    }

	/** Update only the inventory's equipped-template index, under the existing item gate. */
	public void SetEquippedCount(int itemId, boolean equipped) {
		if (equipped) _equippedCountMap.add(itemId, 1);
		else _equippedCountMap.subtract(itemId, 1);
	}

	public boolean IsEquippedByClassID(int id) {
		return _items.IsEquippedByClassID(id);
	}


	/** '축복받은'이 아이템 접두어로 있다면 이를 제거하고 아이템 이름 비교. **/
    public int getNameEquipped(int type2, int type, String name) {
        int count = 0;
        final String normalized = name.replace("축복받은 ", "");
        for (CItem item : GetEquippedItems()) {
            if (item.getItem().getType2() == type2 && item.getItem().getType() == type
                    && item.getName().replace("축복받은 ", "").equals(normalized)) count++;
        }
        return count;
    }

    @Override
    public int getTypeEquipped(int type2, int type) {
        return _items.CountEquipped(type2, type, null);
    }

    public CItem getItemEquipped(int type2, int type) {
        return _items.GetFirstEquippedByType(type2, type);
    }

    public CItem[] getRingEquipped() {
        return _items.GetEquippedByType(2, 9, 4);
    }

	@Deprecated
	public void takeoffEquip(int polyid) {
		_owner.TakeOffItems(polyid);
	}

	public CItem getArrow() {
		return AutoEquipArrowOrBolt(0);
	}

	/** 로봇시스템 **/

	public CItem getSting() {
		return AutoEquipArrowOrBolt(15);
	}

    private CItem AutoEquipArrowOrBolt(int type) {
        final boolean arrow = type == 0;
        final int priorityId = arrow ? _arrowId : _stingId;
        if (priorityId > 0) {
            final CItem selected = _items.GetFirstSelectedAmmunition(priorityId, arrow);
            if (selected != null) return selected;
            if (arrow) _arrowId = 0;
            else _stingId = 0;
        }
        final CItem bullet = _items.GetFirstItemByType(type);
        if (bullet == null) return null;
        final int classId = bullet.getItem().getItemId();
        if (arrow) _arrowId = classId;
        else _stingId = classId;
        SC_ItemName.send(_owner, bullet);
        SC_ServerMessage.send(_owner, 452, bullet.getName());
        return bullet;
    }

	public int getArrowItemId() {
		return _arrowId;
	}

	public void setArrow(int id) {
		_arrowId = id;
	}

	public int getStingItemId() {
		return _stingId;
	}

	public void setSting(int id) {
		_stingId = id;
	}

	// 해당아이템은 드랍불가
	public CItem CaoPenalty() {

		int rnd = GameRandom.nextInt(_items.size());
		CItem penaltyItem = _items.get(rnd);
		
        if (penaltyItem == null || penaltyItem.getItem() == null) return null;
		
		if (penaltyItem.getItem().getItemId() == CItemId.ADENA || NoDropItem.getInstance().isNoDropItem(penaltyItem.getItem().getItemId()) ||
				penaltyItem.getItem().getItemId() == 412315 || penaltyItem.getItem().getItemId() == 301066|| penaltyItem.getItem().getItemId() == 70706
				|| penaltyItem.getItem().getItemId() == 3000248
						|| penaltyItem.getItem().getItemId() == 70708|| penaltyItem.getItem().getItemId() == 80500 || !penaltyItem.getItem().isTradable()) {
			return null;
		}
		if(!CPetDB.is_companion_oblivion(penaltyItem.getId()))			
			return null;
		
        final var companion = _owner.get_companion();
        if (companion != null && companion.get_control_object_id() == penaltyItem.getId()) return null;
        for (Object dollObject : _owner.getDollList().values()) {
            if (dollObject instanceof CMagicDoll) {
                if (penaltyItem.getId() == ((CMagicDoll) dollObject).getItemObjId()) return null;
            }
        }

		_owner.UnequipItem(penaltyItem, false, true);
		return penaltyItem;
	}

    public int getEnchantCount(int id) {
        return _items.GetLastEnchantByClassID(id);
    }

    public CItem get_etc_itemid(int itemId) {
        return _items.GetFirstEtcByClassID(itemId);
    }

    public int checkEquippedcount(int id) {
        return _items.CountEquippedByTemplate(id, 0, 0, false);
    }

	public boolean IsEquippedByClassID(int[] ids) {
		for (int id : ids) {
			if (!IsEquippedByClassID(id)) {
				return false;
			}
		}
		return true;
	}

    public boolean checkEquippedAtOnce(int[] ids) {
        return _items.HasAnyEquippedByClassID(ids);
    }

	public synchronized boolean DeleteItemInInventory(CItem item, int count) {
        if (item == null || count <= 0 || GetByServerID(item.getId()) != item
                || item.getCount() < count) return false;
        return DeleteItemAmount(item, count) == count;
	}

	public synchronized boolean DeleteItemInInventory(CItem[] items, int[] counts) {
        if (items == null || counts == null || items.length != counts.length) return false;
        final int size = items.length;
        // Validate a whole request under the same inventory lock as item mutation.
        // Duplicate object IDs are one combined debit, not separate stale reads.
        for (int i = 0; i < size; i++) {
            final CItem item = items[i];
            if (item == null || counts[i] <= 0 || GetByServerID(item.getId()) != item) return false;
            boolean first = true;
            for (int j = 0; j < i; j++) {
                if (items[j].getId() == item.getId()) {
                    if (items[j] != item) return false;
                    first = false;
                    break;
                }
            }
            if (!first) continue;
            long required = counts[i];
            for (int j = i + 1; j < size; j++) {
                if (items[j] != null && items[j].getId() == item.getId()) {
                    if (items[j] != item || counts[j] <= 0) return false;
                    required += counts[j];
                }
            }
            if (required > item.getCount()) return false;
        }
        for (int i = size - 1; i >= 0; i--) {
            final CItem item = items[i];
            boolean handled = false;
            for (int j = i + 1; j < size; j++)
                if (items[j].getId() == item.getId()) { handled = true; break; }
            if (handled) continue;
            int amount = counts[i];
            for (int j = 0; j < i; j++)
                if (items[j].getId() == item.getId()) amount += counts[j];
            if (DeleteItemAmount(item, amount) != amount) return false;
        }
        return true;
	}
}
