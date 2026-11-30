import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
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
import sun.misc.Unsafe;

/** Negative-path audit of the actual production entry points. A reproduced
 * defect is explicitly reported as a defect, not as a successful behavior. */
public final class MonsterBookFailureAudit {
    static final int OWNER=72001, CRITERIA=7, ACHIEVEMENT=20;
    static int defects;
    static final Unsafe U;
    static {
        try { U=(Unsafe)field(Unsafe.class,"theUnsafe").get(null); }
        catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    static Field field(Class<?> c,String n)throws Exception{
        var f=c.getDeclaredField(n);f.setAccessible(true);return f;
    }
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
    static void finding(boolean broken,String m){
        if(broken){defects++;System.out.println("REPRODUCED DEFECT: "+m);}
        else System.out.println("NOT REPRODUCED: "+m);
    }
    static class AuditPc extends L1PcInstance{
        AuditInventory inventory;
        int expGranted;
        @Override public CUserInventory getInventory(){return inventory;}
        @Override public int getLevel(){return 1;}
        @Override public void addExp(int n){expGranted+=n;}
        @Override public CUserSocket getNetConnection(){return null;}
        @Override public String getName(){return "fixture";}
    }
    static class AuditInventory extends CUserInventory{
        int calls, grants, mode;
        AuditInventory(L1PcInstance pc){super(pc);}
        @Override public L1ItemInstance CreateOrAddItem(int itemId,int count){
            calls++;
            if(mode==1)throw new IllegalStateException("injected inventory rejection");
            if(mode==2)return null;
            grants+=count;return null;
        }
    }
    static void claim(CUserSocket socket){
        byte[] body={(byte)8,(byte)ACHIEVEMENT};
        CS_COMPLETED_ACHIEVEMENT_REWARD_REQ.handleRequest(socket,new ProtoReader(body,0,body.length));
    }
    static AuditPc pc(int id,int mode)throws Exception{
        var pc=(AuditPc)U.allocateInstance(AuditPc.class);
        field(L1Object.class,"_id").setInt(pc,id);
        pc.inventory=(AuditInventory)U.allocateInstance(AuditInventory.class);
        pc.inventory.mode=mode;
        var book=UserMonsterBook.newInstance();book.set_object_id(id);
        var progress=UserCard.newInstance();
        progress.set_progress(CriteriaProgress.newInstance(CRITERIA));
        progress.get_progress().set_quantity(12);
        progress.set_current_ahcievement_level(1);
        book.add_progresses(progress);book.add_achievements(CompletedAchievement.newInstance(ACHIEVEMENT));
        pc.SetMonsterBook(book);
        return pc;
    }
    static void ordinaryReward()throws Exception{
        var defs=new HashMap<>(MonsterBookPersistenceRegression.generation(10));
        defs.put("tb_mbook_reward_info",List.of(Map.of("reward_grade",2,"reward_exp",100)));
        defs.put("tb_mbook_reward_items",List.of(Map.of("reward_grade",2,"reward_item_id",40001,"reward_amount",5)));
        MonsterBookPersistenceRegression.definitions=defs;
        field(DatabaseFactory.class,"DATABASE_POOL").set(null,new MonsterBookPersistenceRegression.FakePool());
        MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=true;
        MonsterBookScript.reload();MonsterBookRewardDB.reload();
        check(MonsterBookScript.getInstance().GetCard(CRITERIA).getAchievementId()==19,"fixture achievement mapping");
        var socket=(CUserSocket)U.allocateInstance(CUserSocket.class);
        var failed=pc(OWNER,1);
        field(CUserSocket.class,"_activeChar").set(socket,failed);
        claim(socket);
        var book=failed.GetMonsterBook();
        check(failed.inventory.calls==1,"real request reached injected item failure");
        finding(book.get_achievement(ACHIEVEMENT).get_get_reward()&&book.get_progress(CRITERIA).get_current_ahcievement_level()==1
            &&failed.expGranted==100&&failed.inventory.grants==0,"ordinary reward: EXP applied and reward marked claimed although item grant threw");
        claim(socket);
        finding(failed.inventory.calls==1&&book.get_achievement(ACHIEVEMENT).get_get_reward(),
            "ordinary reward: retry blocked after partial grant");
        var refused=pc(OWNER+1,2);
        field(CUserSocket.class,"_activeChar").set(socket,refused);
        claim(socket);
        check(refused.inventory.calls==1,"real request reached null item return");
        check(CacheD.getInstance().flushDbOwner(OWNER+1,15000),"snapshot job finished");
        var persisted=UserMonsterBookDB.readSnapshot(OWNER+1);
        finding(refused.inventory.grants==0&&persisted.get_achievement(ACHIEVEMENT).get_get_reward()
            &&persisted.get_progress(CRITERIA).get_current_ahcievement_level()==2,
            "ordinary reward: null grant treated as success and persisted");
    }

    static final class WeekPool extends HikariDataSource{
        final MonsterBookPersistenceRegression.FakePool fallback=new MonsterBookPersistenceRegression.FakePool();
        volatile boolean failDate,failDecks;
        final AtomicInteger dateWrites=new AtomicInteger(),deckCommits=new AtomicInteger(),deckRollbacks=new AtomicInteger();
        @Override public Connection getConnection(){
            Connection base=fallback.getConnection();
            boolean[] deckConnection={false};
            return MonsterBookPersistenceRegression.proxy(Connection.class,(p,m,a)->{
                if(m.getName().equals("prepareStatement")){
                    String sql=((String)a[0]).toLowerCase(Locale.ROOT);
                    if(sql.startsWith("insert into tb_mbook_wq_startup")||sql.startsWith("insert into tb_mbook_wq_decks")){
                        boolean deck=sql.startsWith("insert into tb_mbook_wq_decks");
                        if(deck)deckConnection[0]=true;
                        return MonsterBookPersistenceRegression.proxy(PreparedStatement.class,(q,x,b)->{
                            if(x.getName().equals("executeUpdate")&&!deck){
                                if(failDate)throw new SQLException("injected weekly date failure");
                                dateWrites.incrementAndGet();return 1;
                            }
                            if(x.getName().equals("executeBatch")&&deck){
                                if(failDecks)throw new SQLException("injected weekly deck failure");
                                return new int[]{1};
                            }
                            return MonsterBookPersistenceRegression.zero(x.getReturnType());
                        });
                    }
                }
                if(deckConnection[0]&&m.getName().equals("commit"))deckCommits.incrementAndGet();
                if(deckConnection[0]&&m.getName().equals("rollback"))deckRollbacks.incrementAndGet();
                try{return m.invoke(base,a);}
                catch(InvocationTargetException e){throw e.getCause();}
            });
        }
    }
    static void weeklyReset()throws Exception{
        MonsterBookPersistenceRegression.definitions=MonsterBookPersistenceRegression.generation(10);
        var pool=new WeekPool();
        field(DatabaseFactory.class,"DATABASE_POOL").set(null,pool);
        MonsterBookManager.BQS_WQ_WIDTH=3;MonsterBookManager.BQS_WQ_HEIGHT=1;
        MonsterBookManager.BQS_UPDATE_STDHOUR=9;
        MonsterBookScript.reload();WeeklyMonsterBookDeckDB.reload();
        var decks=WeeklyMonsterBookDeckDB.getInstance();
        var old=decks.getDecks();var cal=Calendar.getInstance();cal.setTimeInMillis(1000);
        MonsterBookManager.BQS_UPDATE_CALENDAR=cal;
        pool.failDecks=true;
        boolean threw=false;try{MonsterBookManager.updateBqsUpdateCalendar();}catch(RuntimeException e){threw=true;}
        check(pool.deckRollbacks.get()==1,"actual deck batch rollback");
        finding(!threw&&pool.dateWrites.get()==1&&pool.deckCommits.get()==0
            &&MonsterBookManager.BQS_UPDATE_CALENDAR!=cal&&decks.getDecks()!=old,
            "weekly reset: startup date committed, deck batch rolled back, memory still published");
        pool.failDecks=false;pool.failDate=true;
        var previous=decks.getDecks();var previousDate=MonsterBookManager.BQS_UPDATE_CALENDAR;
        threw=false;try{MonsterBookManager.updateBqsUpdateCalendar();}catch(RuntimeException e){threw=true;}
        finding(!threw&&pool.dateWrites.get()==1&&pool.deckCommits.get()==1
            &&decks.getDecks()!=previous&&MonsterBookManager.BQS_UPDATE_CALENDAR!=previousDate,
            "weekly reset: date write failed, deck committed and memory published");
        var timer=WeeklyMonsterBookTimer.getInstance();
        field(WeeklyMonsterBookTimer.class,"_isrun").setBoolean(timer,true);
        field(WeeklyMonsterBookTimer.class,"_pendingUpdate").setBoolean(timer,true);
        field(WeeklyMonsterBookTimer.class,"_updateQueued").setBoolean(timer,true);
        var cls=Arrays.stream(WeeklyMonsterBookTimer.class.getDeclaredClasses())
            .filter(c->c.getSimpleName().equals("WeekQuestConsumer")).findFirst().orElseThrow();
        var ctor=cls.getDeclaredConstructor(WeeklyMonsterBookTimer.class);ctor.setAccessible(true);
        ((Runnable)ctor.newInstance(timer)).run();
        finding(!field(WeeklyMonsterBookTimer.class,"_pendingUpdate").getBoolean(timer)
            &&MonsterBookManager.BQS_IS_ONUPDATE_BOOKS,"weekly reset: timer loses retry request after swallowed SQL failure");
    }
    public static void main(String[] args){
        try{
            System.setProperty("l1j.jdbc.trace","false");Config.STANDBY_SERVER=false;
            ordinaryReward();weeklyReset();
            System.out.println("AUDIT COMPLETE: reproduced defects="+defects+"; no production behavior modified");
            System.exit(0);
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
