import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.CObjectDB.ItemData;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.model.Instance.CItem;

/** Run only in a fresh, isolated JVM. No bets, world objects or DB writes. */
public final class TicketRetentionCheck {
    private static final int BASE_ID = 4100283, FIRST = 12000000, N = 24000;
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    private static String name(int i) {
        return "#" + (1 + i/2) + "-" + (1 + i%2) + ((i & 1) == 0 ? " [백구] 투견티켓" : " [황구] 투견티켓");
    }
    private static void checkCopy(CItemConstInfo t, CItemConstInfo src, int id, String name) {
        check(t instanceof CEtcItem && t.getItemId() == id && name.equals(t.getName()) && name.equals(t.getNameId()), "ticket id/name");
        check(t.getType2() == 0 && t.getType() == src.getType() && t.getUseType() == src.getUseType()
            && t.getMaterial() == src.getMaterial() && t.getWeight() == src.getWeight()
            && t.getGfxId() == src.getGfxId() && t.getGroundGfxId() == src.getGroundGfxId()
            && t.getItemDescId() == src.getItemDescId() && t.getMinLevel() == src.getMinLevel()
            && t.getMaxLevel() == src.getMaxLevel() && t.getBless() == src.getBless()
            && t.isTradable() == src.isTradable() && t.isCantDelete() == src.isCantDelete()
            && t.getDmgSmall() == src.getDmgSmall() && t.getDmgLarge() == src.getDmgLarge()
            && t.isStackable() == src.isStackable() && t.getMaxChargeCount() == src.getMaxChargeCount()
            && t.get_locx() == src.get_locx() && t.get_locy() == src.get_locy() && t.get_mapid() == src.get_mapid()
            && t.get_delayid() == src.get_delayid() && t.get_delaytime() == src.get_delaytime()
            && t.get_delayEffect() == src.get_delayEffect() && t.getFoodVolume() == src.getFoodVolume()
            && t.isToBeSavedAtOnce() == src.isToBeSavedAtOnce()
            && t.get_missile_critical_probability() == src.get_missile_critical_probability()
            && t.get_melee_critical_probability() == src.get_melee_critical_probability()
            && t.getHitModifier() == src.getHitModifier() && t.getDmgModifier() == src.getDmgModifier(), "template attributes");
    }
    private static void generate(ItemData db, CItemConstInfo src, List<WeakReference<CItemConstInfo>> tickets, List<WeakReference<String>> names) {
        for (int i = 0; i < N; i++) {
            String name = name(i);
            CItemConstInfo t = db.create_dogfight_ticket(src, FIRST + i, name);
            checkCopy(t, src, FIRST + i, name);
            tickets.set(i, new WeakReference<>(t));
            names.set(i, new WeakReference<>(name));
        }
    }
    private static long used() {
        System.gc();
        System.gc();
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }
    private static void behavior(ItemData db, CItemConstInfo src) {
        for (int i = 0; i < N; i++) {
            int id = FIRST + i;
            check(db.findItemId(id) && name(i).equals(db.findItemIdByName(id)), "catalog lookup");
            checkCopy(CObjectDB.GetItem(id), src, id, name(i));
        }
        int id = FIRST;
        CItem bought = new CItem(CObjectDB.GetItem(id), 7);
        String replacement = "#12345-2 [검둥이] 투견티켓";
        checkCopy(db.create_dogfight_ticket(src, id, replacement), src, id, replacement);
        used();
        checkCopy(db.getTemplate(id), src, id, replacement);
        check(db.findItemId(id) && replacement.equals(db.findItemIdByName(id)), "replacement lookup");
        checkCopy(bought.getItem(), src, id, name(0));
        check(name(0).equals(bought.getName()) && bought.getCount() == 7 && bought.getItemId() == id, "held ticket changed");
        check(CObjectDB.GetItem(BASE_ID) == src && !db.findItemId(FIRST + N), "base or nonexistent template changed");
        // The real definitions mix two-corner and four-corner games. An ID alone does not encode a corner name.
        String[] mixed = {"#401-1 [홀] 투견티켓", "#401-2 [짝] 투견티켓", "#402-1 [1] 투견티켓", "#402-2 [2] 투견티켓",
                "#402-3 [3] 투견티켓", "#402-4 [4] 투견티켓", "#403-1 [홀] 투견티켓", "#403-2 [짝] 투견티켓"};
        for (int i = 0; i < mixed.length; i++) {
            checkCopy(db.create_dogfight_ticket(src, FIRST + N + i, mixed[i]), src, FIRST + N + i, mixed[i]);
        }
        used();
        for (int i = 0; i < mixed.length; i++) {
            int index = FIRST + N + i;
            checkCopy(db.getTemplate(index), src, index, mixed[i]);
            check(mixed[i].equals(db.findItemIdByName(index)), "mixed 2/4-corner names");
        }
        System.out.println("PASS all-id lookup, copied attributes, duplicate ID replacement, detached CItem retention and 2/4-corner names");
    }
    private static void run(String mode) {
        check(mode.equals("before") || mode.equals("after"), "specify before|after");
        ItemData db = CObjectDB.LoadItem();
        CItemConstInfo src = db.getTemplate(BASE_ID);
        check(src != null, "base template");
        int all0 = db.getAllTemplates().size(), etc0 = db._etcitems.size();
        List<WeakReference<CItemConstInfo>> tickets = new ArrayList<>(N);
        List<WeakReference<String>> names = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            check(!db.findItemId(FIRST + i), "ID already in use");
            tickets.add(new WeakReference<>(null));
            names.add(new WeakReference<>(null));
        }
        name(0);
        long heap = used();
        generate(db, src, tickets, names);
        long delta = used() - heap;
        int all = db.getAllTemplates().size(), etc = db._etcitems.size();
        int slots = 0, held = 0, cleared = 0, clearedNames = 0;
        for (int i = 0; i < N; i++) {
            CItemConstInfo t = tickets.get(i).get();
            if (t == null) cleared++;
            else {
                boolean a = db.getAllTemplates().get(FIRST + i) == t, e = db._etcitems.get(FIRST + i) == t;
                if (a) slots++;
                if (e) slots++;
                if (a || e) held++;
            }
            if (names.get(i).refersTo(null)) clearedNames++;
        }
        System.out.printf("mode=%s unsold=%d static_all=%d->%d static_etc=%d->%d static_slots=%d static_unique=%d cleared_templates=%d cleared_names=%d heap_delta_bytes=%d%n",
            mode, N, all0, all, etc0, etc, slots, held, cleared, clearedNames, delta);
        if (mode.equals("before")) {
            check(all - all0 == N && etc - etc0 == N && slots == 2*N && held == N && cleared == 0, "retention not observed");
        } else {
            check(all == all0 && etc == etc0 && slots == 0 && held == 0 && cleared == N, "unsold templates retained");
        }
        behavior(db, src);
    }
    public static void main(String[] args) {
        try { run(args[0]); }
        catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
