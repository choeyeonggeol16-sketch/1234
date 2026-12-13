import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import l1j.server.server.model.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.npc.ai.*;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.NpcEventFactory.*;

public final class EventAiCheck {
    static int serial = 33000;
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    static CNPCClassConst template(int id) {
        var t = new CNPCClassConst();
        t.set_npcId(id); t.set_hp(100); t.set_level(12);
        t.set_name("Event"); t.set_nameid("Event"); t.setImpl("CMonster");
        return t;
    }
    static <T extends CWorldObject> T place(T object, int dx) {
        object.setId(++serial);
        object.setMap((short)0);
        object.setX(32768 + dx);
        object.setY(32768);
        if (object instanceof User player) {
            player.setName("Live" + serial);
            player.setMaxHp(100); player.setCurrentHp(85);
        }
        return object;
    }
    static CMonster monster(int id) { return place(new CMonster(template(id)), 1); }

    // Independent expected roles for this server's existing custom templates.
    static void rules() throws Exception {
        var factions = List.of(
            List.of(45570,45571,45582,45587,45605,45685),
            List.of(45391,45450,45482,45569,45579,45315,45647),
            List.of(7310130,7310131,7310132,7310133),
            java.util.stream.IntStream.rangeClosed(5000119,5000126).boxed().toList(),
            java.util.stream.IntStream.rangeClosed(5100000,5100016).boxed().toList());
        var group = new HashMap<Integer,Integer>();
        for (int i=0;i<factions.size();i++) for (int id:factions.get(i)) group.put(id,i);
        var exclusive = new HashMap<Integer,Integer>();
        exclusive.put(50000004,50000003);
        exclusive.put(50000006,50000007);
        for (int i=50000008;i<=50000014;i+=2) {
            exclusive.put(i,i+1);
            exclusive.put(i+1,i);
        }
        for (int i=7200008;i<=7200020;i++) exclusive.put(i,7200003);
        exclusive.put(14905,7200003);
        exclusive.put(14907,7200003);
        var active = new TreeSet<>(group.keySet());
        active.addAll(exclusive.keySet());
        active.addAll(exclusive.values());
        var ids = new TreeSet<>(active);
        for (int id:active) { ids.add(id-1); ids.add(id+1); }
        ids.addAll(List.of(1,45000,900000,30000001,Integer.MAX_VALUE));
        var actors = new LinkedHashMap<Integer,CMonster>();
        for (int id:ids) {
            var npc = monster(id);
            actors.put(id,npc);
            check(needsNpcRelationEvent(npc)==active.contains(id), "gate "+id);
        }
        check(!needsNpcRelationEvent(null), "null gate");
        int pairs = 0, accepted = 0;
        for (int a:ids) for (int b:ids) {
            boolean expected = exclusive.containsKey(a) ? exclusive.get(a)==b
                    : group.containsKey(a) && group.containsKey(b) && !group.get(a).equals(group.get(b));
            var source = actors.get(a);
            var target = actors.get(b);
            if (isNpcTargetCandidate(source,target)!=expected)
                throw new AssertionError("relation "+a+" -> "+b);
            if (expected) accepted++;
            pairs++;
        }
        var gate = actors.get(5100000);
        var priest = actors.get(45570);
        var enemy = actors.get(45391);
        var dummy = place(new CScarecrow(template(45391)),1);
        check(isNpcTargetCandidate(gate,dummy) && !isNpcTargetCandidate(priest,dummy),"gate dummy");
        enemy.setHiddenStatus(1);
        check(isNpcTargetCandidate(gate,enemy) && !isNpcTargetCandidate(priest,enemy),"hidden enemy");
        enemy.setHiddenStatus(0);
        enemy.setMap(l1j.server.MapReader.getDefaultReader().read(1));
        check(!isNpcTargetCandidate(gate,enemy),"wrong map");
        enemy.setMap((short)0);
        enemy.setX(32777);
        var ally = actors.get(45571);
        check(isBetterSightTarget(priest,enemy,ally) && !isBetterSightTarget(priest,ally,enemy),"faction rank");
        var user = place(new User(),1);
        check(isBetterSightTarget(priest,enemy,user) && !isBetterSightTarget(priest,user,enemy),"NPC preference");
        var wanted = actors.get(50000003);
        wanted.setX(32778);
        check(isBetterSightTarget(actors.get(50000004),wanted,ally),"duel rank");
        System.out.println("PASS relation templates="+active.size()+" pairs="+pairs+" eligible="+accepted+" hidden/dummy/rank");
    }

    static void inbox() {
        var npc = monster(45570);
        var attacker = monster(45391);
        var posts = new CNPCEvent[] {
            CreateSeeCreatureEvent(npc,attacker), CreateAttackedEvent(npc,attacker,Integer.MAX_VALUE),
            CreateClanAttackedEvent(npc,attacker,37), CreateHelpEvent(npc,attacker),
            CreateHateEvent(npc,attacker,19), CreateInvisibilityEvent(npc,attacker)
        };
        int[] values = {CNPC.HATE_EVENT_SIGHT,CNPC.HATE_EVENT_ATTACKED_TAG | CNPC.HATE_EVENT_DAMAGE_VALUE_MASK,
                CNPC.HATE_EVENT_CLAN_TAG | 37,CNPC.HATE_EVENT_GROUP_LINK,19,CNPC.HATE_EVENT_INVISIBILITY};
        for (var event:posts) check(npc.PostNpcEvent(event),"post");
        var head = npc.TakeNpcEvents();
        var ptr = head;
        for (int i=0;i<posts.length;i++) {
            check(ptr==posts[i] && ptr.epoch==npc.npcEventEpoch() && ptr.cha==attacker && ptr.value==values[i],"FIFO payload");
            ptr = ptr.next;
        }
        check(ptr==null && npc.TakeNpcEvents()==null,"FIFO drain");
        CNPCEvent.ReleaseChain(head);
        for (var event:posts) check(event.cha==null && event.next==null && event.epoch==0 && event.value==0,"recycle");
        System.out.println("PASS NPC event FIFO, epoch, payload, damage clamp and release");
    }

    static final class Viewer extends User {
        boolean hidden, fail;
        List<CWorldObject> seen;
        boolean failSight;
        @Override public boolean knownsObject(CWorldObject o) {
            if (failSight) throw new IllegalStateException("test knowns");
            if (seen!=null) seen.add(o);
            return super.knownsObject(o);
        }
        @Override public boolean isInvisble() { return hidden; }
        @Override public boolean isGhost() {
            if (fail) throw new IllegalStateException("test visibility");
            return false;
        }
    }
    static void restored() {
        var pc=place(new Viewer(),0);
        for (int n=0;n<8;n++) pc.addKnownObject(monster(45570+n));
        var extra=place(new CWorldObject(),1);
        pc.addKnownObject(extra);
        var expected=pc.getKnownObjects().stream().filter(o->o instanceof CMonster).toList();
        pc.seen=new ArrayList<>();
        pc.hidden=true;
        onPlayerVisibilityRestored(pc);
        check(pc.seen.isEmpty(),"still invisible");
        pc.hidden=false;
        onPlayerVisibilityRestored(pc);
        check(pc.seen.equals(expected),"original SEE order");
        pc.seen=null;
        var outer = pc.borrowKnownObjects();
        try {
            pc.failSight=true;
            try { onPlayerVisibilityRestored(pc); throw new AssertionError("no callback"); }
            catch(IllegalStateException e) { check("test knowns".equals(e.getMessage()),"restore callback"); }
            finally { pc.failSight=false; }
            check(outer.size()==9,"restore nested buffer");
        } finally { pc.releaseKnownObjects(outer); }
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long thread=Thread.currentThread().threadId();
        long[] bytes=new long[5];
        for (int pass=-3;pass<bytes.length;pass++) {
            long before=bean.getThreadAllocatedBytes(thread);
            for (int n=0;n<10000;n++) {
                if ((n&1)==0) pc.removeKnownObject(extra);
                else pc.addKnownObject(extra);
                onPlayerVisibilityRestored(pc);
            }
            if (pass>=0) bytes[pass]=bean.getThreadAllocatedBytes(thread)-before;
        }
        Arrays.sort(bytes);
        System.out.println("OBSERVATION visibility restore scans=10000 changingKnownSet allocatedBytes="+bytes[2]);
        System.out.println("PASS visibility restore order, nested exception and changing known objects");
    }
    static void measure(CMonster npc, User old, User expected) {
        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        int loops=20000;
        long thread=Thread.currentThread().threadId();
        long[] samples=new long[5];
        for(int i=-3;i<samples.length;i++){
            long before=bean.getThreadAllocatedBytes(thread);
            for(int n=0;n<loops;n++) check(findInvisibilityRetarget(npc,old)==expected,"target allocation probe");
            long used=bean.getThreadAllocatedBytes(thread)-before;
            if(i>=0)samples[i]=used;
        }
        Arrays.sort(samples);
        System.out.println("OBSERVATION retarget scans="+loops+" allocatedBytes="+samples[2]);
        if(Boolean.getBoolean("rkern.npcai")) check(samples[2]<loops*16L,"per-scan allocation");
    }
    static void selection() throws Exception {
        var world = CWorld.getInstance();
        var grid = world.getClusterGrid();
        Method enter = LocalWorldMap.class.getDeclaredMethod("enterSilently",CWorldObject.class);
        Method leave = LocalWorldMap.class.getDeclaredMethod("leaveSilently",CWorldObject.class);
        enter.setAccessible(true); leave.setAccessible(true);
        var source = monster(50000004);
        var first = monster(50000003);
        var old = place(new User(),1);
        var lower = place(new Viewer(),0);
        var higher = place(new Viewer(),2);
        var far = place(new Viewer(),5);
        var objects = List.of(source,first,old,higher,lower,far);
        try {
            for (CWorldObject actor : objects) enter.invoke(grid,actor);
            check(findNpcTarget(source)==first && findNpcTarget(first)==null,"directional grid target");
            check(findInvisibilityRetarget(source,old)==lower,"equal distance lower id");
            lower.hidden = true;
            check(findInvisibilityRetarget(source,old)==higher,"visibility");
            higher.setDead(true);
            check(findInvisibilityRetarget(source,old)==far,"dead target");
            higher.setDead(false); lower.hidden = false;
            var outer=world.borrowVisiblePlayerFast(source);
            try {
                lower.fail=true;
                try { findInvisibilityRetarget(source,old); throw new AssertionError("missing exception"); }
                catch(IllegalStateException expected){ check("test visibility".equals(expected.getMessage()),"exception"); }
                finally { lower.fail=false; }
                check(outer.contains(lower),"outer snapshot");
            } finally { world.releaseVisiblePlayerFast(outer); }
            measure(source,old,lower);
        } finally {
            for(CWorldObject actor:objects)leave.invoke(grid,actor);
        }
        System.out.println("PASS directional grid targeting, visibility, distance ties, dead filtering and nested scan cleanup");
    }
    public static void main(String[] args) {
        try {
            rules();
            inbox();
            restored();
            selection();
            long tables = Arrays.stream(NpcEventFactory.class.getDeclaredFields())
                    .filter(f -> Modifier.isStatic(f.getModifiers()) && f.getType().getName().contains("TIntIntHashMap")).count();
            System.out.println("OBSERVATION relation hash tables="+tables);
            if(Boolean.getBoolean("rkern.npcai")) check(tables==0,"relation tables");
        } catch(Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
