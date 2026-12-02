import com.zaxxer.hikari.HikariDataSource;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.TextMapReader;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.L1Object;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.drop.CContributeData;
import l1j.server.server.model.item.drop.ItemDropStruct;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_Serchdrop2;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.templates.L1Npc.DropDefinition;
import l1j.server.server.templates.L1EtcItem;
import gnu.trove.map.TIntObjectMap;

public final class NpcDropRegression {
    static final int A=700001,B=700002,UNKNOWN=799999, ID=900001, OTHER=900002, POT=900003, LIGHT=900004;
    static final int ADENA=L1ItemId.ADENA, HEAL=L1ItemId.POTION_OF_HEALING;
    static final AtomicInteger queries=new AtomicInteger(), reads=new AtomicInteger(), assertions=new AtomicInteger();
    record Data(List<Map<String,Object>> normal,List<Map<String,Object>> adena,int fail) {}
    static volatile Data data;
    static final Map<String,Object> map=Map.of("mapid",0,"drop_rate",1.0,"startX",100,"endX",110,"startY",100,"endY",110);
    static final Method PREP=method(L1MonsterInstance.class,"PrepareLiveDropInventory",boolean.class);
    static final Class<?> JOB=Arrays.stream(L1MonsterInstance.class.getDeclaredClasses()).filter(c->c.getSimpleName().equals("DeathSettlement")).findFirst().orElseThrow();
    static final Method DEATH=method(L1MonsterInstance.class,"BeforeDropItemOnDying",JOB);
    static final Method DESC=method(SC_Serchdrop2.class,"loadDescription",int.class);
    static final class Mob extends L1MonsterInstance {
        Mob(L1Npc p){super(p);}
        void morph(L1Npc p){transform(p);}
    }
    static Field field(Class<?> c,String n) throws Exception {var f=c.getDeclaredField(n);f.setAccessible(true);return f;}
    static Method method(Class<?> c,String n,Class<?>...types) {
        try{var m=c.getDeclaredMethod(n,types);m.setAccessible(true);return m;}catch(Exception e){throw new AssertionError(e);}
    }
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);assertions.incrementAndGet();}
    static Map<String,Object> row(int npc,int item,int min,int max,int chance){
        return Map.of("mobId",npc,"itemId",item,"min",min,"max",max,"chance",chance);
    }
    static Data generation(int v,int fail) {
        return new Data(List.of(row(ID,A,v,v,1000000),row(ID,B,v,v,0),
            row(POT,HEAL,1,1,1000000),row(LIGHT,40002,1,1,1000000)),
            List.of(row(ID,ADENA,v,v,1000000),row(OTHER,ADENA,v+10,v+10,1000000)),fail);
    }
    static Object zero(Class<?> c) {
        if(c==boolean.class)return false;if(c==int.class)return 0;if(c==long.class)return 0L;
        if(c==short.class)return (short)0;if(c==byte.class)return (byte)0;if(c==double.class)return 0d;
        if(c==float.class)return 0f;if(c==char.class)return (char)0;return null;
    }
    @SuppressWarnings("unchecked") static <T>T proxy(Class<T> c,InvocationHandler h) {
        return (T)Proxy.newProxyInstance(c.getClassLoader(),new Class[]{c},h);
    }
    static ResultSet rows(List<Map<String,Object>> rows,boolean failMid) {
        int[] pos={-1};
        return proxy(ResultSet.class,(p,m,a)->{
            String n=m.getName();
            if(n.equals("next")){
                if(failMid&&pos[0]==0)throw new SQLException("injected mid-read failure");
                return ++pos[0]<rows.size();
            }
            if(n.equals("getMetaData"))return proxy(ResultSetMetaData.class,(q,x,b)->switch(x.getName()){
                case "getColumnCount"->1;case "getColumnLabel","getColumnName"->"class_id";default->zero(x.getReturnType());});
            if(n.startsWith("get")&&a!=null&&a.length>0&&pos[0]>=0&&pos[0]<rows.size()){
                Object v=rows.get(pos[0]).get(String.valueOf(a[0]));
                if(v==null)return zero(m.getReturnType());
                if(v instanceof Number x)return switch(n){case "getInt"->x.intValue();case "getLong"->x.longValue();case "getDouble"->x.doubleValue();case "getByte"->x.byteValue();case "getShort"->x.shortValue();default->v;};
                return v;
            }
            return zero(m.getReturnType());
        });
    }
    static final class FakePool extends HikariDataSource {
        @Override public Connection getConnection() {
            Data d=data; // one immutable fixture generation per JDBC connection
            return proxy(Connection.class,(p,m,a)->{
                if(!m.getName().equals("prepareStatement"))return zero(m.getReturnType());
                String sql=(String)a[0];
                return proxy(PreparedStatement.class,(q,x,b)->{
                    if(!x.getName().equals("executeQuery"))return zero(x.getReturnType());
                    reads.incrementAndGet();
                    if(sql.equals("SELECT * FROM droplist")){
                        queries.incrementAndGet();
                        if(d.fail==1)throw new SQLException("injected normal query failure");
                        return rows(d.normal,d.fail==3);
                    }
                    if(sql.equals("SELECT * FROM droplist_adena")){
                        queries.incrementAndGet();
                        if(d.fail==2)throw new SQLException("injected adena query failure");
                        return rows(d.adena,false);
                    }
                    if(sql.equals("SELECT * FROM mapids"))return rows(List.of(map),false);
                    if(sql.equals("SELECT * FROM drop_item"))return rows(List.of(
                        Map.of("item_id",A,"drop_rate",1.0,"drop_amount",2.0),
                        Map.of("item_id",ADENA,"drop_rate",1.0,"drop_amount",3.0)),false);
                    return rows(List.of(),false);
                });
            });
        }
    }
    static L1Npc proto(int id) {
        L1Npc p=new L1Npc();p.set_npcId(id);p.set_name("NPC-"+id);p.set_nameid("NPC-"+id);p.set_hp(100);p.set_level(10);return p;
    }
    static void item(int id,int type,boolean stack) {
        L1EtcItem t=new L1EtcItem();t.setItemId(id);t.setName("ITEM-"+id);t.setNameId("ITEM-"+id);
        t.setType2(0);t.setType(type);t.setBless(1);t.set_stackable(stack);
        CObjectDB.LoadItem().getAllTemplates().put(id,t);
    }
    static void verifyLazyInventory(L1Npc template)throws Exception {
        final int count=34523;
        L1NpcInstance[] idle=new L1NpcInstance[count];
        for(int i=0;i<count;i++) {
            L1NpcInstance npc=idle[i]=new L1NpcInstance(null);
            check(npc.getInventoryIfPresent()==null&&!npc.isInventoryRetired(),"idle allocation");
        }
        CInventory blank=new CInventory();
        L1ItemInstance probe=new L1ItemInstance(CObjectDB.GetItem(A),1);
        for(int n:new int[]{-1,0,1,2,100,2000000000,Integer.MAX_VALUE})
            check(CInventory.CheckAddableToEmptyNpcInventory(probe,n)==blank.CheckAddable(probe,n),"empty admission "+n);
        check(CInventory.CheckAddableToEmptyNpcInventory(null,1)==blank.CheckAddable((L1ItemInstance)null,1),"null admission");
        var lightClass=Class.forName("l1j.server.server.model.CLight");
        Method light=method(lightClass,"calculate",L1Character.class);
        for(int i=0;i<count;i+=17){
            var npc=idle[i];npc.setLightSize(3);
            check((int)light.invoke(null,npc)==3,"template light");
            check(!l1j.server.server.model.npc.ai.CNpcItemUse.UseItem(npc,0,100),"empty heal");
            check(!l1j.server.server.model.npc.ai.CNpcItemUse.UseItem(npc,1,100),"empty haste");
            check(npc.getInventoryIfPresent()==null,"read allocated inventory");
        }
        try(var pool=Executors.newFixedThreadPool(8)){
            for(int i=0;i<128;i++){
                final L1NpcInstance npc=idle[i];
                CountDownLatch go=new CountDownLatch(1);
                var calls=new ArrayList<Future<CInventory>>();
                for(int t=0;t<8;t++)calls.add(pool.submit(()->{go.await();return npc.getInventory();}));
                go.countDown();
                CInventory first=calls.getFirst().get(5,TimeUnit.SECONDS);
                check(first!=null,"first inventory");
                for(var call:calls)check(call.get(5,TimeUnit.SECONDS)==first,"one inventory publication");
                check(npc.getInventoryIfPresent()==first&&npc.getInventory()==first,"stable inventory");
                npc.setInventory(null);
                check(npc.isInventoryRetired()&&npc.getInventory()==null&&npc.getInventoryIfPresent()==null,"detached cannot recreate");
                npc.setInventory(first);
                check(!npc.isInventoryRetired()&&npc.getInventory()==first,"explicit reattach");
            }
        }
        L1NpcInstance destroyed=idle[count-1];
        destroyed._destroyed=true;
        check(destroyed.getInventory()==null,"destroyed cannot allocate");
        Mob morph=new Mob(template);
        check(prepare(morph,false)&&morph.getInventoryIfPresent()==null,"deferred before morph");
        morph.morph(template);
        check(morph.getInventoryIfPresent()==null&&!morph.is_storeDroped(),"deferred after morph");
        int retained=0;
        for(var npc:idle)if(npc.getInventoryIfPresent()!=null)retained++;
        check(retained==128,"only 128 of 34523 NPCs hold inventory");
        System.out.println("PASS lazy NPC inventory: 34523 constructors, 1024 concurrent first access calls, no light/potion allocation, detach/reattach and deferred morph");
    }
    static int amount(CInventory inv,int id){return inv.GetItemAmount(id);}
    static boolean prepare(Mob m,boolean transform)throws Exception{return (Boolean)PREP.invoke(m,transform);}
    static Object job(Mob m,int epoch)throws Exception{
        var ctor=JOB.getDeclaredConstructor(L1MonsterInstance.class,L1Character.class,int.class);ctor.setAccessible(true);
        return ctor.newInstance(m,null,epoch);
    }
    static Object dying(Mob m,int epoch)throws Exception{
        field(L1MonsterInstance.class,"_deathEpoch").setInt(m,epoch);
        m.setDead(true);m.setDeathProcessing(true);
        return job(m,epoch);
    }
    static boolean death(Mob m,Object j)throws Exception{return (Boolean)DEATH.invoke(m,j);}
    static void snapshot(DropDefinition d,int v){
        check(d.GetItemDropCount()==2&&d.GetItemDrop(0).dropMin()==v&&d.GetItemDrop(1).dropMin()==v
            &&d.GetAdenaDrop().dropMin()==v,"mixed/incomplete definition");
    }

    private static void verifyPartyDropDoesNotBlockWorld(L1Npc template) throws Exception {
        Config.MAX_PT = 8;
        Config.PARTY_LOOT_ENABLE = true;
        Config.PARTY_LOOT_RANGE = 16;
        Config.AUTO_LOOT = 1;
        Config.MAX_NPC_ITEM = 128;
        Config.RATE_WEIGHT_LIMIT_PET = 1;
        Config.ALT_ITEM_DELETION_TYPE = "disabled";
        final int x = 32770;
        final int y = 32770;
        final var world = CWorld.getInstance();
        final int objectsBefore = world.objectCount();
        final var terrain = new L1V1Map(2600, new byte[16][16], x - 3, y - 3,
                false, false, false, false, false, false, false, false, false, true, true, false);
        L1WorldMap.getInstance().addMap(terrain);
        final var killer = new L1PcInstance();
        killer.setId(2_000_401_010);
        killer.getLocation().set(x, y, terrain);
        killer.setMaxHp(100);
        killer.setCurrentHp(100);
        final var routing = new CountDownLatch(1);
        final var party = new CParty() {
            @Override
            public boolean Route(L1Location origin, CInventory source, L1ItemInstance item,
                    CContributeData contribution, L1PcInstance primary, L1PcInstance[] members) {
                routing.countDown();
                return super.Route(origin, source, item, contribution, primary, members);
            }
        };
        check(party.tryAddMember(killer), "party established for the drop");

        final var monster = new L1MonsterInstance(template);
        monster.setId(2_000_401_011);
        monster.getLocation().set(x, y, terrain);
        monster.set_storeDroped(true);
        world.storeAndEnterWorld(monster);
        final var item = new L1ItemInstance(CObjectDB.GetItem(A), 1);
        item.setId(2_000_401_012);
        world.storeObject(item);
        check(monster.getInventory().CreateOrAddItem(item) == item, "corpse will have one drop");

        final var unrelated = new L1Object();
        unrelated.setId(2_000_401_013);
        unrelated.getLocation().set(x, y, terrain);
        final boolean worldProgressed;
        synchronized (killer.autoSaveLifecycleLock()) {
            monster.receiveDamage(killer, monster.getCurrentHp());
            monster.DispatchDeathSettlement();
            check(routing.await(5, TimeUnit.SECONDS) && monster.hasPendingPartyDrop(),
                    "death worker reaches party routing with the recipient lock held");
            check(world.AsyncStoreAndEnterWorld(unrelated)
                            && world.AsyncMove(unrelated, x + 1, y, terrain.getId()),
                    "unrelated world work admitted");
            worldProgressed = world.findObject(unrelated.getId()) == unrelated && unrelated.getX() == x + 1;
        }

        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (monster.isDeathProcessing() && System.nanoTime() < deadline) LockSupport.parkNanos(100_000L);
        final var tile = world.findGroundInventory(x, y, (short) terrain.getId());
        check(!monster.isDeathProcessing() && !monster.hasPendingPartyDrop()
                        && tile != null && tile.GetByServerID(item.getId()) == item
                        && monster.getInventory().getItems().isEmpty(),
                "death settles the exact stack once after the recipient lock is released");
        check(worldProgressed, "world registration and movement wait behind a party drop");
        check(world.deleteGroundItem(item, terrain), "settled drop cleanup");
        world.removeObject(unrelated);
        monster.deleteMe();
        check(world.objectCount() == objectsBefore, "world objects retired after the drop");
        System.out.println("PASS unrelated world registration and movement while a lethal hit's party drop waits");
    }

    public static void main(String[] args) {
        try {
            run();
            // This is an isolated JVM, not GameServer startup/shutdown. Some
            // existing world/skill classes start non-daemon workers; report them
            // and terminate only after every regression assertion completed.
            System.out.println("Fixture non-daemon threads: "+Thread.getAllStackTraces().keySet().stream()
                .filter(t->t.isAlive()&&!t.isDaemon()&&t!=Thread.currentThread()).map(Thread::getName).sorted().toList());
            System.exit(0);
        } catch(Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }
    static void run()throws Exception {
        System.setProperty("l1j.jdbc.trace","false");
        data=generation(3,0);
        field(DatabaseFactory.class,"DATABASE_POOL").set(null,new FakePool());
        Config.CACHE_MAP_FILES=false;Config.STANDBY_SERVER=false;Config.RATE_DROP_ITEMS=1;Config.RATE_DROP_ADENA=1;
        Arrays.fill((int[][])field(TextMapReader.class,"MAP_INFO").get(null),null);
        field(NpcSpeedData.class,"m_npc_speed_data").set(null,new HashMap<>());
        item(A,0,true);item(B,0,true);item(ADENA,0,true);item(HEAL,0,true);item(40002,2,true);
        L1Npc original=proto(ID), duplicate=proto(ID), clone=original.clone(), other=proto(OTHER);
        L1Npc potion=proto(POT), light=proto(LIGHT), empty=proto(900099);
        @SuppressWarnings("unchecked") TIntObjectMap<L1Npc> templates=(TIntObjectMap<L1Npc>)field(CObjectDB.NpcData.class,"_npcs").get(CObjectDB.LoadNPC());
        for(L1Npc p:List.of(original,other,potion,light,empty))templates.put(p.get_npcId(),p);
        check(queries.get()==0,"binding must not load SQL");
        check(original.GetDropData()==duplicate.GetDropData()&&original.GetDropData()==clone.GetDropData(),"shared holder");
        CObjectDB.LoadNPCDropData();check(queries.get()==2,"two startup queries");
        DropDefinition old=original.GetDropDefinition();snapshot(old,3);
        check(old==duplicate.GetDropDefinition()&&old==clone.GetDropDefinition(),"shared immutable snapshot");
        check(old.GetDisplayItemCount()==2&&old.GetDisplayItemClassId(0)==B&&old.GetDisplayItemClassId(1)==A,"descending display");
        check(potion.GetDropDefinition().RequiresLiveInventory()&&light.GetDropDefinition().RequiresLiveInventory()&&!old.RequiresLiveInventory(),"live item detection");
        check(other.GetDropDefinition().GetItemDropCount()==0&&other.GetDropDefinition().GetAdenaDrop().dropMin()==13,"adena only");
        check(empty.GetDropDefinition()==DropDefinition.EMPTY&&CObjectDB.GetNPCDropDefinition(987654)==DropDefinition.EMPTY,"empty and unknown");
        String desc=(String)DESC.invoke(null,ID);
        check(desc.contains("NPC-"+ID)&&desc.indexOf("ITEM-"+B)<desc.indexOf("ITEM-"+A),"real inspection description");
        int beforeReads=reads.get();
        for(int i=0;i<10000;i++)check(original.GetDropDefinition()==old,"hot snapshot identity");
        for(int i=0;i<100;i++)check(desc.equals(DESC.invoke(null,ID)),"stable inspection");
        check(reads.get()==beforeReads,"no SQL on hot paths");
        ItemDropStruct[] array={new ItemDropStruct(A,4,4,1000000)};
        DropDefinition immutable=new DropDefinition(array,null);array[0]=new ItemDropStruct(B,1,1,0);
        check(immutable.GetItemDrop(0).itemClassId()==A,"defensive array copy");
        ItemDropStruct[] display=new ItemDropStruct[32];
        for(int i=0;i<display.length;i++)display[i]=new ItemDropStruct(A+i,1,1,1000000);
        DropDefinition large=new DropDefinition(display,null);
        check(large.GetDisplayItemCount()==15&&large.GetItemDropCount()==32,"display truncation must not truncate actual drops");
        for(int i=0;i<15;i++)check(large.GetDisplayItemClassId(i)==A+31-i,"display ordering");
        for(int failure=1;failure<=3;failure++){
            data=generation(9,failure);
            boolean rejected=false;try{CObjectDB.ReloadNPCDropData();}catch(IllegalStateException e){rejected=true;}
            check(rejected&&original.GetDropDefinition()==old&&other.GetDropDefinition().GetAdenaDrop().dropMin()==13,"rollback on SQL failure "+failure);
        }
        data=generation(5,0);CObjectDB.ReloadNPCDropData();snapshot(original.GetDropDefinition(),5);
        snapshot(old,3);check(original.GetDropDefinition()==clone.GetDropDefinition(),"old clones follow reload");
        L1Npc rekey=original.clone();rekey.set_npcId(OTHER);
        check(rekey.GetDropDefinition()==other.GetDropDefinition()&&original.GetDropDefinition()!=rekey.GetDropDefinition(),"prototype rekey");
        data=new Data(List.of(),List.of(),0);CObjectDB.ReloadNPCDropData();
        check(original.GetDropDefinition()==DropDefinition.EMPTY&&other.GetDropDefinition()==DropDefinition.EMPTY,"removed rows clear existing holders");
        data=generation(7,0);CObjectDB.ReloadNPCDropData();
        snapshot(original.GetDropDefinition(),7);snapshot(old,3);
        final var workers=Executors.newFixedThreadPool(5);
        try{
            var start=new CountDownLatch(1);
            var writer=workers.submit(()->{start.await();for(int n=1;n<=150;n++){data=generation(n,0);CObjectDB.ReloadNPCDropData();}return null;});
            var readers=new ArrayList<Future<?>>();
            for(int t=0;t<4;t++)readers.add(workers.submit(()->{start.await();for(int n=0;n<50000;n++){
                DropDefinition s=clone.GetDropDefinition();snapshot(s,s.GetAdenaDrop().dropMin());
            }return null;}));
            start.countDown();writer.get(30,TimeUnit.SECONDS);for(var r:readers)r.get(30,TimeUnit.SECONDS);
            snapshot(original.GetDropDefinition(),150);
        }finally{workers.shutdownNow();}
        System.out.println("PASS SQL load, rollback, removal, immutable snapshots, 150 reloads / 200000 concurrent reads, inspection without JDBC");

        data=generation(3,0);CObjectDB.ReloadNPCDropData();
        CWorld world=CWorld.getInstance();int base=world.objectCount();
        Mob ordinary=new Mob(original);
        check(ordinary.getInventoryIfPresent()==null,"ordinary constructor is lazy");
        check(prepare(ordinary,false)&&!ordinary.is_storeDroped()&&ordinary.getInventoryIfPresent()==null,"ordinary drop deferred without allocation");
        Object stale=job(ordinary,99);Object current=dying(ordinary,100);
        check(!death(ordinary,stale)&&ordinary.getInventoryIfPresent()==null,"stale death rejected without allocation");
        check(death(ordinary,current),"first death prepares rewards");
        CInventory inv=ordinary.getInventoryIfPresent();
        check(inv!=null&&ordinary.is_storeDroped()&&amount(inv,A)==6&&amount(inv,B)==0&&amount(inv,ADENA)==9,"death reward exactly once");
        for(int i=0;i<100;i++)check(death(ordinary,current)&&amount(inv,A)==6&&amount(inv,ADENA)==9,"duplicate death retry");
        // Submit competing first attempts for the same death job, not just retries.
        Mob racing=new Mob(original);prepare(racing,false);Object racingJob=dying(racing,106);
        var concurrent=Executors.newFixedThreadPool(8);
        try {
            CountDownLatch go=new CountDownLatch(1);
            var calls=new ArrayList<Future<?>>();
            for(int i=0;i<8;i++)calls.add(concurrent.submit(()->{go.await();for(int n=0;n<100;n++)check(death(racing,racingJob),"racing death attempt");return null;}));
            go.countDown();for(var call:calls)call.get(20,TimeUnit.SECONDS);
            check(amount(racing.getInventory(),A)==6&&amount(racing.getInventory(),ADENA)==9,"concurrent death generates exactly once");
        }finally{concurrent.shutdownNow();}
        racing.getInventory().clearItems();
        check(world.objectCount()==base+2,"two live reward objects");inv.clearItems();check(world.objectCount()==base,"cleanup");
        Mob live=new Mob(potion);check(prepare(live,false)&&live.is_storeDroped()&&amount(live.getInventory(),HEAL)==1,"potion generated alive");
        check(prepare(live,false)&&amount(live.getInventory(),HEAL)==1,"potion no duplicate");
        check(death(live,dying(live,101))&&amount(live.getInventory(),HEAL)==1,"live item no death reroll");live.getInventory().clearItems();
        Mob pickup=new Mob(original);pickup.setPickupItem(true);
        check(prepare(pickup,false)&&pickup.is_storeDroped()&&amount(pickup.getInventory(),A)==6,"pickup path early inventory");
        check(death(pickup,dying(pickup,102))&&amount(pickup.getInventory(),A)==6&&amount(pickup.getInventory(),ADENA)==9,"pickup death only adena");pickup.getInventory().clearItems();
        L1Npc digest=original.clone();digest.set_digestitem(5);
        Mob digestion=new Mob(digest);check(prepare(digestion,false)&&digestion.is_storeDroped()&&amount(digestion.getInventory(),A)==6,"digest path");digestion.getInventory().clearItems();
        Mob tamed=new Mob(original);prepare(tamed,false);
        for(int i=0;i<100;i++)tamed.PrepareDropForTransfer();
        check(tamed.is_storeDroped()&&amount(tamed.getInventory(),A)==6,"taming no repeat");
        tamed.getInventory().clearItems();
        Mob resurrected=new Mob(original);resurrected.setResurrect(true);
        check(death(resurrected,dying(resurrected,103))&&resurrected.getInventory().getItems().isEmpty(),"resurrected corpse no reward");
        Mob morph=new Mob(potion);prepare(morph,false);morph.morph(original);
        check(!morph.is_storeDroped()&&morph.getInventory().getItems().isEmpty(),"transform clears old loot");
        check(death(morph,dying(morph,104))&&amount(morph.getInventory(),A)==6&&amount(morph.getInventory(),ADENA)==9,"transformed reward uses new template");morph.getInventory().clearItems();
        Mob noinv=new Mob(original);noinv.setInventory(null);
        check(!prepare(noinv,false)&&!death(noinv,dying(noinv,105))&&noinv.getInventory()==null,"detached inventory guarded");
        verifyLazyInventory(original);
        check(world.objectCount()==base,"no retained objects after lifecycle tests");
        System.out.println("PASS actual NPC live/deferred death, stale/duplicate jobs, pickup, digest, taming, resurrection, transform and inventory cleanup");

        Mob direct=new Mob(original);CInventory target=direct.getInventory();
        DropDefinition definition=new DropDefinition(new ItemDropStruct[]{
            new ItemDropStruct(A,2,2,1000000),new ItemDropStruct(B,1,1,0)},new ItemDropStruct(ADENA,2,2,1000000));
        Config.RATE_DROP_ADENA=2;
        for(int i=0;i<1000;i++)direct.DropItemToInventory(target,definition);
        check(amount(target,A)==4000&&amount(target,B)==0&&target.getItems().size()==1&&world.objectCount()==base+1,"1000 merges and no detached objects");
        direct.DropItemToInventory(target,new DropDefinition(new ItemDropStruct[]{new ItemDropStruct(UNKNOWN,1,1,1000000)},null));
        check(world.objectCount()==base+1&&amount(target,UNKNOWN)==0,"unknown item does not create object");
        direct.DropItemAdenaToInventory(target,definition);check(amount(target,ADENA)==12,"adena multiplier");
        Config.RATE_DROP_ITEMS=0;direct.DropItemToInventory(target,definition);direct.DropItemAdenaToInventory(target,definition);
        check(amount(target,A)==4000&&amount(target,ADENA)==12,"zero item rate");
        Config.RATE_DROP_ITEMS=1;Config.RATE_DROP_ADENA=0;direct.DropItemAdenaToInventory(target,definition);
        check(amount(target,ADENA)==12,"zero adena rate");
        Config.STANDBY_SERVER=true;direct.DropItemToInventory(target,definition);
        check(amount(target,A)==4000,"standby suppression");Config.STANDBY_SERVER=false;Config.RATE_DROP_ADENA=1;
        target.clearItems();check(world.objectCount()==base,"stack cleanup");
        var reject=new CInventory(){@Override public synchronized L1ItemInstance CreateOrAddItem(L1ItemInstance item){return null;}};
        var fail=new CInventory(){@Override public synchronized L1ItemInstance CreateOrAddItem(L1ItemInstance item){throw new IllegalStateException("injected inventory failure");}};
        DropDefinition one=new DropDefinition(new ItemDropStruct[]{new ItemDropStruct(A,1,1,1000000)},null);
        direct.DropItemToInventory(reject,one);direct.DropItemToInventory(fail,one);
        check(world.objectCount()==base&&reject.getItems().isEmpty()&&fail.getItems().isEmpty(),"rejected and failed item registration cleaned");
        check(queries.get()>0,"loader executed");
        System.out.println("PASS real chance boundaries, multipliers, 1000 merges, zero rates, standby, rejected/failed insertion; assertions="+assertions.get());
        verifyPartyDropDoesNotBlockWorld(empty);
    }
}
