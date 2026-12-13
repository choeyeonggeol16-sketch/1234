import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPECIAL_RESISTANCE_NOTI;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.eKind;

/** Standalone, no replacement gameplay classes. Run the same class on both builds. */
public final class CreatureDataCheck {
    private static Instrumentation agent;
    private static final com.sun.management.ThreadMXBean alloc=
            (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    private static final long thread=Thread.currentThread().threadId();
    private static volatile Object keep;
    private static final eKind[] KINDS=eKind.values();
    private static Field holder;
    private static boolean after;
    private static MessageDigest digest;

    public static void premain(String options,Instrumentation inst){agent=inst;}
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static void noData(CCreature c,String why)throws Exception{
        if(after)check(holder.get(c)==null,"allocated by "+why);
    }
    private static CNPCClassConst template() {
        var t=new CNPCClassConst();
        t.set_npcId(45123);t.set_name("creature check");t.set_nameid("creature check");
        t.setImpl("CMonster");t.set_level(20);t.set_hp(300);t.set_mr(45);
        return t;
    }
    private static void measure(String name,Supplier<?> factory,int count)throws Exception{
        for(int i=0;i<1024;i++)keep=factory.get();
        Object[] actors=new Object[count];
        long bytes=alloc.getThreadAllocatedBytes(thread);
        for(int i=0;i<count;i++)actors[i]=factory.get();
        bytes=alloc.getThreadAllocatedBytes(thread)-bytes;
        keep=actors;
        long shallow=agent.getObjectSize(actors[0]);
        for(Object x:actors)if(x instanceof CCreature c)noData(c,"constructor");
        System.out.printf(Locale.ROOT,"SIZE %-12s shallow=%4d B allocated=%.2f B/actor n=%d%n",name,shallow,bytes/(double)count,count);
        keep=null;
    }
    private static void sizes()throws Exception{
        var t=template();
        measure("CWorldObject",CWorldObject::new,16384);
        measure("CCreature",CCreature::new,16384);
        measure("CNPC",()->new CNPC(t),16384);
        measure("CMonster",()->new CMonster(t),16384);
        var pc=new User();
        noData(pc,"User constructor");
        long size=agent.getObjectSize(pc);
        pc.AddPotionRecAmt(1);
        long extra=after?agent.getObjectSize(holder.get(pc)):0;
        System.out.printf("SIZE User shallow=%d B optional=%d B activeShallowPlusModifiers=%d B%n",size,extra,size+extra);
    }
    private static int[] values(CCreature c){
        int[] a=new int[24];
        a[0]=c.GetFireResist();a[1]=c.GetWaterResist();a[2]=c.GetWindResist();a[3]=c.GetEarthResist();
        a[4]=c.GetPvpDamageReduction();a[5]=c.GetPvpDamage();a[6]=c.GetAinEfficiency();
        a[7]=c.GetFouDmgUp();a[8]=c.GetPotionRecAmt();a[9]=c.GetPotionRecRate();a[10]=c.GetHealDefence();
        for(int i=0;i<5;i++){
            a[11+i]=c.GetSpecialResistance(KINDS[i]);a[16+i]=c.GetSpecialPierce(KINDS[i]);
        }
        a[21]=c.GetMDefend();a[22]=c.GetAddedMDefend();a[23]=c.GetOrgMDefend();
        return a;
    }
    private static void record(CCreature c){
        for(int v:values(c))for(int shift=0;shift<32;shift+=8)digest.update((byte)(v>>>shift));
    }
    private static void put(CCreature c,int field,int amount){
        switch(field){
            case 0->c.AddFireResist(amount);
            case 1->c.AddWaterResist(amount);
            case 2->c.AddWindResist(amount);
            case 3->c.AddEarthResist(amount);
            case 4->c.AddPvpDamageReduction(amount);
            case 5->c.AddPvpDamage(amount);
            case 6->c.AddAinEfficiency(amount);
            case 7->c.AddFouDmgUp(amount);
            case 8->c.AddPotionRecAmt(amount);
            case 9->c.AddPotionRecRate(amount);
            case 10->c.AddHealDefence(amount);
            case 11,12,13,14,15->c.AddSpecialResistance(KINDS[field-11],amount);
            case 16,17,18,19,20->c.AddSpecialPierce(KINDS[field-16],amount);
            default->throw new AssertionError(field);
        }
    }
    private static final class Player extends User {
        int notifications;
        @Override public CUserSocket getNetConnection(){notifications++;return null;}
    }
    private static void functional()throws Exception{
        CCreature c=new CCreature();
        check(Arrays.equals(values(c),new int[24]),"defaults");
        for(int f=0;f<21;f++)put(c,f,0);
        c.AddAllNaturalResistance(0);c.SetAinEfficiency(0);
        c.AddAinEfficiency(-999);c.SetAinEfficiency(-1);c.AddFouDmgUp(-4);
        c.AddSpecialResistance(null,1);c.AddSpecialPierce(null,1);
        check(c.GetSpecialResistance(null)==0 && c.GetSpecialPierce(null)==0,"null kinds");
        c.ResetResistanceStats();record(c);noData(c,"zero operations");
        c.SetSkillMDefend(9);c.SetSkillElemental(0x0001fffe00030004L);
        c.SetSkillCombatModifiers(0x0003fffe,0x0008070605040302L,0xff02fd04,0x07060504,false);
        var skill=values(c);
        check(skill[0]==1 && skill[1]==4 && skill[2]==3 && skill[3]==-2 && skill[4]==3 && skill[5]==-2,"packed fields");
        check(skill[11]==6 && skill[12]==0 && skill[17]==12 && skill[20]==8,"kind fields");
        c.ResetResistanceStats();check(Arrays.equals(values(c),skill),"skill survived reset");
        noData(c,"skill-only");record(c);
        c.SetSkillMDefend(0);c.SetSkillCombatModifiers(0,0,0,0,false);c.SetSkillElemental(0L);
        for(int f=0;f<21;f++)put(c,f,1+f);
        int[] expected=values(c);
        for(int f=0;f<21;f++)check(expected[f]==1+f,"independent field "+f);
        Object identity=after?holder.get(c):null;
        c.AddFireResist(900);check(c.GetFireResist()==127,"cap");
        c.AddFireResist(-900);check(c.GetFireResist()==1,"exact uncapped value");
        c.AddWaterResist(-900);check(c.GetWaterResist()==-128,"floor");
        c.AddWaterResist(900);check(c.GetWaterResist()==2,"uncapped negative value");
        c.SetAinEfficiency(400);check(c.GetAinEfficiency()==250,"Ain cap");
        c.SetAinEfficiency(0);check(c.GetAinEfficiency()==0,"Ain clear");
        c.AddFouDmgUp(-500);check(c.GetFouDmgUp()==0,"Fou floor");
        c.AddAllNaturalResistance(6);record(c);
        c.ResetResistanceStats();
        check(Arrays.equals(values(c),new int[24]),"reset all");
        if(after)check(identity!=null && holder.get(c)==identity,"stable publication");
        var passive=new CCreature(){@Override public boolean isPassive(int id){return true;}};
        check(passive.GetWaterResist()==5,"passive");
        noData(passive,"passive");
        passive.AddAllNaturalResistance(500);
        check(passive.GetWaterResist()==132 && passive.GetEarthResist()==132,"cap before passive");
        var pc=new Player();
        int old=pc.notifications;
        pc.AddSpecialResistance(eKind.ALL,0);pc.AddSpecialPierce(eKind.FEAR,0);
        check(pc.notifications-old==2,"zero notification count="+(pc.notifications-old));
        noData(pc,"zero player notifications");
        for(int f=0;f<21;f++)put(pc,f,1+f);
        digest.update(SC_SPECIAL_RESISTANCE_NOTI.encodeFields(pc));
        check(Arrays.equals(Arrays.copyOf(values(pc),21),Arrays.copyOf(expected,21)),"player sources");
        System.out.println("PASS zero writes, passive bonus, clamp/undo, skill channels, reset, user notices and packet");
    }
    private static void randomized(){
        Random rand=new Random(0x881cc);
        CCreature c=new CCreature();
        int[] edges={0,1,-1,126,127,128,-128,-129,32767,-32768,Integer.MAX_VALUE,Integer.MIN_VALUE};
        for(int n=0;n<40000;n++){
            int f=rand.nextInt(30);
            int value=(n&1)==0?rand.nextInt():edges[rand.nextInt(edges.length)];
            switch(f){
                case 21->c.SetAinEfficiency(value);
                case 22->c.AddAllNaturalResistance(value);
                case 23->c.SetSkillElemental(rand.nextLong());
                case 24->c.SetSkillCombatModifiers(value,rand.nextLong(),rand.nextInt(),rand.nextInt(),false);
                case 25->c.SetSkillCombatModifiers(value,rand.nextLong(),false);
                case 26->c.SetSkillMDefend(value);
                case 27->c.SetOrgMDefend(value);
                case 28->c.AddMDefend(value);
                case 29->c.ResetResistanceStats();
                default->put(c,f,value);
            }
            record(c);
        }
        System.out.println("PASS 40000 mixed signed/overflow/interleaved stat updates");
    }
    private static byte[] encode(Object source,boolean omitMap)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        // Live CMap has never been serializable. Omit only that binding in a state-only test.
        try(var out=new ObjectOutputStream(bytes) {
            {enableReplaceObject(omitMap);}
            protected Object replaceObject(Object o){return o instanceof CMap?null:o;}
        }){out.writeObject(source);}
        return bytes.toByteArray();
    }
    private static Object decode(byte[] bytes)throws Exception{
        try(var in=new ObjectInputStream(new ByteArrayInputStream(bytes))){return in.readObject();}
    }
    private static void serialization()throws Exception{
        check(ObjectStreamClass.lookup(CCreature.class).getSerialVersionUID()==1L,"serial UID");
        CCreature c=new CCreature();
        try {encode(c,false);throw new AssertionError("expected nonserializable map");}
        catch(NotSerializableException expected){check(expected.getMessage().contains("Map"),"unexpected serialization error "+expected);}
        noData((CCreature)decode(encode(c,true)),"empty serialized creature");
        for(int f=0;f<21;f++)put(c,f,2*(f+1));
        c.SetSkillMDefend(13);c.SetSkillElemental(0x5566778899L);
        var copy=(CCreature)decode(encode(c,true));
        check(Arrays.equals(values(c),values(copy)),"state roundtrip");
        copy.ResetResistanceStats();check(c.GetPotionRecAmt()==18,"detached serialized state");
        if(after){
            Object data=holder.get(c);
            Object restored=decode(encode(data,false));
            check(restored!=data && restored.getClass()==data.getClass(),"holder roundtrip");
        }
        System.out.println("PASS same-build state serialization (omit original nonserializable CMap), UID=1");
    }
    private static void parallel()throws Exception{
        final int rounds=100, workers=8, edits=1500;
        var pool=Executors.newFixedThreadPool(workers);
        int incorrect=0;
        try{
            for(int round=0;round<rounds;round++){
                CCreature c=new CCreature();
                var gate=new CyclicBarrier(workers);
                ArrayList<Future<?>> tasks=new ArrayList<>();
                for(int i=0;i<workers;i++){
                    final int field=i;
                    tasks.add(pool.submit(()->{
                        gate.await(5,TimeUnit.SECONDS);
                        put(c,field,1);
                        for(int j=0;j<edits;j++)c.AddPotionRecRate(1);
                        return null;
                    }));
                }
                for(var task:tasks)task.get(10,TimeUnit.SECONDS);
                int[] state=values(c);
                for(int f=0;f<workers;f++)check(state[f]==1,"parallel first writer "+f);
                if(c.GetPotionRecRate()!=workers*edits)incorrect++;
                Object identity=after?holder.get(c):null;
                c.ResetResistanceStats();
                if(after)check(identity!=null && holder.get(c)==identity,"reset detached holder");
                check(Arrays.equals(values(c),new int[24]),"post-race reset");
            }
        }finally{pool.shutdownNow();}
        System.out.printf("PARALLEL rounds=%d workers=%d writes/round=%d mismatchRounds=%d%n",rounds,workers,workers*edits,incorrect);
        if(after)check(incorrect==0,"lost concurrent updates");
    }
    private static void run(String arg)throws Exception{
        after=arg.equals("after");
        check(after||arg.equals("before"),"version");
        if(after){holder=CCreature.class.getDeclaredField("m_data");holder.setAccessible(true);}
        digest=MessageDigest.getInstance("SHA-256");
        var item = new l1j.server.server.model.Instance.CItem();
        System.out.printf("LAYOUT CItem=%d LastStatus=%d CNPCEvent=%d%n", agent.getObjectSize(item),
                agent.getObjectSize(item.getLastStatus()),
                agent.getObjectSize(l1j.server.server.model.npc.ai.CNPCEvent.CLOSED));
        sizes();functional();randomized();serialization();parallel();
        System.out.println("DIGEST "+HexFormat.of().formatHex(digest.digest()));
        System.out.println("PASS "+arg+" functional checks");
    }
    public static void main(String[] args){
        try{run(args[0]);}catch(Throwable failure){failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
