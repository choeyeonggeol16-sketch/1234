import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.L1Object;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.monsterbook.*;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.*;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;
import sun.misc.Unsafe;

public final class MonsterBookFailureAudit {
    static final int OWNER=72001, CRITERIA=7, ACHIEVEMENT=20;
    static int checks;
    static final Unsafe U;
    static {
        try { U=(Unsafe)field(Unsafe.class,"theUnsafe").get(null); }
        catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    static Field field(Class<?> c,String n)throws Exception{
        var f=c.getDeclaredField(n);f.setAccessible(true);return f;
    }
    static Method method(Class<?> c,String name,Class<?>...types)throws Exception{
        var m=c.getDeclaredMethod(name,types);m.setAccessible(true);return m;
    }
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);checks++;}
    static void sql(Connection con,String sql)throws SQLException{
        try(var stmt=con.createStatement()){stmt.executeUpdate(sql);}
    }
    static int value(Connection con,String sql)throws SQLException{
        try(var stmt=con.createStatement();var r=stmt.executeQuery(sql)){if(!r.next())throw new SQLException("Missing fixture row");return r.getInt(1);}
    }
    static void failure(Runnable run,String msg){
        boolean rejected=false;try{run.run();}catch(RuntimeException e){rejected=true;}
        check(rejected,msg);
    }
    static void call(Method m,Object owner,Object...args)throws SQLException{
        try{m.invoke(owner,args);}
        catch(InvocationTargetException e){
            if(e.getCause() instanceof SQLException sql)throw sql;
            if(e.getCause() instanceof RuntimeException runtime)throw runtime;
            throw new IllegalStateException(e.getCause());
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    static class AuditPc extends L1PcInstance {
        AuditInventory inventory;
        int expGranted;
        @Override public CUserInventory getInventory(){return inventory;}
        @Override public int getLevel(){return 1;}
        @Override public void addExp(int n){expGranted+=n;}
        @Override public CUserSocket getNetConnection(){return null;}
        @Override public String getName(){return "fixture";}
    }
    static class AuditInventory extends CUserInventory {
        int calls;
        AuditInventory(L1PcInstance pc){super(pc);}
        @Override public L1ItemInstance CreateOrAddItem(int id,int count){
            calls++;throw new AssertionError("Legacy direct grant reached");
        }
    }
    static AuditPc pc(int id)throws Exception{
        var pc=(AuditPc)U.allocateInstance(AuditPc.class);
        field(L1Object.class,"_id").setInt(pc,id);
        pc.inventory=(AuditInventory)U.allocateInstance(AuditInventory.class);
        pc.SetMonsterBook(book(id));
        return pc;
    }
    static UserMonsterBook book(int id){
        var book=UserMonsterBook.newInstance();book.set_object_id(id);
        var progress=UserCard.newInstance();
        progress.set_progress(CriteriaProgress.newInstance(CRITERIA));
        progress.get_progress().set_quantity(12);
        progress.set_current_ahcievement_level(1);
        book.add_progresses(progress);
        book.add_achievements(CompletedAchievement.newInstance(ACHIEVEMENT));
        return book;
    }
    static void claim(CUserSocket socket){
        byte[] body={(byte)8,(byte)ACHIEVEMENT};
        CS_COMPLETED_ACHIEVEMENT_REWARD_REQ.handleRequest(socket,new ProtoReader(body,0,body.length));
    }
    static void installDefinitions()throws Exception{
        var defs=new HashMap<>(MonsterBookPersistenceRegression.generation(10));
        defs.put("tb_mbook_reward_info",List.of(Map.of("reward_grade",2,"reward_exp",100)));
        defs.put("tb_mbook_reward_items",List.of(Map.of("reward_grade",2,"reward_item_id",40001,"reward_amount",5)));
        MonsterBookPersistenceRegression.definitions=defs;
        field(DatabaseFactory.class,"DATABASE_POOL").set(null,new MonsterBookPersistenceRegression.FakePool());
        MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=true;
        MonsterBookManager.BQS_WQ_WIDTH=3;MonsterBookManager.BQS_WQ_HEIGHT=1;
        MonsterBookManager.BQS_UPDATE_STDHOUR=9;
        MonsterBookScript.reload();MonsterBookRewardDB.reload();WeeklyMonsterBookDeckDB.reload();
    }
    static void ordinaryAdmission()throws Exception{
        Config.STANDBY_SERVER=true; // no EXP preimage; exercise real session admission refusal
        var socket=(CUserSocket)U.allocateInstance(CUserSocket.class);
        var pc=pc(OWNER);field(CUserSocket.class,"_activeChar").set(socket,pc);
        var book=pc.GetMonsterBook();
        claim(socket);claim(socket);
        check(pc.inventory.calls==0&&pc.expGranted==0,"old direct grant never executed on refusal");
        check(!book.get_achievement(ACHIEVEMENT).get_get_reward()
                &&book.get_progress(CRITERIA).get_current_ahcievement_level()==1,
                "failed admission leaves claim and stage untouched");
        var pending=method(UserMonsterBook.class,"HasPendingReward");
        check(!(Boolean)pending.invoke(book),"reservation canceled after refusal");
        var begin=method(UserMonsterBook.class,"BeginReward",L1PcInstance.class,MonsterBookCard.class,int.class);
        var cancel=method(UserMonsterBook.class,"CancelReward",int.class);
        var complete=method(UserMonsterBook.class,"CompleteReward",L1PcInstance.class,int.class,int.class,int.class);
        var card=MonsterBookScript.getInstance().GetCard(CRITERIA);
        check(CacheD.getInstance().flushDbOwner(OWNER,15000),"prior refusal drained");
        final int writesBeforeReserve=MonsterBookPersistenceRegression.attempts.get();
        check(begin.invoke(book,pc,card,ACHIEVEMENT)==null,"valid live claim reserves");
        check(begin.invoke(book,pc,card,ACHIEVEMENT)!=null,"competing request cannot reserve");
        failure(book::resetProgress,"GM reset cannot invalidate in-flight ordinary reward");
        check(CacheD.getInstance().flushDbOwner(OWNER,15000),"reservation alone has no queued SQL");
        check(MonsterBookPersistenceRegression.attempts.get()==writesBeforeReserve,
                "reward reservation must not enqueue its own blocking snapshot");
        UserMonsterBookDB.UpdateMonsterBookToDB(book,false);
        check(CacheD.getInstance().flushDbOwner(OWNER,15000),"no stale pending save");
        check(MonsterBookPersistenceRegression.attempts.get()==writesBeforeReserve,
                "pending reward still fences asynchronous snapshots");
        call(cancel,book,ACHIEVEMENT);
        check(begin.invoke(book,pc,card,ACHIEVEMENT)==null,"confirmed rollback permits retry");
        call(complete,book,pc,CRITERIA,ACHIEVEMENT,1);
        check(book.get_achievement(ACHIEVEMENT).get_get_reward()&&book.get_progress(CRITERIA).get_current_ahcievement_level()==2
                &&!(Boolean)pending.invoke(book),"committed replay advances one stage");
        check(begin.invoke(book,pc,card,ACHIEVEMENT)!=null,"duplicate claim rejected after replay");
        check(CacheD.getInstance().flushDbOwner(OWNER,15000),"mock preimage drained");
        Config.STANDBY_SERVER=false;
        System.out.println("PASS ordinary packet admission refusal, pending snapshot fence, rollback/retry and owner publication");
    }

    static void verifyOrdinarySql(Connection admin)throws Exception{
        var apply=method(UserMonsterBookDB.class,"ApplyOrdinaryReward",Connection.class,int.class,int.class,int.class,int.class,byte[].class);
        final byte[] claimPreimage=book(OWNER).save();
        var exp=method(MonsterBookRewardDB.class,"ApplyExperience",Connection.class,int.class,int.class,int.class,int.class);
        try(var ps=admin.prepareStatement("INSERT INTO tb_mbook_characterinfo VALUES (?,?)")){
            ps.setInt(1,OWNER);ps.setBytes(2,book(OWNER).save());ps.executeUpdate();
        }
        sql(admin,"INSERT INTO characters VALUES ("+OWNER+",1,100)");
        CTransaction.Mutation[] operations={
            con->CTransaction.requireTransactionalTables(con,"tb_mbook_characterinfo","characters","character_items"),
            con->call(exp,null,con,OWNER,1,100,200),
            con->call(apply,null,con,OWNER,CRITERIA,ACHIEVEMENT,1,claimPreimage),
            con->sql(con,"INSERT INTO character_items VALUES (1,"+OWNER+",40001,5)")
        };
        sql(admin,"CREATE TRIGGER reject_item BEFORE INSERT ON character_items FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture item failure'");
        try{
            boolean rejected=false;try{CTransaction.persistEconomy(UUID.randomUUID().toString(),OWNER,1,operations);}catch(SQLException e){rejected=true;}
            check(rejected,"actual SQL item insert failed");
            check(value(admin,"SELECT Exp FROM characters")==100&&value(admin,"SELECT COUNT(*) FROM character_items")==0,
                    "EXP and item changes rolled back");
            var before=UserMonsterBookDB.readSnapshot(OWNER);
            check(!before.get_achievement(ACHIEVEMENT).get_get_reward()&&before.get_progress(CRITERIA).get_current_ahcievement_level()==1,
                    "claim state rolled back with item failure");
        }finally{sql(admin,"DROP TRIGGER reject_item");}
        CTransaction.persistEconomy(UUID.randomUUID().toString(),OWNER,1,operations);
        var after=UserMonsterBookDB.readSnapshot(OWNER);
        check(value(admin,"SELECT Exp FROM characters")==200&&value(admin,"SELECT SUM(count) FROM character_items")==5
                &&after.get_achievement(ACHIEVEMENT).get_get_reward()
                &&after.get_progress(CRITERIA).get_current_ahcievement_level()==2,"real InnoDB commits EXP, item and claim together");
        boolean duplicate=false;
        try{CTransaction.persistEconomy(UUID.randomUUID().toString(),OWNER,1,new CTransaction.Mutation[]{
            con->sql(con,"UPDATE characters SET Exp=Exp+100"),
            con->call(apply,null,con,OWNER,CRITERIA,ACHIEVEMENT,1,claimPreimage),
            con->sql(con,"UPDATE character_items SET count=count+5")
        });}catch(SQLException e){duplicate=true;}
        check(duplicate&&value(admin,"SELECT Exp FROM characters")==200&&value(admin,"SELECT SUM(count) FROM character_items")==5,
                "duplicate durable claim rolls back other writes");
        // No previously persisted completion (or even row) is required for
        // a first claim, but creation must roll back with the whole receipt.
        final int freshId=OWNER+1;
        var fresh=UserMonsterBook.newInstance();fresh.set_object_id(freshId);
        var first=UserCard.newInstance();first.set_current_ahcievement_level(0);
        first.set_progress(CriteriaProgress.newInstance(CRITERIA));first.get_progress().set_quantity(10);
        fresh.add_progresses(first);
        fresh.add_achievements(CompletedAchievement.newInstance(ACHIEVEMENT-1));
        final byte[] firstPreimage=fresh.save();
        final CTransaction.Mutation firstClaim=con->call(apply,null,con,freshId,CRITERIA,ACHIEVEMENT-1,0,firstPreimage);
        boolean firstRejected=false;
        try{CTransaction.persistEconomy(UUID.randomUUID().toString(),freshId,1,
                new CTransaction.Mutation[]{firstClaim,con->{throw new SQLException("first claim rollback");}});}
        catch(SQLException expected){firstRejected=true;}
        check(firstRejected&&value(admin,"SELECT COUNT(*) FROM tb_mbook_characterinfo WHERE character_id="+freshId)==0,
                "first claim materialization rolls back atomically");
        CTransaction.persistEconomy(UUID.randomUUID().toString(),freshId,1,new CTransaction.Mutation[]{firstClaim});
        var firstSaved=UserMonsterBookDB.readSnapshot(freshId);
        check(firstSaved.get_progress(CRITERIA).get_current_ahcievement_level()==1
                &&firstSaved.get_achievement(ACHIEVEMENT-1).get_get_reward(),"first claim creates and advances missing row");
        boolean firstDuplicate=false;
        try{CTransaction.persistEconomy(UUID.randomUUID().toString(),freshId,1,new CTransaction.Mutation[]{firstClaim});}
        catch(SQLException expected){firstDuplicate=true;}
        check(firstDuplicate,"stale first-claim preimage cannot overwrite durable reward");
        System.out.println("PASS real InnoDB ordinary reward atomic rollback, successful commit, duplicate rejection and first-row materialization");
    }
    static void verifyWeeklySql(Connection admin)throws Exception{
        sql(admin,"INSERT INTO tb_mbook_wq_startup VALUES (1,'2026-01-01 09:00:00')");
        sql(admin,"INSERT INTO tb_mbook_wq_decks VALUES (0,7,8,9)");
        var cal=Calendar.getInstance();cal.setTimeInMillis(1000);
        MonsterBookManager.BQS_UPDATE_CALENDAR=cal;
        WeeklyMonsterBookDeckDB.reload();
        var db=WeeklyMonsterBookDeckDB.getInstance();var old=db.getDecks();
        var oldDate="2026-01-01 09:00:00";
        check(value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_startup WHERE update_info='"+oldDate+"'")==1,"initial date");
        // The first UPDATE is an INSERT ... ON DUPLICATE KEY UPDATE; use the
        // INSERT trigger so both creation and existing-row upsert fail.
        sql(admin,"CREATE TRIGGER reject_deck BEFORE INSERT ON tb_mbook_wq_decks FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture deck failure'");
        try{
            failure(MonsterBookManager::updateBqsUpdateCalendar,"deck SQL failure propagated");
            check(MonsterBookManager.BQS_UPDATE_CALENDAR==cal&&db.getDecks()==old,
                    "failed deck write retains memory generation");
            check(value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_startup WHERE update_info='"+oldDate+"'")==1
                    &&value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_decks WHERE col1=7 AND col2=8 AND col3=9")==1,
                    "date and deck writes rolled back together");
        }finally{sql(admin,"DROP TRIGGER reject_deck");}
        sql(admin,"CREATE TRIGGER reject_date BEFORE INSERT ON tb_mbook_wq_startup FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture date failure'");
        try{
            failure(MonsterBookManager::updateBqsUpdateCalendar,"date SQL failure propagated");
            check(MonsterBookManager.BQS_UPDATE_CALENDAR==cal&&db.getDecks()==old,"failed date retains memory");
            check(value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_startup WHERE update_info='"+oldDate+"'")==1
                    &&value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_decks WHERE col1=7 AND col2=8 AND col3=9")==1,
                    "failed date cannot commit decks");
            var timer=WeeklyMonsterBookTimer.getInstance();
            field(WeeklyMonsterBookTimer.class,"_isrun").setBoolean(timer,true);
            field(WeeklyMonsterBookTimer.class,"_pendingUpdate").setBoolean(timer,true);
            field(WeeklyMonsterBookTimer.class,"_updateQueued").setBoolean(timer,true);
            var cls=Arrays.stream(WeeklyMonsterBookTimer.class.getDeclaredClasses())
                .filter(c->c.getSimpleName().equals("WeekQuestConsumer")).findFirst().orElseThrow();
            var ctor=cls.getDeclaredConstructor(WeeklyMonsterBookTimer.class);ctor.setAccessible(true);
            ((Runnable)ctor.newInstance(timer)).run();
            check(field(WeeklyMonsterBookTimer.class,"_pendingUpdate").getBoolean(timer)
                    &&!field(WeeklyMonsterBookTimer.class,"_updateQueued").getBoolean(timer)
                    &&MonsterBookManager.BQS_IS_ONUPDATE_BOOKS,"failed timer retains retry without disabling old generation");
        }finally{sql(admin,"DROP TRIGGER reject_date");}
        var candidate=field(MonsterBookManager.class,"pendingDecks").get(null);
        MonsterBookManager.updateBqsUpdateCalendar();
        check(MonsterBookManager.BQS_UPDATE_CALENDAR!=cal&&db.getDecks()==candidate,
                "successful retry publishes original candidate only after COMMIT");
        check(value(admin,"SELECT COUNT(*) FROM tb_mbook_wq_startup WHERE update_info='"+oldDate+"'")==0,
                "new startup date committed");
        var generation=WeeklyMonsterBookDeckDB.GetWeekGeneration();
        check(generation.decks()==db.getDecks()&&generation.version()==MonsterBookManager.BQS_UPDATE_CALENDAR.getTimeInMillis(),
                "date and deck read as one generation");
        check(field(MonsterBookManager.class,"pendingDecks").get(null)==null,"candidate retired after commit");
        check(old.get(0).get_cards().size()==3,"prior deck generation remains intact");
        System.out.println("PASS real InnoDB weekly date/deck rollback, timer retry and committed publication");
    }

    static void realSql(String url)throws Exception{
        try(Connection admin=DriverManager.getConnection(url,"root","rkern_fixture");
            HikariDataSource pool=new HikariDataSource(){
                @Override public Connection getConnection()throws SQLException{return DriverManager.getConnection(url,"root","rkern_fixture");}
            }){
            sql(admin,"CREATE TABLE tb_mbook_characterinfo (character_id INT PRIMARY KEY, character_data LONGBLOB NOT NULL) ENGINE=InnoDB");
            sql(admin,"CREATE TABLE characters (objid INT PRIMARY KEY, level INT NOT NULL, Exp INT NOT NULL) ENGINE=InnoDB");
            sql(admin,"CREATE TABLE character_items (id INT PRIMARY KEY,char_id INT,item_id INT,count INT) ENGINE=InnoDB");
            sql(admin,"CREATE TABLE tb_mbook_wq_startup (id INT PRIMARY KEY,update_info DATETIME NOT NULL) ENGINE=InnoDB");
            sql(admin,"CREATE TABLE tb_mbook_wq_decks (difficulty INT PRIMARY KEY,col1 INT,col2 INT,col3 INT) ENGINE=InnoDB");
            field(DatabaseFactory.class,"DATABASE_POOL").set(null,pool);
            verifyOrdinarySql(admin);
            verifyWeeklySql(admin);
        }
    }
    public static void main(String[] args){
        try{
            System.setProperty("l1j.jdbc.trace","false");
            installDefinitions();ordinaryAdmission();
            realSql(args[0]);
            System.out.println("PASS all six original failure symptoms guarded; assertions="+checks);
            System.exit(0);
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
