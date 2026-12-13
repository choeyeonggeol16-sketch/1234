import java.lang.instrument.Instrumentation;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer;
import l1j.server.server.model.map.CTileMap;
import static l1j.server.server.model.character.skill.CSkillId.*;

public final class EffectSlotsCheck {
    static final boolean PACKED = Boolean.getBoolean("rkern.combat");
    static Instrumentation agent;
    public static void premain(String options, Instrumentation value) { agent=value; }
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static Field field(String name) throws Exception {
        var f=SkillEffectContainer.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static long packed(int id, int seconds) {
        return ((long)id<<32) | Integer.toUnsignedLong(seconds);
    }
    static long[] snapshot(SkillEffectContainer effects) {
        return effects.snapshotActive(id->true, 500001, 500002).effects();
    }
    static void expect(SkillEffectContainer effects, long... expected) {
        long[] actual=snapshot(effects);
        if(!Arrays.equals(actual,expected))
            throw new AssertionError(Arrays.toString(actual)+" vs "+Arrays.toString(expected));
    }

    // Include all retained, nonempty instance arrays. Empty shared storage, the
    // owner and temporary snapshots are excluded. Report container size separately.
    static void measure(String scenario,SkillEffectContainer effects) throws Exception {
        long bytes=0;
        var arrays=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Field f:SkillEffectContainer.class.getDeclaredFields()) {
            if(Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue;
            f.setAccessible(true);
            Object value=f.get(effects);
            if(value!=null && Array.getLength(value)>0 && arrays.add(value))
                bytes+=agent.getObjectSize(value);
        }
        System.out.printf("OBSERVATION effectStorage scenario=%s bytes=%d arrays=%d body=%d%n",
                scenario,bytes,arrays.size(),agent.getObjectSize(effects));
    }
    static void storage(CCreature owner,String label) throws Exception {
        var state=new SkillEffectContainer(owner);
        int size=0;
        for(int n:new int[]{0,1,2,3,8,9,17}) {
            while(size<n) {
                state.put(500000+size,(size+1)*1000);
                size++;
            }
            measure(label+"-"+n,state);
            long[] all=snapshot(state);
            check(all.length==n);
            for(int i=0;i<n;i++) check(all[i]==packed(500000+i,i+1));
        }
        state.clear();
        check(state.isEmpty());
        measure(label+"-cleared17",state);
    }
    // Advance individual deadlines without sleeping or replacing the clock.
    static long due(SkillEffectContainer state,int index,Long replacement) throws Exception {
        if (!PACKED) {
            long[] times=(long[])field("nextTickAtMillis").get(state);
            if (replacement!=null) times[index]=replacement;
            return times[index];
        }
        int[] slots=(int[])field("infectedSkills").get(state);
        int i=slots.length/2+index*2;
        if(replacement!=null) {
            slots[i]=(int)(replacement >>> 32);
            slots[i+1]=replacement.intValue();
        }
        return ((long)slots[i]<<32)|Integer.toUnsignedLong(slots[i+1]);
    }
    static void boundaries(CCreature owner) throws Exception {
        var state=new SkillEffectContainer(owner,-1);
        check(state.isEmpty() && state.tryArmHeartbeat()==0);
        owner.publishTransform(19172);
        state.put(Integer.MIN_VALUE,-1);
        state.put(-99,0);
        state.put(0,Integer.MIN_VALUE);
        check(state.tryArmHeartbeat()==0 && state.contains(Integer.MIN_VALUE));
        state.put(Integer.MAX_VALUE,Integer.MAX_VALUE);
        state.put(500001,999);
        state.put(500002,1999);
        state.put(500003,2001);
        expect(state,packed(Integer.MIN_VALUE,0),packed(-99,0),packed(0,0),
                packed(Integer.MAX_VALUE,2147483),packed(500001,1),packed(500002,1),packed(500003,2));
        check(state.getRemainingTimeSec(0)==0 && state.getRemainingTimeSec(-99)==0);
        check(state.getRemainingTimeSec(555555)==-1 && !state.contains(555555));
        check(due(state,0,null)==0 && due(state,1,null)==0);
        var filtered=state.snapshotActive(id->id>=500000,500001,500002);
        check(filtered.spriteId()==19172 && filtered.effects().length==4);
        filtered.effects()[0]=0;
        check(state.getRemainingTimeSec(Integer.MAX_VALUE)==2147483);
        check(state.snapshotActive(id->id<0,500001,500002).spriteId()==0);
        check(state.snapshotActive(id->false,0,0).effects().length==0);
        var original=snapshot(state);
        long lastTime=due(state,6,null);
        check(state.remove(-99,false) && !state.remove(-99,false));
        check(due(state,1,null)==lastTime);
        check(original[1]==packed(-99,0) && original[6]==packed(500003,2));
        check(snapshot(state)[1]==packed(500003,2));
        state.put(500003,0);
        check(state.getRemainingTimeSec(500003)==0 && due(state,1,null)==0);
        state.put(500003,8000);
        check(state.getRemainingTimeSec(500003)==8 && due(state,1,null)>0);
        check(state.GetInfectedSkillMaskFromOwner(500000,500063)==14);
        state.put(500063,1);
        check(state.GetInfectedSkillMaskFromOwner(500000,500063)==(Long.MIN_VALUE|14));
        int generation=state.tryArmHeartbeat();
        check(generation==1 && state.tryArmHeartbeat()==0);
        state.releaseHeartbeat(5);
        check(state.isHeartbeatValid(generation));
        state.releaseHeartbeat(generation);
        check(!state.isHeartbeatValid(generation));
        int renewed=state.tryArmHeartbeat();
        check(renewed==2 && state.onHeartbeat(generation)==0);
        state.clear();
        check(!state.isHeartbeatValid(renewed) && state.onHeartbeat(renewed)==0);
        check(state.isEmpty() && state.GetInfectedSkillMaskFromOwner(500000,500063)==0);
        owner.publishTransform(0);
    }

    static void specialized(CCreature owner) {
        var state=new SkillEffectContainer(owner);
        state.putArmorBreak(0,Long.MIN_VALUE);
        check(state.armorBreakSource()==Long.MIN_VALUE);
        state.putArmorBreak(1000,91);
        check(state.armorBreakSource()==91);
        state.putBerserkers(10000,true);
        check(state.snapshotActive(id->true,0,0).supportBerserkers());
        state.putBerserkers(5000,false);
        check(!state.snapshotActive(id->true,0,0).supportBerserkers());
        check(state.getRemainingTimeSec(BERSERKERS)==10);
        state.put(COUNTER_MAGIC,6000);
        state.put(ERASE_MAGIC,2000);
        int first=state.claimWard(COUNTER_MAGIC);
        check(first>0 && state.claimWard(COUNTER_MAGIC)==0);
        check(!state.contains(COUNTER_MAGIC) && state.getRemainingTimeSec(COUNTER_MAGIC)==-1);
        expect(state,packed(ARMOR_BRAKE,1),packed(BERSERKERS,10),packed(ERASE_MAGIC,2));
        state.put(COUNTER_MAGIC,-1);
        state.finishWardClaim(COUNTER_MAGIC,first);
        check(state.contains(COUNTER_MAGIC) && state.getRemainingTimeSec(COUNTER_MAGIC)==0);
        int next=state.claimWard(COUNTER_MAGIC);
        check(next>0 && next!=first);
        state.finishWardClaim(COUNTER_MAGIC,-next);
        check(!state.contains(COUNTER_MAGIC) && state.contains(ERASE_MAGIC));
        state.remove(ARMOR_BRAKE,false);
        check(state.armorBreakSource()==0);
        state.put(COUNTER_BARRIER,1000);
        state.put(SHOCK_STUN,1000);
        check(state.contains(COUNTER_BARRIER) && state.containsStunExcept(-1));
        state.clear();
        check(!state.contains(COUNTER_BARRIER) && !state.containsStunExcept(-1));
        check(!state.contains(ERASE_MAGIC) && state.claimWard(ERASE_MAGIC)==0);
    }

    static final class Observer extends CCreature {
        final List<Integer> ended=new ArrayList<>();
        final SkillEffectContainer state=new SkillEffectContainer(this);
        boolean recast;
        @Override public void curePoison() {
            ended.add(STATUS_POISON);
            if(recast) state.put(SHIELD,0);
        }
        @Override public boolean removeSkillModifierFromOwner(int id) {
            ended.add(id);
            return true;
        }
    }

    static void expiry() throws Exception {
        Observer actor=new Observer();
        var state=actor.state;
        state.put(STATUS_POISON,1000);
        int generation=state.tryArmHeartbeat();
        due(state,0,System.currentTimeMillis()-3000L);
        check(state.onHeartbeat(generation)==0 && !state.isHeartbeatValid(generation));
        check(actor.ended.equals(List.of(STATUS_POISON)) && state.isEmpty());
        check((field("expiredScratch").get(state)==null)==PACKED);
        measure("creature-expired1",state);
        for(boolean recast:new boolean[]{false,true}) {
            actor.ended.clear();
            actor.recast=recast;
            state.put(STATUS_POISON,1000);
            state.put(-123,0);
            state.put(SHIELD,1000);
            generation=state.tryArmHeartbeat();
            long now=System.currentTimeMillis();
            due(state,0,now-4000);
            due(state,2,now-4000);
            check(state.onHeartbeat(generation)==0);
            if(recast) {
                check(actor.ended.equals(List.of(STATUS_POISON)));
                expect(state,packed(-123,0),packed(SHIELD,0));
            } else {
                check(actor.ended.equals(List.of(STATUS_POISON,SHIELD)));
                expect(state,packed(-123,0));
                measure("creature-expired2",state);
            }
            state.clear();
        }
        actor.ended.clear();
        for (int i=0;i<35;i++) {
            state.put(600000+i,1000);
            due(state,i,1L);
        }
        state.put(700000,-1);
        state.put(700001,50000);
        long future=System.currentTimeMillis()+60000;
        due(state,36,future);
        generation=state.tryArmHeartbeat();
        check(state.onHeartbeat(generation)==1000);
        expect(state,packed(700001,50),packed(700000,0));
        check(due(state,0,null)==future && due(state,1,null)==0);
        long before=System.currentTimeMillis();
        long original=before-2200;
        due(state,0,original);
        long delay=state.onHeartbeat(generation);
        long after=System.currentTimeMillis();
        long delta=due(state,0,null)-original;
        check(delay>0 && delay<=1000 && delta%1000==0 && delta>=3000);
        check(delta/1000<=1+(after-original)/1000 && delta/1000>=1+(before-original)/1000);
        check(state.getRemainingTimeSec(700001)==50-delta/1000);
        due(state,0,1L);
        check(state.onHeartbeat(generation)==0 && !state.isHeartbeatValid(generation));
        expect(state,packed(700000,0));
        measure("creature-expired35",state);
        state.clear();

        // Zero and negative IDs are valid slots, including the first expiry.
        for (int id:new int[]{0,Integer.MIN_VALUE,-1}) {
            state.put(id,1);
            due(state,0,1L);
            generation=state.tryArmHeartbeat();
            check(state.onHeartbeat(generation)==0 && state.isEmpty() && !state.contains(id));
        }
    }
    static void safetyPause() throws Exception {
        var actor=new CCreature();
        var map=new CTileMap(0,new byte[][]{{0x10,0}},32768,32768,
                false,true,true,true,true,true,true,true,true,true,true,false);
        actor.SetPos(32768,32768,map);
        var state=new SkillEffectContainer(actor);
        state.put(EXP_POTION,1000);
        state.put(670000,1000);
        due(state,0,1L);
        due(state,1,1L);
        int generation=state.tryArmHeartbeat();
        check(state.onHeartbeat(generation)>0 && state.getRemainingTimeSec(EXP_POTION)==1);
        long next=due(state,0,null);
        check(!state.contains(670000) && next>1 && next%1000==1);
        actor.SetPos(32768,32769);
        due(state,0,1L);
        check(state.onHeartbeat(generation)==0 && state.isEmpty());
    }

    static void race() throws Exception {
        var state=new SkillEffectContainer(new CCreature());
        final int base=800000;
        state.put(base,1000);
        var go=new CyclicBarrier(3);
        try(var pool=Executors.newFixedThreadPool(3)) {
            var writer=pool.submit(()->{
                go.await();
                for (int round=0;round<80;round++) {
                    int max=1<<Math.min(8,round+1);
                    for(int i=1;i<max;i++) state.put(base+i,1000*(i+1));
                    // Remove even slots first so this is not just a stack pop.
                    for(int i=2;i<max;i+=2) check(state.remove(base+i,false));
                    for(int i=1;i<max;i+=2) check(state.remove(base+i,false));
                }
                return null;
            });
            var readers=new ArrayList<Future<Void>>();
            for(int thread=0;thread<2;thread++) readers.add(pool.submit(()->{
                go.await();
                int[] seen=new int[256];
                for(int i=1;i<=3000;i++) {
                    check(state.contains(base) && !state.isEmpty() && state.getRemainingTimeSec(base)==1);
                    int member=i&255;
                    int time=state.getRemainingTimeSec(base+member);
                    check(time==-1 || time==1+member);
                    check((state.GetInfectedSkillMaskFromOwner(base,base+63)&1)==1);
                    long[] records=snapshot(state);
                    check(records.length>0 && records.length<=256 && records[0]==packed(base,1));
                    for(long entry:records) {
                        int id=(int)(entry>>32)-base;
                        check(id>=0 && id<256 && (int)entry==id+1 && seen[id]!=i);
                        seen[id]=i;
                    }
                }
                return null;
            }));
            writer.get(40,TimeUnit.SECONDS);
            for(var reader:readers) reader.get(40,TimeUnit.SECONDS);
        }
        expect(state,packed(base,1));
    }

    static void exercise() throws Exception {
        var creature=new CCreature();
        var player=new User();
        storage(creature,"creature");
        storage(player,"player");
        for(CCreature owner:List.of(creature,player)) {
            boundaries(owner);
            specialized(owner);
        }
        System.out.println("PASS player and creature, signed IDs, infinite and finite durations, masks, ward claims, source, snapshot and slot order");
        expiry();
        safetyPause();
        System.out.println("PASS heartbeat generations, phase and catch-up, safety pause, single, double and 35 expirations, ordered callbacks and recast");
        race();
        System.out.println("PASS one writer, two readers, 6000 snapshots across growth and swap removal");
    }
    public static void main(String[] args) {
        try { exercise(); }
        catch(Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
