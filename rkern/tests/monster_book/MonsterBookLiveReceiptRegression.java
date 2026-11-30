import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.TextMapReader;
import l1j.server.server.Opcodes;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.monsterbook.*;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.*;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.packets.Protocol.MainServer.Proto.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.*;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;
import l1j.server.server.templates.L1EtcItem;

/** Real session, actual packet handlers, production CacheD/inventory replay,
 * real InnoDB on a schema-only copy of Net.sql. No production data. */
public final class MonsterBookLiveReceiptRegression {
    static final int OWNER=CioSyntheticPopulation.actorId(0);
    static final int ITEM=40001, NPC=700001, LEVEL=80, CRITERIA=7;
    static final int FIRST=19, START_EXP=ExpTable.getExpByLevel(LEVEL);
    static final int[] EXP={100000,200000,300000};
    static final int[] AMOUNT={3,5,7};
    final HikariDataSource db;
    final CacheD cache;
    final CIOThreadCallback cio;
    final CioSyntheticPopulation actors=new CioSyntheticPopulation(1);
    CUserSocket session;
    L1PcInstance pc;
    int checks;
    MonsterBookLiveReceiptRegression(HikariDataSource db){
        this.db=db;this.cache=CacheD.getInstance();this.cio=CIOThreadCallback.getInstance();
    }
    static Field field(Class<?> type,String name)throws Exception{
        var f=type.getDeclaredField(name);f.setAccessible(true);return f;
    }
    void check(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
    void sql(String sql)throws SQLException{
        try(var con=db.getConnection();var stmt=con.createStatement()){stmt.executeUpdate(sql);}
    }
    int val(String sql)throws SQLException{
        try(var con=db.getConnection();var stmt=con.createStatement();var r=stmt.executeQuery(sql)){
            if(!r.next())throw new SQLException("Missing fixture row");return r.getInt(1);
        }
    }
    void seed()throws Exception{
        sql("INSERT INTO accounts(id,login,charslot,gamepassword,Shop_open_count) VALUES("+CioSyntheticPopulation.accountId(0)+",'cb_socket0',8,0,0)");
        sql("INSERT INTO characters(objid,char_name,account_name,Clanname,notes,ReturnStat,level,Exp) VALUES("+OWNER+",'cb_socket0','cb_socket0','','',0,"+LEVEL+","+START_EXP+")");
        sql("INSERT INTO etcitem(item_id,name,name_id,item_type,use_type,material) VALUES("+ITEM+",'Fixture token','fixture_token','questitem','none','none')");
        var def=new L1EtcItem();
        def.setItemId(ITEM);def.setName("Fixture token");def.setNameId("fixture_token");
        def.setType2(0);def.setType(0);def.setBless(1);def.set_stackable(true);
        CObjectDB.LoadItem().getAllTemplates().put(ITEM,def);
        for(int i=0;i<3;i++){
            sql("INSERT INTO tb_mbook_information(criteria_id,npc_id,npc_name,book_step_first,book_step_second,book_step_third,week_difficulty,week_completed_count,tel_x,tel_y,tel_mapId,tel_need_item_id,tel_need_item_amount) VALUES("
                +(CRITERIA+i)+","+(NPC+i)+",'Fixture monster',2,4,6,0,2,0,0,0,0,0)");
            sql("INSERT INTO tb_mbook_reward_info(reward_grade,reward_exp) VALUES("+(i+1)+","+EXP[i]+")");
            sql("INSERT INTO tb_mbook_reward_items(reward_grade,reward_item_id,reward_amount) VALUES("+(i+1)+","+ITEM+","+AMOUNT[i]+")");
        }
        MonsterBookManager.BQS_WQ_WIDTH=3;MonsterBookManager.BQS_WQ_HEIGHT=1;
        MonsterBookManager.BQS_WQ_MINLEVEL=1;MonsterBookManager.BQS_WQ_STD_EXP=100000;
        MonsterBookManager.BQS_UPDATE_STDHOUR=9;MonsterBookManager.BQS_UPDATE_HOURS=24;
        MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=true;
        MonsterBookScript.reload();MonsterBookRewardDB.reload();
        CTransaction.verifySchema();
        check(cache.flushAll(10000),"CacheD schema ready");
    }
    void on(Runnable action)throws Exception{
        CompletableFuture<Void> f=new CompletableFuture<>();
        cio.completeOnShard(session.affinityShard(),action,e->{if(e==null)f.complete(null);else f.completeExceptionally(e);});
        f.get(10,TimeUnit.SECONDS);
    }
    void drain()throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        do{
            check(cache.flushAll(5000),"CacheD owner work drains");
            on(()->{});
            if(!pc.isItemTransferBusy()){
                on(()->pc.GetMonsterBook().MergeMonsterBook(pc));
                check(cache.flushAll(5000),"deferred book/character snapshot drains");
                on(()->{});
                if(!pc.isItemTransferBusy())return;
            }
            Thread.sleep(10);
        }while(System.nanoTime()-until<0);
        throw new AssertionError("receipt owner gate remains busy");
    }
    void request(int id){
        byte[] payload={(byte)8,(byte)id};
        CS_COMPLETED_ACHIEVEMENT_REWARD_REQ.handleRequest(session,new ProtoReader(payload,0,payload.length));
    }
    void claim(int id)throws Exception{on(()->request(id));drain();}
    void kills(int count)throws Exception{
        on(()->{for(int i=0;i<count;i++)pc.GetMonsterBook().IncrementMonsterCardKillCount(pc,NPC);});
        drain();
    }
    int durableItem()throws SQLException{
        return val("SELECT COALESCE(SUM(count),0) FROM character_items WHERE char_id="+OWNER+" AND item_id="+ITEM);
    }
    void state(int stage,int qty,int items,int exp,boolean claimed,int achievement)throws Exception{
        final var live=pc.GetMonsterBook();
        final var saved=UserMonsterBookDB.readSnapshot(OWNER);
        check(live.get_progress(CRITERIA).get_current_ahcievement_level()==stage,"live stage expected "+stage);
        check(saved.get_progress(CRITERIA).get_current_ahcievement_level()==stage,"durable stage expected "+stage);
        check(live.get_progress(CRITERIA).getCurrentQuantity()==qty&&saved.get_progress(CRITERIA).getCurrentQuantity()==qty,"cumulative kill quantity");
        check(live.get_achievement(achievement).get_get_reward()==claimed&&saved.get_achievement(achievement).get_get_reward()==claimed,"claim bit expected "+claimed);
        check(pc.getInventory().GetItemAmount(ITEM)==items&&durableItem()==items,"item amount expected "+items+" live="+pc.getInventory().GetItemAmount(ITEM)+" sql="+durableItem());
        check(pc.getExp()==exp&&val("SELECT Exp FROM characters WHERE objid="+OWNER)==exp,"experience expected "+exp+" live="+pc.getExp());
        check(!pc.isItemTransferBusy()&&session.ownsReadyGameSession(),"owner remains usable");
    }
    void run()throws Exception{
        seed();
        var address=new InetSocketAddress("127.0.0.1",0);
        var config=new CIOConfig(address);
        config.packetExecutorShardCount=2;config.usePreLoginTimeout=false;
        CIOConfig.NETWORK_CLIENT_PERMISSION=8;
        int shards=cio.bindNetworkIngress(config);
        var buffers=new CIOBufferPool(16,32,16,16,shards);
        try(var server=new CIOServer(address,8,shards,8,buffers,cio,config)){
            try(var wire=new Socket()){
                wire.connect(server.localAddress(),4000);wire.setSoTimeout(4000);
                var input=new DataInputStream(wire.getInputStream());
                int length=input.readUnsignedByte()|input.readUnsignedByte()<<8;
                check(length==Opcodes.S_KEYBYTES.length+2&&Arrays.equals(input.readNBytes(length-2),Opcodes.S_KEYBYTES),"real TCP handshake");
                synchronized(server){
                    session=((Set<?>)field(CIOServer.class,"sockets").get(server)).stream()
                            .map(CUserSocket.class::cast).filter(CUserSocket::isConnected).findFirst().orElseThrow();
                }
                on(()->{
                    pc=actors.bind(session,0);
                    pc.setGm(true);pc.setLevel(LEVEL);pc.setExp(START_EXP);
                    pc.setMap(new L1V1Map(1,new byte[8][8],32,32,false, true, true, true, true, true, true, true, true, true, true, false));
                    pc.setX(34);pc.setY(34);pc.setMaxHp(100);pc.setCurrentHp(100);
                    var b=UserMonsterBook.newInstance();b.set_object_id(OWNER);pc.SetMonsterBook(b);
                });
                actors.assertReady(server);
                System.out.println("LIVE fixture ready; begin normal reward");
                int expectedExp=START_EXP;
                kills(2);
                state(0,2,0,expectedExp,false,FIRST);
                // A failed item insert must undo book and EXP SQL, not activate buff.
                sql("CREATE TRIGGER reject_mbook_item BEFORE INSERT ON character_items FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='live item failure'");
                try{
                    claim(FIRST);state(0,2,0,expectedExp,false,FIRST);
                    check(!pc.hasSkillEffect(L1SkillId.천하장사버프),"no first-stage buff on rollback");
                }finally{sql("DROP TRIGGER reject_mbook_item");}
                // Unknown reward template refuses a real inventory grant before commit.
                sql("UPDATE tb_mbook_reward_items SET reward_item_id=987654321 WHERE reward_grade=1");
                MonsterBookRewardDB.reload();
                claim(FIRST);state(0,2,0,expectedExp,false,FIRST);
                sql("UPDATE tb_mbook_reward_items SET reward_item_id="+ITEM+" WHERE reward_grade=1");
                MonsterBookRewardDB.reload();
                // Both requests enter on the same owner, while SQL is pending.
                on(()->{request(FIRST);request(FIRST);});drain();
                expectedExp+=(int)(EXP[0]*ExpTable.getPenaltyRate(LEVEL));
                state(1,2,3,expectedExp,true,FIRST);
                check(pc.hasSkillEffect(L1SkillId.천하장사버프)&&pc.getDessertId()==L1SkillId.천하장사버프,"first-stage buff active");
                int left=pc.getSkillEffectTimeSec(L1SkillId.천하장사버프);
                check(left>=21590&&left<=21600,"six-hour first-stage buff "+left);
                claim(FIRST);state(1,2,3,expectedExp,true,FIRST);
                System.out.println("PASS real session ordinary reward stage 1: rollback, bad template, duplicate request, 6h buff");
                final byte[] stageOneSnapshot=UserMonsterBookDB.readSnapshot(OWNER).save();
                kills(2);
                state(1,4,3,expectedExp,false,FIRST+1);
                sql("CREATE TRIGGER reject_mbook_stack BEFORE UPDATE ON character_items FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='live stack failure'");
                try{claim(FIRST+1);state(1,4,3,expectedExp,false,FIRST+1);}
                finally{sql("DROP TRIGGER reject_mbook_stack");}
                // Model a completion whose asynchronous snapshot was not yet
                // admitted: the live owner has completed stage two, SQL has
                // only the stage-one snapshot. The reward receipt must include
                // that completion without a separate self-blocking DB job.
                try(var con=db.getConnection();var ps=con.prepareStatement(
                        "UPDATE tb_mbook_characterinfo SET character_data=? WHERE character_id=?")){
                    ps.setBytes(1,stageOneSnapshot);ps.setInt(2,OWNER);
                    check(ps.executeUpdate()==1,"install older durable completion fixture");
                }
                check(UserMonsterBookDB.readSnapshot(OWNER).get_achievement(FIRST+1)==null,
                        "second completion exists only in live owner");
                claim(FIRST+1);
                expectedExp+=(int)(EXP[1]*ExpTable.getPenaltyRate(LEVEL));
                state(2,4,8,expectedExp,true,FIRST+1);
                kills(2);state(2,6,8,expectedExp,false,FIRST+2);
                claim(FIRST+2);
                expectedExp+=(int)(EXP[2]*ExpTable.getPenaltyRate(LEVEL));
                state(3,6,15,expectedExp,true,FIRST+2);
                claim(FIRST+2);state(3,6,15,expectedExp,true,FIRST+2);
                kills(2);state(3,6,15,expectedExp,true,FIRST+2);
                System.out.println("PASS real session ordinary stages 2/3, stack rollback, unsaved completion, cumulative progression, penalty and duplicate rejection");
                // Retire and reload the actual durable book while keeping the
                // synthetic transport actor. This tests book persistence, not full login.
                on(()->UserMonsterBookDB.out(pc));
                check(cache.flushDbOwner(OWNER,10000),"logout book save drains");
                check(pc.GetMonsterBook()==null,"book detached");
                var restored=UserMonsterBookDB.readSnapshot(OWNER);
                on(()->pc.SetMonsterBook(restored));
                state(3,6,15,expectedExp,true,FIRST+2);
                System.out.println("PASS real InnoDB book detach/reload after claims");
            }
            server.close();CSessionLifecycle.stopAccepting();
            check(CSessionLifecycle.awaitDrained(5,TimeUnit.SECONDS),"session drain");
            check(cache.flushAll(10000),"CacheD drain");
            actors.assertDrained(server);
        }finally{
            CSessionLifecycle.stopAccepting();
            boolean drained=cache.drainBeforeOwnerShutdown(5000);
            cio.shutdown();
            check(cio.awaitTermination(5,TimeUnit.SECONDS)&&drained&&cache.shutdown(5000),"worker shutdown");
        }
        System.out.println("PASS live receipt audit; assertions="+checks);
    }
    public static void main(String[] args){
        try{
            System.setProperty("l1j.jdbc.trace","false");
            Config.CACHE_MAP_FILES=false;Config.TIME_ZONE="UTC";Config.MAX_ONLINE_USERS=8;Config.STANDBY_SERVER=false;
            Files.createDirectories(Path.of("config"));
            Files.writeString(Path.of("config/Network.ini"),"DisruptorShardCount=2\nNetworkClientPermission=8\nNetworkAddress2Account=8\nMaxPacketsPerCompletion=32\nPacketLimitPerSec=10000\nDropPackets=false\nUsePreLoginTimeout=false\n");
            Files.writeString(Path.of("etc-templates.txt"),ITEM+"\n");Files.writeString(Path.of("equip-templates.txt"),"");
            System.setProperty("rkern.etc.base",Path.of("etc-templates.txt").toAbsolutePath().toString());
            System.setProperty("rkern.equipment.base",Path.of("equip-templates.txt").toAbsolutePath().toString());
            Arrays.fill((int[][])field(TextMapReader.class,"MAP_INFO").get(null),null);
            var config=new HikariConfig();config.setJdbcUrl(args[0]);config.setUsername("root");config.setPassword("rkern_fixture");
            config.setMaximumPoolSize(8);config.setMinimumIdle(1);
            try(var db=new HikariDataSource(config)){
                field(DatabaseFactory.class,"DATABASE_POOL").set(null,db);
                new MonsterBookLiveReceiptRegression(db).run();
            }
            System.exit(0);
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
