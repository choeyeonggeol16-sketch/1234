package boxcheck;

import java.io.*;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.*;
import java.util.stream.*;

import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.*;
import l1j.server.server.model.item.L1TreasureBox;
import l1j.server.server.templates.L1EtcItem;
import static boxcheck.Trace.*;
import static l1j.server.server.model.inventory.L1InventoryTransaction.*;

public class BoxCheck {
    static final int OTHER = 871231;
    static final int[] BOXES = {4100177,736,4100138,4100020,30151,30152,30153,30154,30155,30156,
        30102,30103,4100145,OTHER};
    static final int[] REWARDS = {900154,900155,900156,900157,900158,900159,900160,900161,900162,900163,
        900164,900168,4100136,736,737,738,4100022,4100023,4100024,4100025,4100026,4100027,4100028,
        4100029,4100030,4100031,4100032,4100033,40222,41148,210125,5559,210130,210131,210132,3000094,
        40346,40354,40362,40370,3000090,3000096,20049,20050,222306,222304,20271,3000092,3000091,3000095,
        505011,505015,505012,620,625,626,623,618,619,616,622,617,40308,40444};
    static final String BOXSET = ids(BOXES);
    static final String REWARDSET = ids(REWARDS);
    static MessageDigest digest;
    static DataOutputStream out;
    static Pc pc;
    static int cases, announcements, personal, warnings;
    static int typeFlags;
    static boolean settlement, rollback, absent;
    static Runnable beforeReplay;
    static final String cls = "l1j.server.server.model.item.L1TreasureBox";
    static String ids(int[] a){return Arrays.stream(a).mapToObj(Integer::toString).collect(Collectors.joining(","));}
    static class Inv extends CUserInventory {
        L1ItemInstance source;
        Inv(Pc owner) { super(owner); }
        @Override public L1ItemInstance GetByServerID(int id) {
            if (source.getId()==id) return source;
            if (!absent) for (var item : grants) if(item.getId()==id) return item;
            return null;
        }
    }
    static class Pc extends L1PcInstance {
        final Inv inv = new Inv(this);
        @Override public CUserInventory getInventory(){return inv == null ? super.getInventory() : inv;}
    }
    static void set(Object obj,String name,Object value) throws Exception {
        Field f=obj.getClass().getDeclaredField(name); f.setAccessible(true); f.set(obj,value);
    }
    static Object item(int id,int chance) throws Exception {
        var c=Class.forName(cls+"$Item").getDeclaredConstructor();
        c.setAccessible(true);
        var i=c.newInstance();
        set(i,"_itemId",id); set(i,"_count",2); set(i,"_chance",chance);
        set(i,"_enchant",1); set(i,"_attr",2);
        return i;
    }
    static L1EtcItem template(int id) {
        var t = new L1EtcItem();
        t.setItemId(id); t.setType2(0); t.setName("획득품"+id); t.setNameId("아이템"+id);
        t.setEndedTimeMessage((id&1)==1);
        return t;
    }
    static void check(boolean ok,String why) {
        if(!ok) throw new AssertionError(why+" "+events);
    }
    static long count(String prefix){return events.stream().filter(s->s.startsWith(prefix)).count();}
    static void run(int boxId,String type,int... idChancePairs) throws Exception {
        events.clear(); cases++;
        var box=new L1TreasureBox();
        set(box,"_boxId",boxId); Field enumValue=Class.forName(cls+"$TYPE").getField(type); enumValue.setAccessible(true); set(box,"_type",enumValue.get(null));
        var items = new CopyOnWriteArrayList<Object>();
        int sum=0;
        for(int i=0; i<idChancePairs.length; i+=2){
            items.add(item(idChancePairs[i],idChancePairs[i+1]));
            sum+=idChancePairs[i+1];
        }
        set(box,"_items",items); set(box,"_totalChance",sum);
        var t=template(boxId);
        pc.inv.source=new L1ItemInstance(t,1);
        pc.inv.source.setId(-21);
        boolean special = pc._ErzabeBox || pc._SandwormBox;
        boolean account = settlement;
        box.openAtomic(pc, pc.inv.source, account ? tx->add("prepared") : null, ()->add("followup"));
        check(success!=null && events.contains(account ? "queued-release":"queued"),"no callback");
        check(count("sound:")==0 && count("personal:")==0 && count("green:")==0 && count("players:")==0 &&
            count("broadcast:")==0 && count("playersGreen:")==0 && count("followup")==0,"early notice");
        for (var g : grants) check(g.getOpenEffect()==0,"early effect");
        if(beforeReplay!=null) beforeReplay.run();
        add(rollback?"rollback":"replay");
        if(rollback){
            failure.run();
            check(count("failure:")==1 && count("personal:")==0 && count("followup")==0 && count("sound:")==0,"rollback notice");
            for(var g : grants) check(g.getOpenEffect()==0,"rollback effect");
        }else{
            success.run();
            check(count("personal:")==grants.size() && events.getLast().equals("followup") &&
                events.get(events.size()-2).equals("sound:99:470"),"postcommit order");
            for (var g : grants) {
                check(g.getOpenEffect()==(absent?0:g.getItem().isEndedTimeMessage()?1:32),"open effect");
                add("effect:"+g.getOpenEffect());
            }
            if (special) check(!pc._ErzabeBox && !pc._SandwormBox && count("green:")==1 &&
                count("broadcast:")==0 && count("players:")==0,"special notice");
        }
        out.writeInt(boxId);
        out.writeUTF(type);
        out.writeUTF(Arrays.toString(idChancePairs));
        out.writeBoolean(Config.SysMsg);
        out.writeInt(events.size());
        for(String s : events) out.writeUTF(s);
        personal+=count("personal:");
        announcements+=count("players:")+count("green:");
        settlement=rollback=absent=false; beforeReplay=null;
    }
    public static void main(String[] args) throws Exception {
        CWorld.getInstance();
        CompanionClassInfo.do_load();
        for(int id : REWARDS) CObjectDB.LoadItem().getAllTemplates().put(id,template(id));
        pc=new Pc(); pc.setId(99); pc.setName("테스트");
        Logger logger=Logger.getLogger(L1TreasureBox.class.getName());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler(){
            public void publish(LogRecord rec){
                warnings++;
                add("warn:"+rec.getMessage()+":"+rec.getThrown().getClass().getName());
            }
            public void flush(){}
            public void close(){}
        });
        digest=MessageDigest.getInstance("SHA-256");
        out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
        Config.BossAreaDropBossIds3=BOXSET;
        Config.BossAreaDropBossIds2=REWARDSET;
        for(boolean show : new boolean[]{false,true}) {
            Config.SysMsg=show;
            for(int b : BOXES) for(int id : REWARDS) {
                run(b,"SPECIFIC",id,0);
                run(b,"SPECIFIC",id,1);
                run(b,"RANDOM",id,1);
                run(b,"RANDOM_SPECIFIC",id,0,id,1,40308,0);
                check(grants.size()==2,"mixed fixed+random");
            }
        }
        System.out.printf("PASS matrix boxes=%d rewards=%d cases=%d SHA256=%s%n",BOXES.length,REWARDS.length,cases,
            HexFormat.of().formatHex(digest.digest()));
        for(int i=0; i<6; i++){
            roll=i;
            pc._SandwormBox=true; run(30103,"RANDOM",40308,1);
            if(i<3){pc._ErzabeBox=true; run(30102,"RANDOM",40308,1);}
        }
        roll=4;
        run(3000045,"RANDOM",405,2,737,3);
        run(3000038,"SPECIFIC",737,0);
        Config.BossAreaDropBossIds3=""; Config.BossAreaDropBossIds2="";
        run(OTHER,"RANDOM",737,1);
        check(count("players:")==0,"empty config");
        beforeReplay=()->{
            Config.BossAreaDropBossIds3="1, 871 231, 2";
            Config.BossAreaDropBossIds2="7 37, 40308";
            Config.SysMsg=true;
        };
        settlement=true;
        run(OTHER,"RANDOM",737,1);
        check(count("players:")==1 && count("sound:")==3,"replay-time config");
        Config.BossAreaDropBossIds2="40308";
        run(OTHER,"RANDOM",737,1);
        check(count("players:")==0,"reward reload");
        Config.BossAreaDropBossIds3="40308";
        run(OTHER,"RANDOM",40308,1);
        check(count("players:")==0,"box reload");
        Config.BossAreaDropBossIds2="bad";
        run(OTHER,"SPECIFIC",737,0);
        check(count("warn:")==1,"bad rewards even on box miss");
        Config.BossAreaDropBossIds3="bad";
        run(OTHER,"SPECIFIC",737,0);
        check(count("warn:")==1,"bad boxes");
        Config.BossAreaDropBossIds3=BOXSET;
        Config.BossAreaDropBossIds2=REWARDSET;
        failFirst=true;
        run(OTHER,"SPECIFIC",737,0,40308,0);
        check(count("warn:")==1 && count("players:")==1,"one failed notice");
        rollback=true; run(OTHER,"SPECIFIC",737,0);
        absent=true; run(OTHER,"RANDOM",737,1);
        check(count("players:")==1,"absent stack");
        System.out.printf("PASS cases=%d personal=%d announcements=%d draws=%d warnings=%d extra-SHA256=%s%n",cases,
            personal,announcements,drawCount,warnings,HexFormat.of().formatHex(digest.digest()));
    }
}
