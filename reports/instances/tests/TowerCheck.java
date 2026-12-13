import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CTower;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.shared.CInstanceTower;
import l1j.server.server.shared.listener.DamageListener;
import l1j.server.server.templates.CNPCClassConst;

public final class TowerCheck {
    static final boolean OLD = CTower.class.getSimpleName().equals("C" + "Tower");
    static final AtomicInteger ids = new AtomicInteger(180000);
    static final StringBuilder events = new StringBuilder();
    static void check(boolean ok) {
        if (!ok) throw new AssertionError(events.toString());
    }
    static void expect(String trace) {
        if (!events.toString().equals(trace)) throw new AssertionError(events+" vs "+trace);
        events.setLength(0);
    }
    static CNPCClassConst template(int templateId) {
        var type = new CNPCClassConst();
        type.set_npcId(templateId);
        type.setImpl("C" + "Tower");
        type.set_name("Tower check");
        type.set_nameid("Tower check");
        type.set_level(12);
        type.set_hp(100);
        return type;
    }
    static CInstanceTower battle() {
        var tower = new CInstanceTower(template(81190));
        tower.setId(ids.incrementAndGet());
        check(tower.getCurrentHp()==100 && !tower.isDead());
        return tower;
    }
    static final class SubTower extends CTower {
        SubTower() { super(template(81190)); setId(ids.incrementAndGet()); }
        void finish(User pc) { super.onDeath(pc); }
    }
    static final class Failure extends RuntimeException {}
    static final class Watch implements DamageListener<CInstanceTower> {
        final String tag;
        final CInstanceTower target;
        final User who;
        boolean allow=true, fail=false;
        Watch(CInstanceTower tower, User player, String id) {
            target=tower; who=player; tag=id;
            tower.add_damage_listeners(this);
        }
        void confirm(CCreature source, CInstanceTower tower) {
            check(source==who && tower==target);
        }
        public boolean is_filter(CCreature source,CInstanceTower tower,int amount) {
            confirm(source,tower);
            events.append(tag).append('F').append(amount);
            return allow;
        }
        public Object on_damage(CCreature source,CInstanceTower tower,int amount) {
            confirm(source,tower);
            check(!tower.isDead());
            events.append(tag).append('H').append(amount);
            return null;
        }
        public Object on_daed(CCreature source,CInstanceTower tower) {
            confirm(source,tower);
            check(tower.isDead() && tower.getStatus()==ActionCodes.ACTION_TowerDie);
            events.append(tag).append('D');
            if(fail) throw new Failure();
            return null;
        }
    }
    static void verify(String scenario, CTower tower, User source, boolean heldBefore, int priorCount) throws Exception {
        boolean held=false;
        try {
            Field f=CTower.class.getDeclaredField("_lastattacker");
            f.setAccessible(true);
            check(OLD);
            held=f.get(tower)==source;
        } catch (NoSuchFieldException expected) { check(!OLD); }
        int retained=0;
        if (tower instanceof CInstanceTower) {
            Field f=CInstanceTower.class.getDeclaredField("_damage_listeners");
            f.setAccessible(true);
            Object list=f.get(tower);
            if(list!=null) retained=((List<?>)list).size();
        }
        System.out.printf("OBSERVATION %s attacker=%s listeners=%d%n",scenario,held,retained);
        check(held==(OLD && heldBefore));
        check(retained==(OLD ? priorCount : 0));
    }

    public static void main(String[] args) {
        // Broadcast initialization starts non-daemon workers in this isolated JVM.
        try { exercise(); }
        catch (Throwable problem) {
            problem.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
    static void exercise() throws Exception {
        User user=new User();
        user.setId(ids.incrementAndGet());
        var tower=battle();
        Watch a=new Watch(tower,user,"A");
        Watch b=new Watch(tower,user,"B");
        new Watch(tower,user,"C");
        tower.receiveDamage(battle(),25);
        expect("");
        a.allow=false;
        tower.receiveDamage(user,5);
        expect("AF5");
        a.allow=true;
        b.allow=false;
        tower.receiveDamage(user,9);
        expect("AF9BF9");
        check(tower.getCurrentHp()==100);
        b.allow=true;
        int hp=100;
        for(int status : new int[]{ActionCodes.ACTION_TowerCrack1,ActionCodes.ACTION_TowerCrack2,ActionCodes.ACTION_TowerCrack3}) {
            tower.receiveDamage(user,25);
            hp-=25;
            check(tower.getCurrentHp()==hp && tower.getStatus()==status);
            expect("AF25BF25CF25AH25BH25CH25");
        }
        tower.receiveDamage(user,25);
        expect("AF25BF25CF25ADBDCD");
        check(tower.isDead() && tower.getCurrentHp()==0);
        tower.receiveDamage(user,1);
        expect("");
        verify("battle-death",tower,user,true,0);
        tower.deleteMe();
        verify("battle-death-delete",tower,user,true,0);

        var broken=battle();
        new Watch(broken,user,"A");
        new Watch(broken,user,"B").fail=true;
        new Watch(broken,user,"C");
        try { broken.receiveDamage(user,100); throw new AssertionError("missing callback failure"); }
        catch (Failure expected) {}
        expect("AF100BF100CF100ADBD");
        check(broken.isDead());
        verify("callback-failure",broken,user,true,3);
        broken.deleteMe();

        var removed=battle();
        new Watch(removed,user,"A");
        new Watch(removed,user,"B");
        removed.deleteMe();
        expect("");
        verify("direct-delete",removed,user,false,2);

        var normal=new CTower(template(65007));
        normal.setId(ids.incrementAndGet());
        normal.receiveDamage(user,21);
        check(normal.getCurrentHp()==79 && normal.getStatus()==32);
        normal.receiveDamage(user,79);
        check(normal.isDead() && normal.getStatus()==36);
        verify("guardian-death",normal,user,true,0);
        normal.deleteMe();
        var sub=new SubTower();
        check(sub.isSubTower());
        sub.finish(user);
        check(sub.isDead() && sub.getStatus()==ActionCodes.ACTION_TowerDie);
        verify("subtower-death",sub,user,true,0);
        sub.deleteMe();
        expect("");
        System.out.println("PASS user damage, non-user ignored, two veto positions, crack thresholds, listener order and identity, death, callback failure, direct deletion and control towers");
    }
}
