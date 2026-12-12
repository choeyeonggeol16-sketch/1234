import java.lang.reflect.*;
import java.util.Objects;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.templates.L1Item;
import l1j.server.swing.Give;

public final class GrantTest {
    static class Owner extends L1PcInstance {
        boolean loggingOut;
        @Override public boolean isLogoutStarted() { return loggingOut; }
        @Override public int getMaxWeight() { return 100_000; }
    }

    static class Inventory extends CUserInventory {
        boolean fail;
        int maxAllowed = Integer.MAX_VALUE;
        int probes;
        Inventory(Owner owner) { super(owner); }
        @Override public synchronized void insertItem(L1ItemInstance item) {
            if (fail) throw new IllegalStateException("injected write failure");
            addItemCountCache(item.getItemId(), item.getCount());
        }
        @Override public void updateItem(L1ItemInstance item) {}
        @Override public int GetCarryingWeight() { return 0; }
        @Override public int CheckAddable(L1ItemInstance item, int count, boolean message) {
            probes++;
            if (count > maxAllowed) return WEIGHT_OVER;
            return super.CheckAddable(item, count, message);
        }
    }
    static void eq(Object a, Object b, String label) {
        if (!Objects.equals(a, b)) throw new AssertionError(label + " actual=" + a + " expected=" + b);
    }
    static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        Method m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }
    public static void main(String[] args) throws Exception {
        CWorld world = CWorld.getInstance();
        CompanionClassInfo.do_load();
        int start = world.objectCount();
        L1Item money = CObjectDB.GetItem(40308);
        String beforeName = money.getName();
        Owner pc = new Owner();
        Method names = method(BuilderCmdHandler.class, "BuilderCmd_server_name", L1PcInstance.class, String.class, String.class);
        names.invoke(null, pc, "이름", "1000 1000");
        boolean baseline = args[0].equals("before");
        eq(world.objectCount() - start, baseline ? 1000 : 0, "name delta");
        eq(money.getName(), baseline ? "$1999" : beforeName, "currency name");
        System.out.println(args[0] + " names=1000 worldDelta=" + (world.objectCount()-start) + " currency=" + money.getName());
        if (baseline) return;
        Method choose = method(BuilderCmdHandler.class, "starterItemId", L1PcInstance.class);
        int[] ids = {0,1,61,48,138,37,734,1186,2786,2796,6658,6661,6671,6650,12490,12494};
        int[] expected = {35,35,35,35,175,175,120,120,73,73,35,35,120,120,203012,203012};
        for (int i = 0; i < ids.length; i++) {
            pc.setClassId(ids[i]);
            eq(choose.invoke(null,pc),expected[i],"class " + ids[i]);
            if (expected[i] > 0) {
                Inventory fake = new Inventory(pc);
                L1ItemInstance item = fake.CreateOrAddItem(expected[i], 1);
                eq(item.getItemId(), expected[i], "starter");
                eq(world.objectCount() - start,1,"single item");
                fake.clearItems();
                eq(world.objectCount() - start,0,"starter removed");
            }
        }
        System.out.println("starter selections=16 instances=16 retainedAfterClear=" + (world.objectCount()-start));
        Method grant = method(Give.class, "grant", CUserInventory.class, L1Item.class, int.class, int.class);
        Inventory inv = new Inventory(pc);
        for (int i = 0; i < 1000; i++) eq(grant.invoke(null,inv,money,5,0),5,"grant");
        eq(inv.GetItemAmount(40308),5000,"total"); eq(inv.getSize(),1,"merge rows");
        eq(world.objectCount()-start,1,"world after merge");
        System.out.println("grants=1000 stackAmount=5000 inventoryRows=1 worldDelta=1");
        inv.maxAllowed=0;
        for(int i=0;i<1000;i++) eq(grant.invoke(null,inv,money,5,0),0,"refusal");
        eq(world.objectCount()-start,1,"no refused identities");
        inv.maxAllowed=11;
        inv.probes=0;
        eq(grant.invoke(null,inv,money,1_000_000_000,0),11,"partial");
        eq(inv.GetItemAmount(40308),5011,"partial amount");
        if (inv.probes > 32) throw new AssertionError("excessive checks");
        System.out.println("rejections=1000 partial=11/1000000000 checks=" + inv.probes + " worldDelta=" + (world.objectCount()-start));
        L1Item gear = CObjectDB.GetItem(35);
        inv.maxAllowed = Integer.MAX_VALUE;
        eq(grant.invoke(null,inv,gear,3,5),3,"equipment");
        for (L1ItemInstance item: inv.GetItemListByClassID(35)) eq(item.getEnchantLevel(),5,"enchant");
        eq(world.objectCount()-start,4,"gear");
        inv.fail = true;
        try {
            grant.invoke(null,inv,gear,1,5);
            throw new AssertionError("missing injected failure");
        } catch(InvocationTargetException expectedError) {
            eq(expectedError.getCause().getMessage(),"injected write failure","injected");
        }
        eq(world.objectCount()-start,4,"failure leak");
        inv.fail = false;
        pc.loggingOut = true;
        eq(grant.invoke(null,inv,gear,1,1),0,"logout");
        eq(world.objectCount()-start,4,"logout leak");
        pc.loggingOut = false;
        eq(grant.invoke(null,inv,gear,180,2),176,"free slots");
        eq(grant.invoke(null,inv,gear,1,2),0,"full");
        eq(world.objectCount()-start,180,"bound");
        inv.clearItems();
        eq(world.objectCount()-start,0,"final");
        System.out.println("equipment=3 injectedError=1 logout=1 freeSlotsGranted=176 fullRejected=1 retainedAfterClear=0");
    }
}
