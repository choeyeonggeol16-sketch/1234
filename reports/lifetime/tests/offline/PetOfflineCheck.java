import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.templates.CEtcItem;

public final class PetOfflineCheck {
    static final boolean BEFORE = Boolean.getBoolean("rkern.baseline");
    static final int OWNER = 740100, A = 740101, B = 740102, C = 740103;
    static final class Source extends CInventory {
        int pops;
        void seed(CItem item) { _items.Push(item); }
        @Override public void Pop(CItem item) {
            check(Thread.holdsLock(this), "offline removal escaped source monitor");
            super.Pop(item);
            pops++;
        }
    }
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    static boolean drop(Method method, CPet pet) throws Exception {
        synchronized (pet) {
            try { method.invoke(pet); return true; }
            catch (InvocationTargetException wrapped) {
                if (wrapped.getCause() instanceof IllegalStateException failure
                        && failure.getMessage().contains(String.valueOf(B))) return false;
                throw wrapped;
            }
        }
    }
    static void run() throws Exception {
        var world = CWorld.getInstance();
        check(world.findObject(OWNER) == null, "owner must be offline");
        var ctor = CPet.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        CPet pet = ctor.newInstance();
        pet.set_master_id(OWNER);
        var retiring = CPet.class.getDeclaredField("retiring");
        retiring.setAccessible(true);
        retiring.setBoolean(pet, true);
        var inv = CNPC.class.getDeclaredField("_inventory");
        inv.setAccessible(true);
        var source = new Source();
        inv.set(pet, source);
        var drop = CPet.class.getDeclaredMethod("do_drop_items");
        drop.setAccessible(true);

        CItem[] items = new CItem[3];
        long[] smart = new long[3];
        for (int i = 0; i < items.length; i++) {
            var template = new CEtcItem();
            template.setItemId(501 + i);
            template.set_stackable(true);
            var item = new CItem(template, i + 7);
            item.setId(A + i);
            source.seed(item);
            world.storeObject(item);
            items[i] = item;
            smart[i] = world.smartIdOf(item);
            check(smart[i] != 0 && world.findObjectBySmartId(smart[i]) == item, "register " + i);
        }
        List<Integer> attempted = new ArrayList<>(), accepted = new ArrayList<>();
        CCachedItem.submit = (owner, item) -> {
            int id = item.getId();
            check(owner == OWNER && items[id - A] == item && item.getCount() == id - A + 7, "wrong snapshot");
            check(Thread.holdsLock(source) != BEFORE, "offline source monitor");
            check(source.GetByServerID(id) == item && world.findObject(id) == item, "detached before admission");
            attempted.add(id);
            if (id == B && attempted.size() == 2)
                throw new RejectedExecutionException("expected second admission refusal");
            check(!accepted.contains(id), "duplicate admission " + id);
            accepted.add(id);
        };
        check(drop(drop, pet) == BEFORE, "refusal handling");
        check(attempted.equals(BEFORE ? List.of(A,B,C) : List.of(A,B)), "first attempts " + attempted);
        check(accepted.equals(BEFORE ? List.of(A,C) : List.of(A)), "first admissions " + accepted);
        check(source.getItems().size() == (BEFORE ? 0 : 2), "remaining stacks");
        for (int i = 0; i < items.length; i++) {
            CItem expected = !BEFORE && i > 0 ? items[i] : null;
            check(source.GetByServerID(A+i) == expected, "source ownership " + i);
            check(world.findObject(A+i) == expected && world.findObjectBySmartId(smart[i]) == expected,
                    "world ownership " + i);
        }
        System.out.println("OBSERVATION offlineRemainingAfterRefusal=" + source.getItems().size());
        System.out.println("OBSERVATION offlineRefusedStillRegistered=" + (world.findObject(B) != null ? 1 : 0));
        check(drop(drop, pet) && drop(drop, pet), "retry or empty pass failed");
        check(attempted.equals(BEFORE ? List.of(A,B,C) : List.of(A,B,B,C)), "all attempts " + attempted);
        check(accepted.equals(BEFORE ? List.of(A,C) : List.of(A,B,C)), "all admissions " + accepted);
        check(source.pops == (BEFORE ? 0 : 3) && source.getItems().isEmpty(), "final ownership");
        for (int i = 0; i < items.length; i++) {
            check(world.findObject(A+i) == null && world.findObjectBySmartId(smart[i]) == null, "world leak " + i);
        }
        System.out.println("OBSERVATION offlineAccepted=" + accepted.size());
        System.out.println("OBSERVATION offlineMissing=" + (items.length - accepted.size()));
        System.out.println("OBSERVATION offlineDuplicateAdmissions=" + (accepted.size() - accepted.stream().distinct().count()));
        System.out.println("PASS offline submission counts, source ownership and world identities checked");
    }
    public static void main(String[] args) {
        try { run(); } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
