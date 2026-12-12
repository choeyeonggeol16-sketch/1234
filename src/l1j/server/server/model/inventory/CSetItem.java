package l1j.server.server.model.inventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.StringTokenizer;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.ItemStat;
import l1j.server.server.templates.L1ArmorSets;
import l1j.server.server.utils.ItemPresentOutStream;

/** Shared set definition. A player's active sets are owned by CUserEquipment. */
public final class CSetItem {
    private static final Logger LOG = Logger.getLogger(CSetItem.class.getName());
    private static final CSetItem[] NO_RELATED_SETS = {};

    /** Eagerly finish the existing shared set-definition initialization. */
    public static void PostLoad() {
        currentDefinitions();
    }

    private final int[] itemIds;
    private final int ac, hp, mp, hpr, mpr, mr;
    private final int str, dex, con, wis, cha, intelligence;
    private final int water, earth, wind, fire;
    private final int meleeDamage, meleeHit, rangedDamage, spellPower, damageReduction;
    final int id;
    final int mainItemId;
    final boolean grantsEva;
    final int polyId;

    private CSetItem(L1ArmorSets row) {
        id = row.getId();
        itemIds = parseItemIds(row.getSets());
        ac = row.getAc();
        hp = row.getHp();
        mp = row.getMp();
        hpr = row.getHpr();
        mpr = row.getMpr();
        mr = row.getMr();
        str = row.getStr();
        dex = row.getDex();
        con = row.getCon();
        wis = row.getWis();
        cha = row.getCha();
        intelligence = row.getIntl();
        water = row.get_defense_water();
        earth = row.get_defense_earth();
        wind = row.get_defense_wind();
        fire = row.get_defense_fire();
        meleeHit = row.getMeleeHit();
        rangedDamage = row.getRangedDamage();
        spellPower = row.getSpellPower();
        meleeDamage = row.getMeleeDamage();
        damageReduction = row.getDamageReduction();
        mainItemId = row.get_main_id();
        grantsEva = id == 79 || id == 128;
        polyId = row.getPolyId();
    }

    static CSetItem[] relatedSets(int itemId, boolean polymorph) {
        return currentDefinitions().relatedSets(itemId, polymorph);
    }

    static Definitions currentDefinitions() {
        return CObjectDB.LoadSetItem().definitions();
    }

    public static void writeTooltip(L1ItemInstance item, ItemPresentOutStream out) {
        final List<CSetItem> sets = currentDefinitions().byMainItem.get(item.getItemId());
        if (sets == null) return;
        out.writeSetItem();
        out.writeC(item.get_main_set_armor() ? 1 : 2);
        for (int i = 0; i < sets.size(); i++) {
            sets.get(i).writeEffects(out);
        }
        out.writeSetItem();
        out.writeC(0);
    }

    private void writeEffects(ItemPresentOutStream out) {
        out.writeAddAc(-ac);
        out.writeAddMaxHP(hp);
        out.writeMaxMP(mp);
        out.writeAddHPPrecovery(hpr);
        out.writeAddMPPrecovery(mpr);
        out.writeAddMR(mr);
        out.writeAddSP(spellPower);
        out.writeaSTR_Bu(str);
        out.writeaDEX_Bu(dex);
        out.writeaCON_Bu(con);
        out.writeaWIS_Bu(wis);
        out.writeaCHA_Bu(cha);
        out.writeaINT_Bu(intelligence);
        out.writeRegistWater(water);
        out.writeRegistEarth(earth);
        out.writeRegistWind(wind);
        out.writeRegistFire(fire);
        out.writeLongDMG(rangedDamage);
        out.writeShortDMG(meleeDamage);
        out.writeShortHIT(meleeHit);
        out.writeDMGdown(damageReduction);
    }

    public static final class Definitions {
        private final TIntObjectHashMap<CSetItem[]> regular;
        private final TIntObjectHashMap<CSetItem[]> polymorph;
        private final TIntObjectHashMap<List<CSetItem>> byMainItem;
        final List<CSetItem> ordered;

        private Definitions(TIntObjectHashMap<CSetItem[]> regular, TIntObjectHashMap<CSetItem[]> polymorph,
                            TIntObjectHashMap<List<CSetItem>> byMainItem, List<CSetItem> ordered) {
            this.regular = regular;
            this.polymorph = polymorph;
            this.byMainItem = byMainItem;
            this.ordered = List.copyOf(ordered);
        }

        CSetItem[] relatedSets(int itemId, boolean isPolymorph) {
            final CSetItem[] sets = (isPolymorph ? polymorph : regular).get(itemId);
            return sets == null ? NO_RELATED_SETS : sets;
        }

        boolean hasTooltip(int itemId) {
            return byMainItem.containsKey(itemId);
        }
    }

    public static Definitions buildDefinitions(L1ArmorSets[] rows, boolean strict) {
        final var regular = new TIntObjectHashMap<List<CSetItem>>();
        final var polymorph = new TIntObjectHashMap<List<CSetItem>>();
        final var byMainItem = new TIntObjectHashMap<List<CSetItem>>();
        final var ordered = new ArrayList<CSetItem>(rows.length);
        for (L1ArmorSets row : rows) {
            try {
                final CSetItem set = new CSetItem(row);
                ordered.add(set);
                final var index = set.polyId == -1 ? regular : polymorph;
                for (int itemId : set.itemIds) indexSet(index, itemId, set);
                indexSet(index, set.mainItemId, set);
                if (set.mainItemId > 0) indexSet(byMainItem, set.mainItemId, set);
            } catch (IllegalArgumentException failure) {
                final var error = new IllegalArgumentException("Invalid members of armor_set " + row.getId(), failure);
                if (strict) throw error;
                LOG.log(Level.WARNING, "Skipping invalid armor set during startup", error);
            }
        }
        return new Definitions(arrayIndex(regular), arrayIndex(polymorph), byMainItem, ordered);
    }

    private static void indexSet(TIntObjectHashMap<List<CSetItem>> index, int itemId, CSetItem set) {
        List<CSetItem> group = index.get(itemId);
        if (group == null) {
            group = new ArrayList<>(1);
            index.put(itemId, group);
        } else if (group.getLast() == set) {
            // A row may repeat a member ID or name that member as its main item.
            return;
        }
        group.add(set);
    }

    private static TIntObjectHashMap<CSetItem[]> arrayIndex(TIntObjectHashMap<List<CSetItem>> groups) {
        final var index = new TIntObjectHashMap<CSetItem[]>(groups.size());
        groups.forEachEntry((itemId, sets) -> {
            index.put(itemId, sets.toArray(CSetItem[]::new));
            return true;
        });
        return index;
    }

    private static int[] parseItemIds(String items) {
        if (items == null) throw new IllegalArgumentException("Missing item list");
        final StringTokenizer tokens = new StringTokenizer(items, ",");
        final int[] ids = new int[tokens.countTokens()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = Integer.parseInt(tokens.nextToken().strip());
        }
        return ids;
    }

    void applyEffects(L1PcInstance pc, int sign) {
        ItemStat.AC.apply(pc, sign * ac);
        ItemStat.MAX_HP.apply(pc, sign * hp);
        ItemStat.MAX_MP.apply(pc, sign * mp);
        pc.addHpr(sign * hpr);
        ItemStat.MPR.apply(pc, sign * mpr);
        ItemStat.MR.apply(pc, sign * mr);
        if (meleeDamage != 0) ItemStat.DMG_RATE.apply(pc, sign * meleeDamage);
        if (meleeHit != 0) ItemStat.HIT.apply(pc, sign * meleeHit);
        if (rangedDamage != 0) ItemStat.BOW_DMG.apply(pc, sign * rangedDamage);
        if (spellPower != 0) ItemStat.SP.apply(pc, sign * spellPower);
        if (damageReduction != 0) ItemStat.DMG_RED.apply(pc, sign * damageReduction);

        pc.AddWaterResist(sign * water);
        pc.AddEarthResist(sign * earth);
        pc.AddWindResist(sign * wind);
        pc.AddFireResist(sign * fire);

        pc.AddStatBonuses(sign * str, sign * dex, sign * con, sign * intelligence, sign * wis,
                sign * cha, mr != 0 || spellPower != 0);
        // A set can alter defenses without reaching the DEX notification.
        if (dex == 0 && (ac | water | earth | wind | fire) != 0) EquipmentEnchantOptions.sendArmorClass(pc);
    }

    static void replaceEffects(L1PcInstance pc, List<CSetItem> previous, List<CSetItem> next) {
        if (previous.isEmpty() && next.isEmpty()) return;
        final var delta = new EffectDelta();
        for (CSetItem set : previous) delta.add(set, -1);
        for (CSetItem set : next) delta.add(set, 1);
        delta.apply(pc);
    }

    private static final class EffectDelta {
        private int ac, hp, mp, hpr, mpr, mr;
        private int str, dex, con, wis, cha, intelligence;
        private int water, earth, wind, fire;
        private int meleeDamage, meleeHit, rangedDamage, spellPower, damageReduction;

        void add(CSetItem set, int sign) {
            ac += sign * set.ac;
            hp += sign * set.hp;
            mp += sign * set.mp;
            hpr += sign * set.hpr;
            mpr += sign * set.mpr;
            mr += sign * set.mr;
            str += sign * set.str;
            dex += sign * set.dex;
            con += sign * set.con;
            wis += sign * set.wis;
            cha += sign * set.cha;
            intelligence += sign * set.intelligence;
            water += sign * set.water;
            earth += sign * set.earth;
            wind += sign * set.wind;
            fire += sign * set.fire;
            meleeDamage += sign * set.meleeDamage;
            meleeHit += sign * set.meleeHit;
            rangedDamage += sign * set.rangedDamage;
            spellPower += sign * set.spellPower;
            damageReduction += sign * set.damageReduction;
        }

        void apply(L1PcInstance pc) {
            if (hpr != 0) pc.addHpr(hpr);
            if (mpr != 0) ItemStat.MPR.apply(pc, mpr);
            if (mr != 0) ItemStat.MR.apply(pc, mr);
            if (meleeDamage != 0) ItemStat.DMG_RATE.apply(pc, meleeDamage);
            if (meleeHit != 0) ItemStat.HIT.apply(pc, meleeHit);
            if (rangedDamage != 0) ItemStat.BOW_DMG.apply(pc, rangedDamage);
            if (spellPower != 0) ItemStat.SP.apply(pc, spellPower);
            if (damageReduction != 0) ItemStat.DMG_RED.apply(pc, damageReduction);
            if (water != 0) pc.AddWaterResist(water);
            if (earth != 0) pc.AddEarthResist(earth);
            if (wind != 0) pc.AddWindResist(wind);
            if (fire != 0) pc.AddFireResist(fire);
            pc.AddSetReloadBonuses(ac, hp, mp, str, dex, con, intelligence, wis, cha, mr != 0 || spellPower != 0,
                    (water | earth | wind | fire) != 0);
        }
    }

    boolean isValid(CUserEquipment slot) {
        for (int itemId : itemIds) {
            if (!slot.hasAppliedItem(itemId)) return false;
        }
        return true;
    }

    boolean containsItem(int itemId) {
        for (int id : itemIds) {
            if (id == itemId) return true;
        }
        return false;
    }

    boolean hasMembers() {
        return itemIds.length != 0;
    }

    boolean hasSameMembers(CSetItem other) {
        if (Arrays.equals(itemIds, other.itemIds)) return true;
        for (int itemId : itemIds) {
            if (!other.containsItem(itemId)) return false;
        }
        for (int itemId : other.itemIds) {
            if (!containsItem(itemId)) return false;
        }
        return true;
    }

    boolean hasDuplicateEquippedRing(CUserEquipment slot) {
        for (int id : itemIds) {
            final int copies = slot.equippedSetRingCopies(id);
            if (copies >= 2) return true;
        }
        return false;
    }

    int polymorphGfx(L1PcInstance pc) {
        if (polyId != 6080 && polyId != 6094) return polyId;
        return pc.get_sex() == 0 ? 6094 : 6080;
    }

    boolean canApplyPolymorph(L1PcInstance pc) {
        if (polyId == -1) return false;
        if (polyId == 6080 || polyId == 6094) {
            final CUserInventory inventory = pc.getInventory();
            final L1ItemInstance item = inventory.GetFirstItemByClassID(20383);
            return item != null && item.getChargeCount() != 0 && inventory.HaveItemByClassId(20383, 1);
        }
        return true;
    }
}
