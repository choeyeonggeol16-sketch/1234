// 공통 아이템 정의에 개별 저장값을 연결해 아이템을 생성한다.
package l1j.server.server.model.Instance;

import static l1j.server.server.model.inventory.CUserInventory.COL_ATTRENCHANTLVL;
import static l1j.server.server.model.inventory.CUserInventory.COL_BLESS;
import static l1j.server.server.model.inventory.CUserInventory.COL_BLESS_LEVEL;
import static l1j.server.server.model.inventory.CUserInventory.COL_BLESS_LEVEL2;
import static l1j.server.server.model.inventory.CUserInventory.COL_CHARGE_COUNT;
import static l1j.server.server.model.inventory.CUserInventory.COL_COUNT;
import static l1j.server.server.model.inventory.CUserInventory.COL_DELAY_EFFECT;
import static l1j.server.server.model.inventory.CUserInventory.COL_DURABILITY;
import static l1j.server.server.model.inventory.CUserInventory.COL_ENCHANTLVL;
import static l1j.server.server.model.inventory.CUserInventory.COL_END_TIME;
import static l1j.server.server.model.inventory.CUserInventory.COL_EQUIPPED;
import static l1j.server.server.model.inventory.CUserInventory.COL_HOTEL_TOWN;
import static l1j.server.server.model.inventory.CUserInventory.COL_IS_ID;
import static l1j.server.server.model.inventory.CUserInventory.COL_ITEMID;
import static l1j.server.server.model.inventory.CUserInventory.COL_ITEM_LEVEL;
import static l1j.server.server.model.inventory.CUserInventory.COL_PACKAGE;
import static l1j.server.server.model.inventory.CUserInventory.COL_REMAINING_TIME;
import static l1j.server.server.model.inventory.CUserInventory.COL_SPECIAL_ENCHANT;

import java.util.ArrayList;
import java.util.Objects;

import l1j.server.server.templates.CItemConstInfo;

public final class CItemFactory {
    private CItemFactory() {}

    public static CItem Add(int objectId, CItemConstInfo template) {
        CItem item = new CItem();
        item.setId(objectId);
        item.setItem(template);
        return item;
    }

    private static final int PAGE_ROWS = 16;
    private static final int EXTRA = COL_DURABILITY | COL_ENCHANTLVL | COL_CHARGE_COUNT
            | COL_REMAINING_TIME | COL_BLESS | COL_ATTRENCHANTLVL | COL_SPECIAL_ENCHANT
            | COL_BLESS_LEVEL | COL_BLESS_LEVEL2 | COL_ITEM_LEVEL;
    private static final int[] EMPTY = {COL_IS_ID, 0, 0};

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

    static int changes(CItem item, int[] page, int offset, CItem.LastStatus status) {
        final boolean packed = status == null;
        if (page == null) page = EMPTY;
        final int header = page[offset];
        int dirty = 0;

        final int id = packed ? item.getItemId() : 0;
        if (item.getCount() != (packed ? page[offset + 2] : status.count)) dirty |= COL_COUNT;
        if ((packed ? id : item.getItemId()) != (packed ? page[offset + 1] : status.itemId)) dirty |= COL_ITEMID;
        if (item.isEquipped() != (packed ? (header & COL_EQUIPPED) != 0 : status.isEquipped)) dirty |= COL_EQUIPPED;

        final boolean identified = packed && item.isIdentified();
        final boolean packaged = packed && item.isPackage();
        final var lastUsed = packed ? item.GetLastUsedValue() : null;
        final var endTime = packed ? item.GetEndTimeValue() : null;
        final String town = packed ? item.getHotel_Town() : null;
        final int durability = packed ? item.get_durability() : 0;

        if (item.getEnchantLevel() != (packed ? value(page, offset, header, COL_ENCHANTLVL) : status.enchantLevel))
            dirty |= COL_ENCHANTLVL;
        if ((packed ? durability : item.get_durability()) != (packed ? value(page, offset, header, COL_DURABILITY) : status.durability))
            dirty |= COL_DURABILITY;
        if (item.getChargeCount() != (packed ? value(page, offset, header, COL_CHARGE_COUNT) : status.chargeCount))
            dirty |= COL_CHARGE_COUNT;
        if (packed ? lastUsed != null : !Objects.equals(item.GetLastUsedValue(), status.lastUsed))
            dirty |= COL_DELAY_EFFECT;
        if ((packed ? identified : item.isIdentified()) != (packed ? (header & COL_IS_ID) != 0 : status.isIdentified))
            dirty |= COL_IS_ID;
        if (item.getRemainingTime() != (packed ? value(page, offset, header, COL_REMAINING_TIME) : status.remainingTime))
            dirty |= COL_REMAINING_TIME;
        if (item.getBless() != (packed ? value(page, offset, header, COL_BLESS) : status.bless))
            dirty |= COL_BLESS;
        if (item.getAttrEnchantLevel() != (packed ? value(page, offset, header, COL_ATTRENCHANTLVL) : status.attrenchantLevel))
            dirty |= COL_ATTRENCHANTLVL;
        if (item.getSpecialEnchant() != (packed ? value(page, offset, header, COL_SPECIAL_ENCHANT) : status.specialEnchant))
            dirty |= COL_SPECIAL_ENCHANT;
        if (item.get_bless_level() != (packed ? value(page, offset, header, COL_BLESS_LEVEL) : status.bless_level))
            dirty |= COL_BLESS_LEVEL;
        if (item.get_bless_level2() != (packed ? value(page, offset, header, COL_BLESS_LEVEL2) : status.bless_level2))
            dirty |= COL_BLESS_LEVEL2;
        if (packed ? endTime != null : !Objects.equals(item.GetEndTimeValue(), status.endTime))
            dirty |= COL_END_TIME;
        if ((packed ? packaged : item.isPackage()) != (packed ? (header & COL_PACKAGE) != 0 : status._isPackage))
            dirty |= COL_PACKAGE;
        if (item.get_item_level() != (packed ? value(page, offset, header, COL_ITEM_LEVEL) : status.item_level))
            dirty |= COL_ITEM_LEVEL;
        if (!Objects.equals(packed ? town : item.getHotel_Town(), packed ? ((header & COL_HOTEL_TOWN) == 0 ? null : "") : status.town_name))
            dirty |= COL_HOTEL_TOWN;
        return dirty;
    }
}
