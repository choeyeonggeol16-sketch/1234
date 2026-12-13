package l1j.server.server.model.Instance;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.concurrent.RejectedExecutionException;

import l1j.server.Config;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.inventory.EquipmentTraits;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.world.residence.CHouseLocation;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.model.item.drop.CContributeData;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.item.assembly.CItemAssemblerSendToCLNT;
import l1j.server.server.model.item.doll.DollPotentialEffects;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CItemBookmark;
import l1j.server.server.utils.BytesOutputStream;
import l1j.server.server.utils.ItemPresentOutStream;

public class CItem extends CWorldObject {
    private transient volatile CPetDB petCard;
    public final CPetDB GetPetCard() { return petCard; }
    public final void SetPetCard(CPetDB card) { petCard = card; }


	// Intrusive list membership; only CItemList may modify these links.
	transient volatile CItemList inventoryLinkOwner;
	transient CItem inventoryPrev, inventoryNext;
	transient int inventoryOrder;

    // Only a PC-origin ground transfer sets this source row. The existing
    // CacheD item lane remains the authority until its admitted write settles.
    private transient volatile long groundDropSourceStamp;
    private static final java.util.concurrent.atomic.AtomicLongFieldUpdater<CItem>
            GROUND_DROP_SOURCE = java.util.concurrent.atomic.AtomicLongFieldUpdater.newUpdater(
                    CItem.class, "groundDropSourceStamp");

    public void markGroundDropSource(int sourceId) {
        // Generation prevents a stale query from clearing a later drop of
        // the same source ID. Writers are serialized by the ground monitor.
        final long next = ((groundDropSourceStamp + (1L << 32)) & 0xffffffff00000000L)
                | (sourceId & 0xffffffffL);
        groundDropSourceStamp = next;
    }

    public boolean isGroundDropUnsettled() {
        final long stamp = groundDropSourceStamp;
        final int sourceId = (int) stamp;
        if (sourceId == 0) return false;
        if (l1j.server.server.storage.CacheD.getInstance().isItemPersistencePending(sourceId))
            return true;
        return !GROUND_DROP_SOURCE.compareAndSet(this, stamp, stamp & 0xffffffff00000000L);
    }

    private transient volatile Object groundPickupReservation;
    private static final Object FROZEN_GROUND_PICKUP = new Object();
    private static final java.util.concurrent.atomic.AtomicReferenceFieldUpdater<CItem,Object>
            GROUND_PICKUP_RESERVATION = java.util.concurrent.atomic.AtomicReferenceFieldUpdater.newUpdater(
                    CItem.class, Object.class, "groundPickupReservation");

    public boolean isGroundPickupPending() { return groundPickupReservation != null; }
    public boolean hasGroundPickupReservation(Object token) { return groundPickupReservation == token; }
    public boolean reserveGroundPickup(Object token) {
        return token != null && GROUND_PICKUP_RESERVATION.compareAndSet(this, null, token);
    }
    public void releaseGroundPickup(Object token) {
        if (token != null && token != FROZEN_GROUND_PICKUP)
            GROUND_PICKUP_RESERVATION.compareAndSet(this, token, null);
    }
    public void freezeGroundPickup(Object token) {
        if (token != null) GROUND_PICKUP_RESERVATION.compareAndSet(this, token, FROZEN_GROUND_PICKUP);
    }

	public static String to_simple_description(String name, int bless, int enchant, int elemental, int level) {
		StringBuilder sb = new StringBuilder(name.length() + 32);
		sb.append(get_blessed_description(bless));
		sb.append(get_attribute_enchant_description(elemental));
		sb.append(get_enchant_description(enchant));
		sb.append(name);
		sb.append(get_level_description(level));
		return sb.toString();
	}

	public static String get_level_description(int level) {
		switch (level) {
		case 1:
			return "[1단계]";
		case 2:
			return "[2단계]";
		case 3:
			return "[3단계]";
		case 4:
			return "[4단계]";
		case 5:
			return "[5단계]";
		}
		return "";
	}

	public static String get_enchant_description(int enchant) {
		if (enchant > 0) return "+" + enchant + " ";
		if (enchant < 0) return enchant + " ";
		return "";
	}

	public static String get_blessed_description(int bless) {
		switch (bless) {
		case 0:
			return "축복받은 ";
		case 2:
			return "저주받은 ";
		}
		return "";
	}

	private static final String[] elemental_descriptions = new String[] { "", // 무속성
			"$6115", // 화령1
			"$6116", // 화령2
			"$6117", // 화령3
			"$14361", // 화령4
			"$14365", // 화령5

			"$6118", // 수령1
			"$6119", // 수령2
			"$6120", // 수령3
			"$14362", // 수령4
			"$14366", // 수령5

			"$6121", // 풍령1
			"$6122", // 풍령2
			"$6123", // 풍령3
			"$14363", // 풍령4
			"$14367", // 풍령5

			"$6124", // 지령1
			"$6125", // 지령2
			"$6126", // 지령3
			"$14364", // 지령4
			"$14368", // 지령5
	};

	public static String get_attribute_enchant_description(int attrEnchantLevel) {
		return attrEnchantLevel >= elemental_descriptions.length ? ""
				: attrEnchantLevel < 0 ? "" : elemental_descriptions[attrEnchantLevel];
	}

	private static final int[] _attrMask = new int[] { 0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4 };

	public static int attrEnchantToElementalType(int attrEnchantLevel) {
		return attrEnchantLevel >= 0 && attrEnchantLevel < _attrMask.length
				? _attrMask[attrEnchantLevel] : 0;
	}

	public static int attrEnchantToElementalType(CItem item) {
		return attrEnchantToElementalType(item.getAttrEnchantLevel());
	}

	public static int pureAttrEnchantLevel(int attrEnchantLevel) {
		if (attrEnchantLevel <= 0) return attrEnchantLevel;
		if (attrEnchantLevel >= _attrMask.length) return 0;
		return attrEnchantLevel - ((_attrMask[attrEnchantLevel] - 1) * 5);
	}

	public static int pureAttrEnchantLevel(CItem item) {
		return pureAttrEnchantLevel(item.getAttrEnchantLevel());
	}

	public static boolean equalsElement(CItem item, int elementalType, int elementalValue) {
		int attr = item.getAttrEnchantLevel();
		if (attr <= 0 || attr >= _attrMask.length) return false;
		int type = _attrMask[attr];
		if (type != elementalType)
			return false;

		int value = attr - ((type - 1) * 5);
		return value == elementalValue;
	}

	public static final int CHAOS_SPIRIT = 1;
	public static final int CORRUPT_SPIRIT = 2;
	public static final int BALLACAS_SPIRIT = 3;
	public static final int ANTARAS_SPIRIT = 4;
	public static final int LINDBIOR_SPIRIT = 5;
	public static final int PAPURION_SPIRIT = 6;
	public static final int DEATHKNIGHT_SPIRIT = 7;
	public static final int BAPPOMAT_SPIRIT = 8;
	public static final int BALLOG_SPIRIT = 9;
	public static final int ARES_SPIRIT = 10;

	private static final long serialVersionUID = 1L;

	public boolean _isSecond = false;

	private int _count;

	private int _itemId;

	private CItemConstInfo _item;

	private volatile boolean _isEquipped = false;

	private volatile int _enchantLevel;

	private int _attrenchantLevel;

	private boolean _isIdentified = false;

	private int _durability;

	private int _chargeCount;

	private int _specialEnchant;

	private int _remainingTime;

	// Object accepts legacy serialized Timestamp fields. Live values are immutable ItemTime.
	private volatile Object _lastUsed;
	private volatile Object _endTime;

	/** 패키지상점 **/
	private boolean _isPackage = false;

	private int bless;

	private int _lastWeight;

	/** 인형 착용 여부 **/
	private boolean _isDollOn = false;

    // null for a new item, an immutable primitive page for a loaded row, or
    // its own mutable LastStatus after a caller requests one or SQL writes it.
    private volatile Object _lastStatus;
    private byte savedRow;
    private static final java.util.concurrent.atomic.AtomicReferenceFieldUpdater<CItem, Object>
            STATUS = java.util.concurrent.atomic.AtomicReferenceFieldUpdater.newUpdater(
                    CItem.class, Object.class, "_lastStatus");

    final boolean hasSavedRow() { return _lastStatus != null; }

    final void installSavedRow(int[] page, int offset) {
        if (_lastStatus != null || (offset & ~255) != 0)
            throw new IllegalStateException("Invalid initial item row");
        savedRow = (byte) offset;
        _lastStatus = page;
    }

	public User _cha;

	public CItem() {
		_count = 1;
		_enchantLevel = 0;
		_specialEnchant = 0;
	}

	public CItem(CItemConstInfo item, int count) {
		this();
		setItem(item);
		setCount(count);
	}

	public CItem(CItemConstInfo item) {
		this(item, 1);
	}

	/** Put the item on this exact terrain generation or restore its previous position. */
	public void setItemLocation(int x, int y, CMap map) {
		if (map == null) throw new NullPointerException();
		SetPos(x, y, map);
	}

	/** 인형 착용 여부 **/
	public boolean isDollOn() {
		return _isDollOn;
	}

	public void setDollOn(boolean DollOn) {
		_isDollOn = DollOn;
	}

	/** 인형 착용 여부 **/

	private void notePersistenceChange() {
		final CItemList list = inventoryLinkOwner;
		if (list != null && list.tracksPersistence()) list.notePersistenceChange(this);
	}

    // Existing item APIs expose mutable timestamps, including aliases supplied to their setters.
    /** A write can make a previously reverted live image dirty again when it commits. */
    public void persistedImageChanged() {
        notePersistenceChange();
    }

	public boolean isSpecialEnchantable() {
		return (_specialEnchant & 0xFF) == 1;
	}

	public void setSpecialEnchantable() {
		_specialEnchant = (_specialEnchant & ~0xFF) | 1;
		notePersistenceChange();
	}

	public int getSpecialEnchant() {
		return _specialEnchant;
	}

	public int getSpecialEnchant(int index) {
		return ((_specialEnchant >> (8 * index)) & 0xFF);
	}

	public void setSpecialEnchant(int enchant) {
		_specialEnchant = enchant;
		notePersistenceChange();
	}

	public void setSpecialEnchant(int index, int enchant) {
		if (index < 0 || index > 3) return;
		final int shift = index << 3;
		final int mask = 0xFF << shift;
		_specialEnchant = (_specialEnchant & ~mask) | ((enchant & 0xFF) << shift);
		notePersistenceChange();
	}

	public boolean isIdentified() {
		return _isIdentified;
	}

	public void setIdentified(boolean identified) {
		_isIdentified = identified;
		notePersistenceChange();
	}

	public String getName() {
		return _item.getName();
	}

	public int getCount() {
		return _count;
	}

	public void setCount(int count) {
        for (;;) {
            final CItemList list = inventoryLinkOwner;
            if (list == null) {
                _count = count;
                final CItemList linked = inventoryLinkOwner;
                if (linked != null) linked.invalidateCarryingWeight();
                notePersistenceChange();
                return;
            }
            synchronized (list) {
                if (inventoryLinkOwner != list) continue;
                if (_count == count) return;
                final int before = list.weightBeforeChange(this);
                _count = count;
                list.weightChanged(this, before);
                notePersistenceChange();
                return;
            }
        }
	}

	/** OFF-style quantity validation; callers retain the inventory/warehouse lock. */
    public static boolean CanMergeStack(CItem a,CItem b) {
        return a != null && b != null && !a.isEquipped() && !b.isEquipped() && a.isStackable() && b.isStackable() && a.getItemId()==b.getItemId()
                && a.isIdentified()==b.isIdentified() && a.get_durability()==b.get_durability()
                && a.getKeyId()==b.getKeyId() && a.getEnchantLevel()==b.getEnchantLevel() && a.getBless()==b.getBless()
                && a.getAttrEnchantLevel()==b.getAttrEnchantLevel() && a.getSpecialEnchant()==b.getSpecialEnchant()
                && a.getChargeCount()==b.getChargeCount() && a.getRemainingTime()==b.getRemainingTime()
                && a.get_bless_level()==b.get_bless_level() && a.get_bless_level2()==b.get_bless_level2()
                && a.get_item_level()==b.get_item_level() && a.isPackage()==b.isPackage()
                && java.util.Objects.equals(a.GetEndTimeValue(), b.GetEndTimeValue())
                && java.util.Objects.equals(a.GetLastUsedValue(), b.GetLastUsedValue())
                && java.util.Objects.equals(a.getHotel_Town(),b.getHotel_Town());
    }

    /** Matches the initialized image of an ordinary new stack without an expiry timestamp. */
    public boolean CanMergeNewStack(CItemConstInfo template, int chargeCount, int remainingTime) {
        return template != null && !isEquipped() && isStackable() && template.isStackable()
                && getItemId() == template.getItemId() && isIdentified() && get_durability() == 0
                && getKeyId() == 0 && getEnchantLevel() == 0 && getBless() == template.getBless()
                && getAttrEnchantLevel() == 0 && getSpecialEnchant() == 0
                && getChargeCount() == chargeCount && getRemainingTime() == remainingTime
                && get_bless_level() == 0 && get_bless_level2() == 0
                && get_item_level() == 0 && !isPackage()
                && !HasEndTime() && !HasLastUsed() && getHotel_Town() == null;
    }

    /** Source-side quantity/equipment admission only. Caller owns the source lock.
     * Ownership, destination limits and durable transfer gates remain separate.
     */
    public boolean IsTransferableAmount(int amount) {
        final int available = getCount();
        return available > 0 && amount > 0 && amount <= available
                && !isEquipped() && (isStackable() || amount == 1);
    }

	public boolean IsAddableAmount(int amount) {
		final int before = _count;
		final long after = (long) before + amount;
		return before >= 0 && after >= 0 && after <= CInventory.MAX_AMOUNT;
	}

	public boolean AddAmount(int amount) {
		final int before = _count;
		final long after = (long) before + amount;
		if (before < 0 || after < 0 || after > CInventory.MAX_AMOUNT) return false;
		setCount((int) after);
		return true;
	}

	public boolean isEquipped() {
		return _isEquipped;
	}

	public void setEquipped(boolean equipped) {
        for (;;) {
            final CItemList list = inventoryLinkOwner;
            if (list == null) {
                _isEquipped = equipped;
                final CItemList linked = inventoryLinkOwner;
                if (linked != null) linked.invalidateEquippedAfterDetachedChange();
                notePersistenceChange();
                return;
            }
            synchronized (list) {
                if (inventoryLinkOwner != list) continue;
                if (_isEquipped == equipped) return;
                _isEquipped = equipped;
                list.equippedChanged(this);
                notePersistenceChange();
                return;
            }
        }
	}

	public CItemConstInfo getItem() {
		return _item;
	}

	public void setItem(CItemConstInfo item) {
        final int id = item.getItemId();
        if (_itemId != id) petCard = null;
        for (;;) {
            final CItemList list = inventoryLinkOwner;
            if (list == null) {
                _item = item;
                _itemId = id;
                final CItemList linked = inventoryLinkOwner;
                if (linked != null) linked.invalidateLookupAfterDetachedChange();
                notePersistenceChange();
                return;
            }
            synchronized (list) {
                if (inventoryLinkOwner != list) continue;
                final int before = list.weightBeforeChange(this);
                final int previousId = _itemId;
                final CItemConstInfo previousTemplate = _item;
                _item = item;
                _itemId = id;
                list.lookupKeyChanged(this, previousId, previousTemplate);
                list.weightChanged(this, before);
                notePersistenceChange();
                return;
            }
        }
	}

	public int getItemId() {
		return _itemId;
	}

	public void setItemId(int itemId) {
        for (;;) {
            final CItemList list = inventoryLinkOwner;
            if (list == null) {
                _itemId = itemId;
                final CItemList linked = inventoryLinkOwner;
                if (linked != null) linked.invalidateLookupAfterDetachedChange();
                notePersistenceChange();
                return;
            }
            synchronized (list) {
                if (inventoryLinkOwner != list) continue;
                final int previousId = _itemId;
                _itemId = itemId;
                list.lookupKeyChanged(this, previousId, _item);
                notePersistenceChange();
                return;
            }
        }
	}

    @Override
    public void setId(int id) {
        if (getId() != id) petCard = null;
        for (;;) {
            final CItemList list = inventoryLinkOwner;
            if (list == null) {
                super.setId(id);
                final CItemList linked = inventoryLinkOwner;
                if (linked != null) linked.invalidateObjectIdIndex();
                notePersistenceChange();
                return;
            }
            synchronized (list) {
                if (inventoryLinkOwner != list) continue;
                final int previousId = getId();
                super.setId(id);
                list.objectIdChanged(this, previousId);
                list.notePersistenceObjectIdChange(this, previousId);
                return;
            }
        }
    }

	public boolean isStackable() {
		return _item.isStackable();
	}

	@Override
	public void onAction(User player) {
	}

	public int getEnchantLevel() {
		return _enchantLevel;
	}

	public void setEnchantLevel(int enchantLevel) {
		_enchantLevel = enchantLevel;
		notePersistenceChange();
	}

	public int getAttrEnchantLevel() {
		return _attrenchantLevel;
	}

	public int getHitModifierByAttrEnchant() {
		if (getAttrEnchantLevel() == 0) {
			return 0;
		} else if (getAttrEnchantLevel() % 3 == 0) {
			return 3;
		}

		return getAttrEnchantLevel() % 3;
	}


	public int get_gfxid() {
		return _item.getGfxId();
	}

	public int get_durability() {
		return _durability;
	}

    /** Initial charge for a newly created row, not an existing transfer. */
    public int GetInitialChargeCount(int classId) {
        return GetInitialChargeCount(getItem(), classId);
    }

    public static int GetInitialChargeCount(CItemConstInfo template) {
        return GetInitialChargeCount(template, template.getItemId());
    }

    private static int GetInitialChargeCount(CItemConstInfo template, int classId) {
        return classId == 20383 ? 50 : template.getMaxChargeCount();
    }

    /**
     * Copy the shared persistent item attributes, not owner, identity, template,
     * equipment state, key ID or inventory membership.
     * Time values are immutable. Expiry is optional because PC replay must
     * cancel the old timer before changing it.
     */
    public final void CopyItemAttributesFrom(CItem source, int count, int charge,
            boolean copyPackage, boolean copyExpiry) {
        if (getId() == source.getId() && getItemId() == source.getItemId())
            petCard = source.petCard;
        setCount(count);
        setEnchantLevel(source.getEnchantLevel());
        setIdentified(source.isIdentified());
        set_durability(source.get_durability());
        setChargeCount(charge);
        setRemainingTime(source.getRemainingTime());
        SetLastUsedValue(source.GetLastUsedValue());
        setBless(source.getBless());
        setAttrEnchantLevel(source.getAttrEnchantLevel());
        setSpecialEnchant(source.getSpecialEnchant());
        if (copyPackage) setPackage(source.isPackage());
        set_bless_level(source.get_bless_level());
        set_bless_level2(source.get_bless_level2());
        if (copyExpiry) SetEndTimeValue(source.GetEndTimeValue());
        set_item_level(source.get_item_level());
        setHotel_Town(source.getHotel_Town());
    }

    /** Detached image only; a new reward may still have an unassigned ID.
     * Callers publishing or persisting a row must validate/reserve its ID.
     */
    public final CItem CopyDetachedImage(int id, int count, int charge) {
        CItem result = CItemFactory.Add(id, getItem());
        result.CopyItemAttributesFrom(this, count, charge, true, false);
        result.setKeyId(getKeyId());
        result.SetEndTimeValue(GetEndTimeValue());
        return result;
    }

	public int getChargeCount() {
		return _chargeCount;
	}

	public void setChargeCount(int i) {
		_chargeCount = i;
		notePersistenceChange();
	}

	public int getRemainingTime() {
		return _remainingTime;
	}

	public void setRemainingTime(int i) {
		_remainingTime = i;
		notePersistenceChange();
	}

	public void setLastUsed(Timestamp t) {
		SetLastUsedValue(ItemTime.fromTimestamp(t));
	}

	public Timestamp getLastUsed() {
		return ItemTime.toTimestamp(GetLastUsedValue());
	}

	public final boolean HasLastUsed() { return _lastUsed != null; }

	public final ItemTime GetLastUsedValue() { return (ItemTime) _lastUsed; }

	public final void SetLastUsedMillis(long millis) { SetLastUsedValue(ItemTime.ofMillis(millis)); }

	public final void SetLastUsedValue(ItemTime time) {
		if (_lastUsed != time) _lastUsed = time;
		notePersistenceChange();
	}

	public int getBless() {
		return bless;
	}

	public void setBless(int i) {
		bless = i;
		notePersistenceChange();
	}

	public int getLastWeight() {
		return _lastWeight;
	}

	public void setLastWeight(int weight) {
		_lastWeight = weight;
	}

    private static final long NO_INITIAL_EXPIRY = Long.MIN_VALUE;

    /** A zero or negative configured duration still creates an expiry timestamp. */
    public static boolean HasOrdinaryNewItemExpiry(int itemId) {
        return GetInitialLifetimeMillis(itemId, true) != NO_INITIAL_EXPIRY;
    }

    public static int GetInitialRemainingTime(CItemConstInfo template) {
        return template.getType2() == 0 && template.getType() == 2
                ? template.getLightFuel() : template.getMaxUseTime();
    }

    /** New-item initialization only: transfers must preserve existing lifetime and fuel. */
    public static void InitializeNewItemLifetimeAndFuel(CItem item, boolean ordinary) {
        final long lifetime = GetInitialLifetimeMillis(item.getItemId(), ordinary);
        if (lifetime != NO_INITIAL_EXPIRY) {
            item.SetEndTimeMillis(Math.addExact(System.currentTimeMillis(), lifetime));
        }
        item.setRemainingTime(GetInitialRemainingTime(item.getItem()));
    }

    private static long GetInitialLifetimeMillis(int itemId, boolean ordinary) {
        return switch (itemId) {
            case 3000048 -> 60_000L * 1439; // 꼬마 요정의 마음
            case CItemId.KILLTON_CONTRACT, CItemId.MERIN_CONTRACT -> 60_000L * 60;
            default -> ordinary ? GetOrdinaryItemLifetimeMillis(itemId) : NO_INITIAL_EXPIRY;
        };
    }

    private static long GetOrdinaryItemLifetimeMillis(int itemId) {
        return switch (itemId) {
            case 80500 -> 60_000L * 120;
            case 555000, 555001, 555002, 555003 -> 60_000L * Config.영웅유물;
            case 100036, 500210, CItemId.DRAGON_KEY, 490012, 490013, 490014, 40312 -> 60_000L * 180;
            case 30022, 30023, 30024, 30025 -> 60_000L * 300;
            case 22328, 22329, 22330, 22331, 22332, 22333, 22334, 22335,
                    1126, 1127, 1128, 1129, 1130, 1131, 1132, 1133,
                    20282, 7, 105, 120, 156, 174, 224, 203012, 3000213, 45452 -> 60_000L * 4320;
            case 45453 -> 60_000L * 360;
            case 45451, 41922, 41923, 41924, 41925, 3000209, 775, 774, 773, 772 -> 60_000L * 1440;
            case 3000214 -> 60_000L * 8640;
            case 210095, 2100950, 2100951, 2100952, 2100953 -> 60_000L * 180;
            // 신규 초보자 무기
            case 7000137, 7000138, 7000139, 7000140, 7000141, 7000142, 7000143, 7000144,
                    505001, 505002, 505003, 505004, 505005, 505006, 505007, 505008 -> 20_000L * 1440;
            default -> NO_INITIAL_EXPIRY;
        };
    }

	public Timestamp getEndTime() {
		return ItemTime.toTimestamp(GetEndTimeValue());
	}

	public void setEndTime(Timestamp t) {
		SetEndTimeValue(ItemTime.fromTimestamp(t));
	}

	public final boolean HasEndTime() { return _endTime != null; }

	public final ItemTime GetEndTimeValue() { return (ItemTime) _endTime; }

	public final void SetEndTimeMillis(long millis) { SetEndTimeValue(ItemTime.ofMillis(millis)); }

	public final void SetEndTimeValue(ItemTime time) {
		if (_endTime != time) _endTime = time;
		notePersistenceChange();
	}

    // A materialized LastStatus was never Java-serializable. Do not let
    // default Java serialization export other rows of a shared login page.
    private void writeObject(java.io.ObjectOutputStream out) throws IOException {
        if (_lastStatus instanceof int[])
            throw new java.io.NotSerializableException(LastStatus.class.getName());
        out.defaultWriteObject();
    }

	private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
		in.defaultReadObject();
		if (_lastUsed instanceof Timestamp time) _lastUsed = ItemTime.fromTimestamp(time);
		if (_endTime instanceof Timestamp time) _endTime = ItemTime.fromTimestamp(time);
	}

	/** 패키지상점 **/
	public boolean isPackage() {
		return _isPackage;
	}

	public void setPackage(boolean _isPackage) {
		this._isPackage = _isPackage;
		notePersistenceChange();
	}

	private long _itemdelay3;

	public long getItemdelay3() {
		return _itemdelay3;
	}

	public void setItemdelay3(long itemdelay3) {
		_itemdelay3 = itemdelay3;
	}

	public int getMr() {
		return getMrAtEnchant(getEnchantLevel());
	}

	public int getMrAtEnchant(int enchant) {
        final int scale = EquipmentTraits.forItem(getItemId()).mrPerEnchant();
        return Math.max(0, _item.get_mdef() + enchant * scale);
	}

	public int addhp() {
		int hp = _item.get_addhp();

		return hp;
	}

	public int addmp() {
		int mp = _item.get_addmp();
		return mp;
	}

	public int addsp() {
		int sp = _item.get_addsp();
		return sp;
	}

	public void set_durability(int i) {
		if (i < 0) {
			i = 0;
		}

		if (i > 127) {
			i = 127;
		}
		_durability = i;
		notePersistenceChange();
	}

	public int getWeight() {
		if (getItem().getWeight() == 0) {
			return 0;
		} else {
			return (int) Math.clamp((long) getCount() * getItem().getWeight() / 1000L, 1L, Integer.MAX_VALUE);
		}
	}

	public class LastStatus {
		public int count;
		public int itemId;
		public boolean isEquipped = false;
		public int enchantLevel;
		public boolean isIdentified = true;
		public int durability;
		public int chargeCount;
		public int remainingTime;
		public ItemTime lastUsed;
		public int bless;
		public int attrenchantLevel;
		public int specialEnchant;
		public int bless_level;
		public int bless_level2;
		public ItemTime endTime;
		/** 특수 인챈트 시스템 **/
		public int item_level;
		/** 여관 열쇠 리뉴얼 **/
		public String town_name;
		public boolean _isPackage;

		public synchronized void updateAll() {
			count = getCount();
			itemId = getItemId();
			isEquipped = isEquipped();
			isIdentified = isIdentified();
			enchantLevel = getEnchantLevel();
			durability = get_durability();
			chargeCount = getChargeCount();
			remainingTime = getRemainingTime();
			lastUsed = GetLastUsedValue();
			bless = getBless();
			attrenchantLevel = getAttrEnchantLevel();
			specialEnchant = getSpecialEnchant();
			endTime = GetEndTimeValue();
			bless_level = get_bless_level();
			bless_level2 = get_bless_level2();
			_isPackage = isPackage();
			item_level = get_item_level();
			/** 여관 열쇠 리뉴얼 **/
			town_name = getHotel_Town();
		}

		public void updateSpecialEnchant() {
			specialEnchant = getSpecialEnchant();
		}

		public void updateCount() {
			count = getCount();
		}

		public void updateItemId() {
			itemId = getItemId();
		}

		public void updateEquipped() {
			isEquipped = isEquipped();
		}

		public void updateIdentified() {
			isIdentified = isIdentified();
		}

		public void updateEnchantLevel() {
			enchantLevel = getEnchantLevel();
		}

		public void updateDuraility() {
			durability = get_durability();
		}

		public void updateChargeCount() {
			chargeCount = getChargeCount();
		}

		public void updateRemainingTime() {
			remainingTime = getRemainingTime();
		}

		public void updateLastUsed() {
			lastUsed = GetLastUsedValue();
		}

		public void updateBless() {
			bless = getBless();
		}

		public void updateAttrEnchantLevel() {
			attrenchantLevel = getAttrEnchantLevel();
		}

		public void updateEndTime() {
			endTime = GetEndTimeValue();
		}

		public void update_bless_level() {
			bless_level = get_bless_level();
		}
		public void update_bless_level2() {
			bless_level2 = get_bless_level2();
		}
		
		public void updatePackage() {
		   _isPackage = isPackage();
		}

		/** 특수 인챈트 시스템 **/
		public void update_item_level() {
			item_level = get_item_level();
		}

		/** 특수 인챈트 시스템 **/

		/** 여관 열쇠 리뉴얼 **/
		public void update_town_name() {
			town_name = getHotel_Town();
		}/** 여관 열쇠 리뉴얼 **/
	}

    public LastStatus getLastStatus() {
        Object saved = _lastStatus;
        if (saved instanceof LastStatus status) return status;
        LastStatus expanded = new LastStatus();
        if (saved instanceof int[] page)
            CItemFactory.expand(expanded, page, Byte.toUnsignedInt(savedRow));
        // The only transition after publication is to a permanent mutable
        // status. No item monitor is taken under the CacheD acknowledgement.
        return STATUS.compareAndSet(this, saved, expanded) ? expanded : (LastStatus) _lastStatus;
    }

	public int getRecordingColumns() {
		// LastStatus is the persisted item image, not the client display.
		// Every field compared by CTransaction.verifyItemPreimage must be
		// accounted for before a receipt-guarded item use.
        Object saved = _lastStatus;
        if (!(saved instanceof LastStatus)) {
            int dirty = CItemFactory.changes(this, (int[]) saved, Byte.toUnsignedInt(savedRow));
            if (_lastStatus == saved) return dirty;
            // A concurrent write promoted the record while the fields were read.
        }
        final LastStatus snapshot = getLastStatus();
		synchronized (snapshot) {
			int column = 0;
			if (getCount() != snapshot.count) column |= CUserInventory.COL_COUNT;
			if (getItemId() != snapshot.itemId) column |= CUserInventory.COL_ITEMID;
			if (isEquipped() != snapshot.isEquipped) column |= CUserInventory.COL_EQUIPPED;
			if (getEnchantLevel() != snapshot.enchantLevel) column |= CUserInventory.COL_ENCHANTLVL;
			if (get_durability() != snapshot.durability) column |= CUserInventory.COL_DURABILITY;
			if (getChargeCount() != snapshot.chargeCount) column |= CUserInventory.COL_CHARGE_COUNT;
			if (!java.util.Objects.equals(GetLastUsedValue(), snapshot.lastUsed))
				column |= CUserInventory.COL_DELAY_EFFECT;
			if (isIdentified() != snapshot.isIdentified) column |= CUserInventory.COL_IS_ID;
			if (getRemainingTime() != snapshot.remainingTime) column |= CUserInventory.COL_REMAINING_TIME;
			if (getBless() != snapshot.bless) column |= CUserInventory.COL_BLESS;
			if (getAttrEnchantLevel() != snapshot.attrenchantLevel) column |= CUserInventory.COL_ATTRENCHANTLVL;
			if (getSpecialEnchant() != snapshot.specialEnchant) column |= CUserInventory.COL_SPECIAL_ENCHANT;
			if (get_bless_level() != snapshot.bless_level) column |= CUserInventory.COL_BLESS_LEVEL;
			if (get_bless_level2() != snapshot.bless_level2) column |= CUserInventory.COL_BLESS_LEVEL2;
			if (!java.util.Objects.equals(GetEndTimeValue(), snapshot.endTime))
				column |= CUserInventory.COL_END_TIME;
			if (isPackage() != snapshot._isPackage) column |= CUserInventory.COL_PACKAGE;
			if (get_item_level() != snapshot.item_level) column |= CUserInventory.COL_ITEM_LEVEL;
			if (!java.util.Objects.equals(getHotel_Town(), snapshot.town_name))
				column |= CUserInventory.COL_HOTEL_TOWN;
			return column;
		}
	}

    public String getNumberedViewName(int count) {
        return CItemAssemblerSendToCLNT.AssembleViewName(this, count);
    }

	public String getViewName() {
		return getNumberedViewName(_count);
	}

	public String getLogName() {
		return getNumberedName(_count);
	}

    public String getNumberedName(int count) {
        return CItemAssemblerSendToCLNT.AssembleNumberedName(this, count);
    }

	public static int presentationCode = 0;

	public byte[] getStatusBytes2() {
		return CItemAssemblerSendToCLNT.AssembleBriefItemInfo(this);
	}
	
	

	@SuppressWarnings("deprecation")
	public byte[] getStatusBytes() {
		return CItemAssemblerSendToCLNT.AssembleItemInfo(this);
	}


	public void 잠재력(ItemPresentOutStream 템) {
		if (Config.잠재력활성화) DollPotentialEffects.writeTooltip(템, get_item_level());
	}
	
	private boolean _isNowLighting = false;

	public boolean isNowLighting() {
		return _isNowLighting;
	}

	public void setNowLighting(boolean flag) {
		_isNowLighting = flag;
	}

	private int _DropMobId = 0;

	public int isDropMobId() {
		return _DropMobId;
	}

	public void setDropMobId(int i) {
		_DropMobId = i;
	}

	private int _keyId = 0;

	public int getKeyId() {
		return _keyId;
	}

	public void setKeyId(int i) {
		_keyId = i;
	}

	private boolean armor_set;

	public boolean get_armor_set() {
		return armor_set;
	}

	public void set_armor_set(boolean b) {
		this.armor_set = b;
	}

	private boolean main_set_armor;

	public boolean get_main_set_armor() {
		return main_set_armor;
	}

	public void set_main_set_armor(boolean b) {
		this.main_set_armor = b;
	}

	private int bless_level;

	public int get_bless_level() {
		return bless_level;
	}

	public void set_bless_level(int i) {
		this.bless_level = i;
		notePersistenceChange();
	}
	
	private int bless_level2;

	public int get_bless_level2() {
		return bless_level2;
	}

	public void set_bless_level2(int i) {
		this.bless_level2 = i;
		notePersistenceChange();
	}
	
	/** 특수 인챈트 시스템 **/
	private int item_level;

	public int get_item_level() {
		return item_level;
	}

	public void set_item_level(int i) {
		this.item_level = i;
		notePersistenceChange();
	}

	/** 특수 인챈트 시스템 **/

	private String _Hotel_Town;

	public String getHotel_Town() {
		return _Hotel_Town;
	}

	public void setHotel_Town(String name) {
		_Hotel_Town = name;
		notePersistenceChange();
	}

	private ArrayList<CItemBookmark> _bookmarks;

	public synchronized ArrayList<CItemBookmark> getBookMark() {
        if (_bookmarks == null) _bookmarks = new ArrayList<CItemBookmark>();
		return _bookmarks;
	}

	public synchronized void addBookMark(CItemBookmark list) {
		getBookMark().add(list);
	}

	public byte[] getStatusBytes(User pc) {
		return CItemAssemblerSendToCLNT.AssembleItemForPc(this, pc);
	}

	

	public int getAttrEnchantBit(int attr) {
		int attr_bit = 0;
		int result_bit = 0;
		if (attr >= 1 && attr <= 5) {
			attr_bit = 1;
		}
		if (attr >= 6 && attr <= 10) {
			attr_bit = 2;
			attr = attr - 5;
		}
		if (attr >= 11 && attr <= 15) {
			attr_bit = 3;
			attr = attr - 10;
		}
		if (attr >= 16 && attr <= 20) {
			attr_bit = 4;
			attr = attr - 15;
		}

		if (attr > 0) {
			result_bit = attr_bit + (16 * attr);
		}

		return result_bit;
	}

	private int _openEffect = 0;

	public void setOpenEffect(int i) {
		_openEffect = i;
	}

	public int getOpenEffect() {
		return _openEffect;
	}

	public byte[] serialize() {
		byte[] data = null;
		BytesOutputStream os = null;
		try {
			os = new BytesOutputStream(128);
			os.write(0x08); // object_id
			os.writeBit(getId());
			os.write(0x10); // name_id
			os.writeBit(_item.getItemDescId());
			os.write(0x18); // db_id
			os.writeBit(getId());
			os.write(0x20); // count
			os.writeBit(_count);
			/*
			 * os.write(0x28); // interact_type os.writeBit(_item.getUseType());
			 * os.write(0x30); // number_of_use os.writeBit(0);
			 */
			os.write(0x28);
			os.writeBit(_item.getUseType());

			os.write(0x38); // icon_id
			os.writeBit(_item.getGfxId());
			os.write(0x40); // bless_code_for_display
			os.writeBit(bless);

			/**
			 * 2 : 교환 불가 4 : 삭제 불가 8 : 인챈 불가 16 : 창고 보관 가능 32 : 봉인 64 : 특수 봉인
			 **/
			os.write(0x48); // attribute_bit_set
			int bit = (!_item.isTradable() ? 2 : 16) | (_item.isCantDelete() ? 4 : 0)
					| (_item.get_safeenchant() < 0 ? 8 : 0) | (isIdentified() ? 1 : 0);
			os.writeBit(bit);

			os.write(0x50); // attribute_bit_set_ex(usetype)
			if (_item.isEndedTimeMessage())
				os.writeBit(0x01); // 각인
			else
				os.writeBit(0x08); // 낚시
			os.write(0x58); // is_timeout
			os.writeB(false);
			/*
			 * os.write(0x60); // category os.writeBit(0x1); os.write(0x68); // enchant
			 * os.writeBit(1);
			 */

			/**
			 * 0:창고불가 2:특수가능 3:개인/특수가능 7:개인/혈/특수가능
			 **/
			os.write(0x70); // deposit
			os.write(0x03);
			/*
			 * os.write(0x78); // overlay_surf_id os.writeBit(0); os.writeBit(0x80); //
			 * elemental_enchant_type os.writeBit(0x01); os.writeBit(0x88); //
			 * elemental_enchant_value os.writeBit(0x05);
			 */
			/*
			 * os.writeBit(0x8A); // description byte[] tmp = getStatusBytes();
			 * os.writeBit(tmp.length); os.write(tmp); tmp = null;
			 */
			os.writeBit(0x92); // extra_description
			os.writeS2(getViewName());
			/*
			 * os.writeBit(0x92); // description os.writeS2(getViewName());
			 * if(isIdentified()){ os.writeBit(0x9A); // extra_description byte[] tmp =
			 * getStatusBytes(); os.writeBit(tmp.length); os.write(tmp); tmp = null; }
			 * os.writeBit(0xA0); // left_time_for_pre_notify os.writeBit(100);
			 */
			data = os.toArray();
		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			os.close();
			os.dispose();
		}
		return data;
	}
	public int getStatusBit()
	  {
	    int b = 0;
	    if (!getItem().isTradable()) {
	      b += 2;
	    }
	    if (getItem().isCantDelete()) {
	      b += 4;
	    }
	    if (getItem().get_safeenchant() < 0) {
	      b += 8;
	    }
	    int bless = getBless();
	    if (bless >= 128) {
	      b = 46;
	    }
	    if (isIdentified()) {
	      b++;
	    }
	    return b;
	  }
	  
	  public int getTradeBit()
	  {
	    int b = 2;
	    if (getBless() >= 128) {
	      b = 3;
	    } else if (!getItem().isTradable()) {
	      b = 3;
	    } else if (getItem().isTradable()) {
	      b = 7;
	    }
	    return b;
	  }
	
	

	private static int _instanceType = -1;

	@Override
	public int getObjectTypeMask() {
		return _instanceType == -1 ? _instanceType = super.getObjectTypeMask() | CObjectType.ITEMINSTANCE : _instanceType;
	}

	private boolean m_is_give = false;

	public boolean isGiveItem() {
		return m_is_give;
	}

	public void setGiveItem(boolean is_give) {
		m_is_give = is_give;
	}

	public boolean isCanbeDmg() {
		boolean result = getItem().get_canbedmg() == 0 ? true : false;

		return result;
	}

	private boolean not_pick_up_item = false;

	public boolean is_Not_PickUp_Item() {
		return this.not_pick_up_item;
	}

	public void set_Not_PickUp_Item(boolean is_not) {
		this.not_pick_up_item = is_not;
	}

	public boolean isUndeadDmg() {
		boolean result = false;

		if (getItem().getMaterial() == 14 || getItem().getMaterial() == 17 || getItem().getMaterial() == 22)
			result = true;

		return result;
	}
	
	/**
	 * 인형 옵션 처리
	 * @param os
	 * @param itemId
	 */
	
	// 인형별 숫자는 절대 여기 넣지 않는다.
	// 옵션 종류 -> 패킷 표기 방식만 한 번 정의한다.
	
	// [클라이언트가 보낸 조작값이 들어와도 1~20 밖은 절대 반환 안 함
	// 네이밍 테이블 기준: type 1~4(화/수/풍/지), 단계 1~5 → 레벨 1~20
	public static int calculateElementalEnchant(int elementType, int elementalValue) {
	    if (elementType < 1 || elementType > 4)   return 0;
	    if (elementalValue < 1 || elementalValue > 5) return 0;
	    final int level = (elementType - 1) * 5 + elementalValue; 
	    return (level >= 1 && level <= 20) ? level : 0;
	}
	
	//  방어 — 어디서 호출되든 1~20 밖 값은 저장 차단
	public void setAttrEnchantLevel(int level) {
	    if (level < 0 || level > 20) {
	        System.out.println("[속성인챈트] 비정상 레벨 저장 시도 차단: " + level);
	        return;
	    }
	    _attrenchantLevel = level;
	    notePersistenceChange();
	}
	
	public transient double _expBonusDeltaExp = 0.0;
	
	public static final int TIMER_GROUND_DELETE = 1;
    public static final int TIMER_CONTRIBUTE_EXPIRE = 2;

	/*
	 * ground timer generation.
	 * item을 줍거나 다시 드랍했을 때 예전 CIO timer를 O(1) stale 처리한다.
	 * 별도 Future/Handle/Map을 item마다 들고 있지 않는다.
	 */
	private volatile int _groundDeleteTimerGeneration;
    private static final java.util.concurrent.atomic.AtomicIntegerFieldUpdater<CItem>
            GROUND_DELETE_GENERATION = java.util.concurrent.atomic.AtomicIntegerFieldUpdater.newUpdater(
                    CItem.class, "_groundDeleteTimerGeneration");
	
	@Override
	public void onPerceive(User viewer) {
		if (viewer != null) CGroundInventory.reconcileItem(viewer, this, false);
	}

	/**
	 * 지면에 실제 spawn된 아이템만 삭제 타이머를 건다.
	 */
	public void OnSpawned() {
        OnSpawned(false);
    }

    public void OnSpawned(boolean restoring) {
		if (getId() <= 0 || getX() == 0) {
			return;
		}

        // Rights also expire on non-deleting maps, in houses and on 40515.
        final CContributeData rights = _contributeData;
        // A rejected transfer reattaches the same world identity. Its
        // contribution timer was never cancelled by the temporary unlink.
        if (!restoring && rights != null) rights.AddTimer(this);

		// 정령의 돌 제외.
		if (getItemId() == 40515) {
			return;
		}

		final String type = Config.ALT_ITEM_DELETION_TYPE;

		if (!"std".equalsIgnoreCase(type)
				&& !"auto".equalsIgnoreCase(type)) {
			return;
		}
		AddTimer(TIMER_GROUND_DELETE, groundDeleteDelayMs());
	}

	/**
	 * 실제 timing wheel 소유권은 CIOThreadCallback.
	 * ItemInstance는 primitive generation만 가진다.
	 */
	public void AddTimer(int timerId, long delayMs) {
		if (delayMs <= 0L || getId() <= 0) {
			return;
		}

		switch (timerId) {
		case TIMER_GROUND_DELETE: {
			final int generation = nextGroundDeleteTimerGeneration();
            if (!CIOThreadCallback.getInstance().scheduleItemTimer(this, timerId, generation, delayMs))
                throw new RejectedExecutionException("Ground delete timer admission failed: " + getId());
			break;
		}
		default:
			break;
		}
	}

	/**
	 * 특정 Item timer 무효화.
	 * wheel에서 물리적으로 제거할 필요 없이 generation mismatch로 폐기한다.
	 */
	public void CancelTimer(int timerId) {
		switch (timerId) {
		case TIMER_GROUND_DELETE:
			nextGroundDeleteTimerGeneration();
			break;

		default:
			break;
		}
	}

	/**
	 * CIO ItemTimerTask가 world object를 다시 확인한 후 여기로 진입한다.
	 */
	public void TimerExpired(
			int timerId,
			int generation) {

		switch (timerId) {
        case TIMER_CONTRIBUTE_EXPIRE: {
            final CContributeData rights = _contributeData;
            if (rights != null) rights.TimerExpired(this, generation);
            break;
        }
		case TIMER_GROUND_DELETE:
			if (!isItemTimerCurrent(timerId, generation)) {
				return;
			}

			deleteGroundItem(generation);
			break;

		default:
			break;
		}
	}

	/**
	 * 이 메서드는 지면에 존재하는 item 삭제용이다.
	 */
    public void Delete() {
        deleteGroundItem(0);
    }

    /** A timer must validate its generation again under the tile monitor.
     * Zero denotes explicit deletion, not a timing-wheel callback.
     */
    private void deleteGroundItem(int generation) {
        final int x = getX();
        if (x == 0) return;
        final int y = getY();
        final short mapId = getMapId();
        final CWorld world = CWorld.getInstance();
        final CGroundInventory ground = world.findGroundInventory(x, y, mapId);
        if (ground == null) return;
        // Preserve the original visibility scan outside the tile monitor.
        // Its result can only affect this exact generation after revalidation.
        boolean deferForViewer = false;
        if (generation != 0) {
            if (world.findObject(getId()) != this || getItemId() == 40515) return;
            if ("auto".equalsIgnoreCase(Config.ALT_ITEM_DELETION_TYPE)) {
                if (CHouseLocation.isInHouse(x, y, mapId)) return;
                deferForViewer = world.getClusterGrid().hasNearbyPlayer(this, Config.ALT_ITEM_DELETION_RANGE);
            }
        }
        synchronized (ground) {
            if ((generation != 0 && generation != _groundDeleteTimerGeneration)
                    || getX() != x || getY() != y || getMapId() != mapId
                    || world != CWorld.getInstance()
                    || world.findGroundInventory(x, y, mapId) != ground
                    || ground.GetByServerID(getId()) != this) return;
            if (generation != 0 && (world.findObject(getId()) != this || getItemId() == 40515)) return;
            if (deferForViewer) {
                AddTimer(TIMER_GROUND_DELETE, groundDeleteDelayMs());
                return;
            }
            CancelTimer(TIMER_GROUND_DELETE);
            if (isGroundPickupPending() || isGroundDropUnsettled()) {
                AddTimer(TIMER_GROUND_DELETE, groundDeleteDelayMs());
                return;
            }
            ground.DeleteItemAmount(this);
        }
    }

    /** Wheel nodes contain only smart ID and primitive generation. */
    public final boolean isItemTimerCurrent(int timerId, int generation) {
        if (timerId == TIMER_CONTRIBUTE_EXPIRE) {
            final CContributeData rights = _contributeData;
            return rights != null && rights.IsTimerCurrent(generation);
        }
        return timerId == TIMER_GROUND_DELETE && generation != 0
                && generation == _groundDeleteTimerGeneration;
    }

    private int nextGroundDeleteTimerGeneration() {
        for (;;) {
            final int before = _groundDeleteTimerGeneration;
            int next = before + 1;
            if (next == 0) next = 1;
            if (GROUND_DELETE_GENERATION.compareAndSet(this, before, next)) return next;
        }
    }

	private static long groundDeleteDelayMs() {
		final long minutes = Config.ALT_ITEM_DELETION_TIME;

		final long delayMs = minutes * 60_000L;

		return Math.max(delayMs, 60_000L);
	}
	
    private transient volatile CContributeData _contributeData;
    private static final java.util.concurrent.atomic.AtomicReferenceFieldUpdater<CItem,CContributeData>
            CONTRIBUTION = java.util.concurrent.atomic.AtomicReferenceFieldUpdater.newUpdater(
                    CItem.class, CContributeData.class, "_contributeData");

    public CContributeData GetContributeData() { return _contributeData; }

    // Never call setItemOwner or SetContributeData(null) from the timer.
    // Either would also clear a later pickup owner's independent protection.
    public void ReleaseContributeData(CContributeData expected) {
        if (expected != null && expected.IsExpired(System.nanoTime()))
            CONTRIBUTION.compareAndSet(this, expected, null);
    }

    public void SetContributeData(CContributeData data) {
        _itemOwnerIdentity = 0L;
        _itemOwnerUntilNs = 0L;
        _contributeData = data;
    }

    public boolean TryPickContributedItem(l1j.server.server.model.CCreature actor) {
        final var data = _contributeData;
        return data == null || data.TryPickItem(actor, System.nanoTime());
    }

    /** Conservative shortcut for fresh public drops. Expired claims use the full rights check. */
    public boolean canMergePublicDrop(CItemConstInfo template, int chargeCount, int remainingTime) {
        return _contributeData == null && _itemOwnerIdentity == 0L
                && !isGroundPickupPending() && !isGroundDropUnsettled()
                && CanMergeNewStack(template, chargeCount, remainingTime);
    }

    public boolean SameGroundLootRights(CItem other) {
        final long now = System.nanoTime();
        final var a = _contributeData;
        final var b = other._contributeData;
        final boolean activeA = a != null && !a.IsExpired(now);
        final boolean activeB = b != null && !b.IsExpired(now);
        if (activeA || activeB) return activeA && activeB && a == b;
        return activeItemOwner(now) == 0L && other.activeItemOwner(now) == 0L;
    }

    // Low bits identify who may pick up the drop. The world generation limits
    // party lookup to the original owner even if the character reconnects.
    private transient volatile long _itemOwnerIdentity;
    private transient volatile long _itemOwnerUntilNs;

    private long activeItemOwner(long now) {
        final long identity = _itemOwnerIdentity;
        if (identity == 0L) return 0L;
        final long until = _itemOwnerUntilNs;
        return until != 0L && now - until >= 0L ? 0L : identity;
    }

    public boolean canPickByItemOwner(User picker, boolean allowParty) {
        final long identity = activeItemOwner(System.nanoTime());
        if (identity == 0L || (int) identity == picker.getId()) return true;
        if (!allowParty || !(CWorld.getInstance().findObjectBySmartId(identity) instanceof User owner))
            return false;
        final var party = owner.getParty();
        return party != null && party.isMember(picker);
    }

    public void setItemOwner(User pc) {
        setItemOwner(pc, 0L);
    }

    public void startItemOwnerTimer(User pc) {
        setItemOwner(pc, pc == null ? 0L : System.nanoTime() + 10_000_000_000L);
    }

    public void startItemOwnerTimerForOfflinePlayer(int playerId) {
        clearItemOwner(System.nanoTime() + 10_000_000_000L);
        _itemOwnerIdentity = Integer.toUnsignedLong(playerId);
    }

    private void clearItemOwner(long until) {
        _contributeData = null;
        _itemOwnerIdentity = 0L;
        _itemOwnerUntilNs = until;
    }

    private void setItemOwner(User pc, long until) {
        clearItemOwner(until);
        if (pc != null) {
            final long smartId = CWorld.getInstance().smartIdOf(pc);
            _itemOwnerIdentity = smartId == 0L ? Integer.toUnsignedLong(pc.getId()) : smartId;
        }
    }
}
