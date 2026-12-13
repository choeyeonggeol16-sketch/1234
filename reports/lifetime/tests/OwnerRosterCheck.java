import java.lang.reflect.*;
import java.lang.management.ManagementFactory;
import java.util.*;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.item.doll.*;
import l1j.server.server.templates.CNPCClassConst;

public final class OwnerRosterCheck {
    static final CWorld world=CWorld.getInstance();
    static Method release;
    static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    static CNPCClassConst template(int id) {
        var t=new CNPCClassConst();
        t.set_npcId(id);t.set_name("Check");t.set_nameid("Check");
        t.set_level(10);t.set_hp(100);t.setImpl("CNPC");
        return t;
    }
    static User owner(int id) {
        var pc=new User();
        pc.setId(id);pc.setName("Tester"+id);pc.setMap((short)0);
        pc.setX(32768);pc.setY(32768);
        return pc;
    }
    static CNPC target(int id) {
        var npc=new CNPC(template(71093));
        npc.setId(id);npc.setMap((short)0);npc.setX(32768);npc.setY(32768);
        return npc;
    }
    static final class Escort extends CFollower {
        boolean fail;
        int respawns;
        Escort(User pc,int id) { super(template(71093),target(id),pc); }
        @Override protected synchronized void startAI() {}
        @Override public void spawn(int id,int x,int y,int h,short map) {
            respawns++;
            if(fail) throw new IllegalStateException("injected respawn failure");
        }
    }
    static final class Servant extends CSummon {
        int calls;
        Servant(User owner) { super(template(41000),owner); }
        @Override protected synchronized void startAI() {}
        @Override public void setMasterTarget(CCreature target) {calls++;}
    }
    static CMagicDoll doll(User owner,int itemId)throws Exception {
        var c=CMagicDoll.class.getDeclaredConstructor(CNPCClassConst.class,User.class,int.class,CDoll.class,int.class,int.class);
        c.setAccessible(true);
        var d=c.newInstance(template(200017),owner,0,DollRegistry.byItemId(210070),itemId,0);
        world.storeAndEnterWorld(d);
        owner.addDoll(d);
        var state=CMagicDoll.class.getDeclaredField("activation");
        state.setAccessible(true);
        var activation=state.get(d);
        var finish=activation.getClass().getDeclaredMethod("finishActivation");
        finish.setAccessible(true);
        check((boolean)finish.invoke(activation));
        return d;
    }
    static void logoutActors(User user) throws Exception {
        if(release!=null){ release.invoke(user); return; }
        // Mirror only these two loops from b3b708d quitGame, avoiding final DB saves.
        for(var d:user.getDollList().values())d.deleteDoll(false);
        try { for(var f:user.getFollowerList().values())f.onOwnerLogout(); }
        catch(IllegalStateException injected) {check("injected respawn failure".equals(injected.getMessage()));}
    }
    static void exercise() throws Exception {
        try {release=User.class.getDeclaredMethod("releaseOwnedActors");release.setAccessible(true);}
        catch(NoSuchMethodException old) {}
        boolean legacy=release==null;
        check(legacy==Boolean.getBoolean("rkern.baseline"));
        for(int pass=0;pass<2;pass++) {
            var pc=owner(810001+pass);
            List<Escort> followers=new ArrayList<>();
            List<CMagicDoll> dolls=new ArrayList<>();
            for(int i=0;i<4;i++) {
                followers.add(new Escort(pc,980000+pass*10+i));
                dolls.add(doll(pc,990000+pass*10+i));
            }
            followers.get(0).fail=pass==1;
            logoutActors(pc);
            int f=0,d=0,owners=0;
            for(var e:followers) {
                if(world.findObject(e.getId())==e)f++;
                if(e.getMaster()==pc)owners++;
                if(!legacy)check(e.isDestroyed() && e.respawns==1);
            }
            for(var a:dolls)if(world.findObject(a.getId())==a)d++;
            System.out.printf("OBSERVATION respawnFailure=%s worldFollowers=%d worldDolls=%d followerOwners=%d%n",pass==1,f,d,owners);
            check(f==(legacy?(pass==1?4:2):0) && d==(legacy?2:0) && owners==(legacy?4:0));
            check(pc.getFollowerList().size()==f && pc.getDollList().size()==d);
            for(var e:followers)e.deleteMe();
            for(var a:dolls)a.deleteMe();
            check(pc.getFollowerList().isEmpty() && pc.getDollList().isEmpty());
        }
        var pc=owner(820002);
        var older=new Escort(pc,980301);
        var newer=new Escort(pc,980302);
        int alias=older.getId();
        pc.getFollowerList().put(alias,newer);
        older.deleteMe();
        boolean kept=pc.getFollowerList().get(alias)==newer;
        check(kept!=legacy);
        pc.getFollowerList().remove(alias);
        newer.deleteMe();
        var a=target(990012);var b=target(990012);
        pc.addPet(a);pc.addPet(b);pc.removePet(a);
        check((pc.getPetList().get(a.getId())==b)!=legacy);
        pc.removePet(b);
        System.out.println("OBSERVATION staleRemovalKeptReplacement="+kept);
        var servants=new ArrayList<Servant>();
        for(int i=0;i<4;i++)servants.add(new Servant(pc));
        var mx=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples=new long[5];
        for(int i=-4;i<5;i++){
            long first=mx.getCurrentThreadAllocatedBytes();
            for(int j=0;j<30000;j++)pc.setPetTarget(pc);
            long bytes=mx.getCurrentThreadAllocatedBytes()-first;
            if(i>=0)samples[i]=bytes;
        }
        for(var s:servants)check(s.calls==270000);
        Arrays.sort(samples);
        System.out.println("ALLOC targetDispatch bytes="+samples[2]+" samples="+Arrays.toString(samples));
        Method remove=Class.forName("l1j.server.server.model.character.skill.CSkillEffectActivation")
                .getDeclaredMethod("deleteAllSummons",User.class);
        remove.setAccessible(true);
        remove.invoke(null,pc);
        int left=pc.getPetList().size();
        check(left==(legacy?2:0));
        System.out.println("OBSERVATION bulkSummonsRemaining="+left);
        for(var s:servants)s.deleteMe();
        check(pc.getPetList().isEmpty());
        System.out.println("PASS 2 owner cleanup scenarios, stale IDs, four target recipients and mass removal");
    }
    public static void main(String[] args) {
        try {exercise();}catch(Throwable x){x.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
