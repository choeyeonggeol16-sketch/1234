// 인벤토리 투영 검사의 경계값과 거래당 할당량을 격리 검증한다.
import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.templates.CEtcItem;

public class CapacityCheck {
    static final int MAX = CInventory.MAX_AMOUNT;
    static final String Q = "Inventory quantity limit";
    static final String S = "Projected inventory capacity exceeded";
    static final Class<CInventoryTransaction> TX = CInventoryTransaction.class;
    static MethodHandle check;
    static int uid = 10000;
    static int cases;
    static class Actor extends User {
        Actor() { setId(++uid); }
        @Override public int getMaxWeight() { return 100; }
        CItem put(int key, int count) {
            CItem item = make(key, count, 0);
            item._cha = this;
            getInventory().getItems().add(item);
            return item;
        }
    }
    static CItem make(int key, int count, int weight) {
        CEtcItem type = new CEtcItem();
        type.setItemId(key);
        type.setWeight(weight);
        type.setName("qa");
        CItem item = new CItem(type, count);
        item.setId(++uid);
        return item;
    }
    static Field field(Class<?> cls, String name) throws Exception {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static <T> T empty(Class<T> t) throws Exception {
        Class<?> u = Class.forName("sun.misc.Unsafe");
        return t.cast(u.getMethod("allocateInstance", Class.class).invoke(field(u, "theUnsafe").get(null), t));
    }
    static CInventoryTransaction setup(User... actors) throws Exception {
        var tx = empty(TX);
        Class<?> owners = field(TX, "owners").getType();
        var group = empty(owners);
        field(TX, "primary").set(tx, actors[0]);
        field(TX, "owners").set(tx, group);
        field(owners, "primary").set(group, actors[0]);
        field(owners, "first").set(group, actors[0]);
        if (actors.length > 1) field(owners, "second").set(group, actors[1]);
        if (actors.length > 2) field(owners, "additional").set(group, Arrays.copyOfRange(actors, 2, actors.length));
        return tx;
    }
    static CItem stage(CInventoryTransaction tx, Actor who, CItem item, boolean existing) throws Exception {
        Class<?> type = Class.forName(TX.getName()+"$Entry");
        var ctor = type.getDeclaredConstructor(User.class,CItem.class,boolean.class);
        ctor.setAccessible(true);
        Object e = ctor.newInstance(who,item,existing);
        var add = TX.getDeclaredMethod("addEntry",type);
        add.setAccessible(true);
        add.invoke(tx,e);
        return (CItem)field(type, "image").get(e);
    }
    static void expect(CInventoryTransaction tx, String failure) throws Throwable {
        cases++;
        try {
            check.invokeExact(tx);
            if (failure != null) throw new AssertionError("missing "+failure+" case "+cases);
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().equals(failure)) throw expected;
        }
    }
    static CInventoryTransaction batch(int owners, int rows, int keys) throws Exception {
        Actor[] users = new Actor[owners];
        for (int i = 0; i < owners; i++) users[i] = new Actor();
        var tx = setup(users);
        for (Actor a : users) {
            for (int j = 1; j < rows; j++) a.put(j%keys,1);
            stage(tx,a,make(0,1,0),false);
        }
        return tx;
    }
    static void runChecks() throws Throwable {
        for (int k : new int[]{0,1,-1,555,Integer.MIN_VALUE,Integer.MAX_VALUE}) {
            Actor a = new Actor();
            a.put(k,MAX-1);
            var tx = setup(a);
            CItem added = stage(tx,a,make(k,1,0),false);
            expect(tx,null);
            added.setCount(2);
            expect(tx,Q);
            added.setCount(MAX);
            expect(tx,Q);
        }
        Actor a = new Actor(), b = new Actor(), c = new Actor();
        var tx = setup(a,b,c);
        for (Actor user : new Actor[]{a,b,c}) {
            user.put(0,MAX-1);
            user.put(1,MAX-1);
            stage(tx,user,make(0,1,0),false);
            stage(tx,user,make(1,1,0),false);
        }
        expect(tx,null);
        stage(tx,c,make(1,1,0),false);
        expect(tx,Q);
        expect(batch(1,180,180),null);
        expect(batch(1,181,181),S);
        a = new Actor();
        tx = setup(a);
        for (int j = 0; j < 180; j++) a.put(j,1);
        stage(tx,a,make(1,MAX,0),false);
        expect(tx,Q);
        a = new Actor();
        tx = setup(a);
        CItem scaled = stage(tx,a,make(9,239,1000),false);
        expect(tx,null);
        scaled.setCount(240);
        expect(tx,S);
        a = new Actor();
        tx = setup(a);
        CItem old = a.put(2,MAX);
        CItem image = stage(tx,a,old,true);
        image.setCount(MAX-1);
        expect(tx,null);
        stage(tx,a,make(2,1,0),false);
        expect(tx,null);
        image.setCount(MAX);
        expect(tx,Q);
        image.setCount(0);
        expect(tx,null);
        if (old.getCount() != MAX) throw new AssertionError("live item changed");
        a = new Actor();
        tx = setup(a);
        for (int j=0;j<24;j++) stage(tx,a,make(2,1,0),false);
        stage(tx,a,make(2,MAX-24,0),false);
        expect(tx,null);
        stage(tx,a,make(2,1,0),false);
        expect(tx,Q);
        System.out.println("PASS capacity cases="+cases);
    }
    static void measure(int owners,int rows,int keys) throws Throwable {
        var tx = batch(owners,rows,keys);
        var meter = (ThreadMXBean)ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().threadId();
        int count = 10000;
        for (int i=0;i<5000;i++) check.invokeExact(tx);
        long bytes = meter.getThreadAllocatedBytes(id);
        long t = System.nanoTime();
        for (int i=0;i<count;i++) check.invokeExact(tx);
        long ns = System.nanoTime() - t;
        long delta = meter.getThreadAllocatedBytes(id) - bytes;
        System.out.printf("ALLOC owners=%d rows=%d keys=%d bytes=%d ns=%d%n",owners,rows,keys,delta/count,ns/count);
    }
    public static void main(String[] args) {
        try {
            Config.RATE_WEIGHT_LIMIT=1;
            check = MethodHandles.privateLookupIn(TX,MethodHandles.lookup()).findVirtual(TX,"validateCapacity",MethodType.methodType(void.class));
            runChecks();
            for (int rows : new int[]{1,4,12,13,16,24,25,48,49,64,96,97,98,99,103,104,128,180}) measure(1,rows,rows);
            measure(1,180,4);
            measure(2,180,180);
            measure(3,180,180);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
