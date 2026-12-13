package l1j.server.server.model.Instance;

import static l1j.server.server.model.inventory.CUserInventory.*;

import java.util.ArrayList;

import l1j.server.server.templates.CItemConstInfo;

/**
 * Bind an independent live item to its shared template. Only its original
 * persisted values can share storage with other rows. No live object, DB
 * handle, timestamp or inventory reference is stored in a record page.
 */
public final class CItemFactory {
    private CItemFactory() {}

    public static CItem Add(int objectId, CItemConstInfo template) {
        CItem item = new CItem();
        item.setId(objectId);
        item.setItem(template);
        return item;
    }

    // At most 16 * 13 words. Every word offset fits in an unsigned byte.
    private static final int PAGE_ROWS = 16;
    private static final int EXTRA = COL_DURABILITY | COL_ENCHANTLVL | COL_CHARGE_COUNT
            | COL_REMAINING_TIME | COL_BLESS | COL_ATTRENCHANTLVL | COL_SPECIAL_ENCHANT
            | COL_BLESS_LEVEL | COL_BLESS_LEVEL2 | COL_ITEM_LEVEL;
    private static final int[] EMPTY = {COL_IS_ID, 0, 0}; // new LastStatus() defaults

    /**
     * Only for fresh, unpublished inventory rows on the login thread, before
     * any gameplay mutation. Pages never grow and never need a free list.
     * Size them to the actual number of nonzero values in this group.
     */
    public static void InitInventory(ArrayList<CItem> items) {
        for (int i = 0; i < items.size(); ++i) {
            if (items.get(i).hasSavedRow())
                throw new IllegalStateException("Inventory already initialized");
        }
        for (int start = 0, size = items.size(); start < size; start += PAGE_ROWS) {
            final int end = Math.min(start + PAGE_ROWS, size);
            int words = 0;
            for (int i = start; i < end; ++i) {
                CItem item = items.get(i);
                if (compact(item)) words += 3 + Integer.bitCount(flags(item) & EXTRA);
                else item.getLastStatus().updateAll();
            }
            if (words == 0) continue;
            final int[] page = new int[words];
            int offset = 0;
            for (int i = start; i < end; ++i) {
                CItem item = items.get(i);
                if (!compact(item)) continue;
                int header = flags(item);
                page[offset] = header;
                page[offset + 1] = item.getItemId();
                page[offset + 2] = item.getCount();
                if ((header & COL_DURABILITY) != 0) page[index(offset, header, COL_DURABILITY)] = item.get_durability();
                if ((header & COL_ENCHANTLVL) != 0) page[index(offset, header, COL_ENCHANTLVL)] = item.getEnchantLevel();
                if ((header & COL_CHARGE_COUNT) != 0) page[index(offset, header, COL_CHARGE_COUNT)] = item.getChargeCount();
                if ((header & COL_REMAINING_TIME) != 0) page[index(offset, header, COL_REMAINING_TIME)] = item.getRemainingTime();
                if ((header & COL_BLESS) != 0) page[index(offset, header, COL_BLESS)] = item.getBless();
                if ((header & COL_ATTRENCHANTLVL) != 0) page[index(offset, header, COL_ATTRENCHANTLVL)] = item.getAttrEnchantLevel();
                if ((header & COL_SPECIAL_ENCHANT) != 0) page[index(offset, header, COL_SPECIAL_ENCHANT)] = item.getSpecialEnchant();
                if ((header & COL_BLESS_LEVEL) != 0) page[index(offset, header, COL_BLESS_LEVEL)] = item.get_bless_level();
                if ((header & COL_BLESS_LEVEL2) != 0) page[index(offset, header, COL_BLESS_LEVEL2)] = item.get_bless_level2();
                if ((header & COL_ITEM_LEVEL) != 0) page[index(offset, header, COL_ITEM_LEVEL)] = item.get_item_level();
                item.installSavedRow(page, offset);
                offset += 3 + Integer.bitCount(header & EXTRA);
            }
        }
    }

    private static boolean compact(CItem item) {
        String town = item.getHotel_Town();
        return !item.HasLastUsed() && !item.HasEndTime() && (town == null || town.isEmpty());
    }

    // The bit represents presence, never a truncated or saturated value.
    // An empty town and a null town have distinct persisted representations.
    private static int flags(CItem item) {
        int mask = item.isIdentified() ? COL_IS_ID : 0;
        if (item.isEquipped()) mask |= COL_EQUIPPED;
        if (item.isPackage()) mask |= COL_PACKAGE;
        if (item.getHotel_Town() != null) mask |= COL_HOTEL_TOWN;
        if (item.get_durability() != 0) mask |= COL_DURABILITY;
        if (item.getEnchantLevel() != 0) mask |= COL_ENCHANTLVL;
        if (item.getChargeCount() != 0) mask |= COL_CHARGE_COUNT;
        if (item.getRemainingTime() != 0) mask |= COL_REMAINING_TIME;
        if (item.getBless() != 0) mask |= COL_BLESS;
        if (item.getAttrEnchantLevel() != 0) mask |= COL_ATTRENCHANTLVL;
        if (item.getSpecialEnchant() != 0) mask |= COL_SPECIAL_ENCHANT;
        if (item.get_bless_level() != 0) mask |= COL_BLESS_LEVEL;
        if (item.get_bless_level2() != 0) mask |= COL_BLESS_LEVEL2;
        if (item.get_item_level() != 0) mask |= COL_ITEM_LEVEL;
        return mask;
    }

    private static int index(int offset, int mask, int bit) {
        return offset + 3 + Integer.bitCount(mask & EXTRA & (bit - 1));
    }

    private static int value(int[] page, int offset, int mask, int bit) {
        return (mask & bit) == 0 ? 0 : page[index(offset, mask, bit)];
    }

    /** The public mutable status and the first partial SQL acknowledgement
     * must both start with the exact saved row, never the current live item. */
    static void expand(CItem.LastStatus status, int[] page, int offset) {
        int header = page[offset];
        status.itemId = page[offset + 1];
        status.count = page[offset + 2];
        status.isIdentified = (header & COL_IS_ID) != 0;
        status.isEquipped = (header & COL_EQUIPPED) != 0;
        status._isPackage = (header & COL_PACKAGE) != 0;
        status.town_name = (header & COL_HOTEL_TOWN) == 0 ? null : "";
        status.durability = value(page, offset, header, COL_DURABILITY);
        status.enchantLevel = value(page, offset, header, COL_ENCHANTLVL);
        status.chargeCount = value(page, offset, header, COL_CHARGE_COUNT);
        status.remainingTime = value(page, offset, header, COL_REMAINING_TIME);
        status.bless = value(page, offset, header, COL_BLESS);
        status.attrenchantLevel = value(page, offset, header, COL_ATTRENCHANTLVL);
        status.specialEnchant = value(page, offset, header, COL_SPECIAL_ENCHANT);
        status.bless_level = value(page, offset, header, COL_BLESS_LEVEL);
        status.bless_level2 = value(page, offset, header, COL_BLESS_LEVEL2);
        status.item_level = value(page, offset, header, COL_ITEM_LEVEL);
    }

    static int changes(CItem item, int[] page, int offset) {
        if (page == null) page = EMPTY;
        final int header = page[offset];
        int dirty = 0;
        if (item.getItemId() != page[offset + 1]) dirty |= COL_ITEMID;
        if (item.getCount() != page[offset + 2]) dirty |= COL_COUNT;
        if (item.isEquipped() != ((header & COL_EQUIPPED) != 0)) dirty |= COL_EQUIPPED;
        if (item.isIdentified() != ((header & COL_IS_ID) != 0)) dirty |= COL_IS_ID;
        if (item.isPackage() != ((header & COL_PACKAGE) != 0)) dirty |= COL_PACKAGE;
        if (item.GetLastUsedValue() != null) dirty |= COL_DELAY_EFFECT;
        if (item.GetEndTimeValue() != null) dirty |= COL_END_TIME;
        if (!java.util.Objects.equals(item.getHotel_Town(), (header & COL_HOTEL_TOWN) == 0 ? null : ""))
            dirty |= COL_HOTEL_TOWN;
        if (item.get_durability() != value(page, offset, header, COL_DURABILITY)) dirty |= COL_DURABILITY;
        if (item.getEnchantLevel() != value(page, offset, header, COL_ENCHANTLVL)) dirty |= COL_ENCHANTLVL;
        if (item.getChargeCount() != value(page, offset, header, COL_CHARGE_COUNT)) dirty |= COL_CHARGE_COUNT;
        if (item.getRemainingTime() != value(page, offset, header, COL_REMAINING_TIME)) dirty |= COL_REMAINING_TIME;
        if (item.getBless() != value(page, offset, header, COL_BLESS)) dirty |= COL_BLESS;
        if (item.getAttrEnchantLevel() != value(page, offset, header, COL_ATTRENCHANTLVL)) dirty |= COL_ATTRENCHANTLVL;
        if (item.getSpecialEnchant() != value(page, offset, header, COL_SPECIAL_ENCHANT)) dirty |= COL_SPECIAL_ENCHANT;
        if (item.get_bless_level() != value(page, offset, header, COL_BLESS_LEVEL)) dirty |= COL_BLESS_LEVEL;
        if (item.get_bless_level2() != value(page, offset, header, COL_BLESS_LEVEL2)) dirty |= COL_BLESS_LEVEL2;
        if (item.get_item_level() != value(page, offset, header, COL_ITEM_LEVEL)) dirty |= COL_ITEM_LEVEL;
        return dirty;
    }
}
