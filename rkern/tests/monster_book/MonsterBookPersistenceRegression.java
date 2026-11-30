import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Object;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.*;
import l1j.server.server.storage.CacheD;
import sun.misc.Unsafe;

public final class MonsterBookPersistenceRegression {
    static final int OWNER=70001, NPC=70002;
    static final AtomicInteger checks=new AtomicInteger(), attempts=new AtomicInteger(), failWrites=new AtomicInteger();
    static final ConcurrentHashMap<Integer,byte[]> durable=new ConcurrentHashMap<>();
    static volatile Map<String,List<Map<String,Object>>> definitions=Map.of();
    static volatile String failRead="";
    static Field field(Class<?> cls,String n)throws Exception{
        var f=cls.getDeclaredField(n);f.setAccessible(true);return f;
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks.incrementAndGet();}
    static Object zero(Class<?> c){
        if(c==boolean.class)return false;if(c==int.class)return 0;if(c==long.class)return 0L;
        if(c==short.class)return (short)0;if(c==byte.class)return (byte)0;if(c==double.class)return 0d;
        if(c==float.class)return 0f;if(c==char.class)return (char)0;return null;
    }
    @SuppressWarnings("unchecked") static <T>T proxy(Class<T> c,InvocationHandler h){
        return (T)Proxy.newProxyInstance(c.getClassLoader(),new Class<?>[]{c},h);
    }
    static Map<String,Object> card(int id,int count){
        return Map.of("criteria_id",id,"npc_id",NPC,"npc_name","NPC","book_step_first",count,
            "book_step_second",count+2,"book_step_third",count+4,"week_difficulty",0,"week_completed_count",3);
    }
    static Map<String,List<Map<String,Object>>> generation(int n){
        return Map.of("tb_mbook_information",List.of(card(7,n),card(8,n+1),card(9,n+2)),
            "tb_mbook_reward_info",List.of(Map.of("reward_grade",1,"reward_exp",n)),
            "tb_mbook_reward_items",List.of(),
            "tb_mbook_wq_information",List.of(Map.of("start_level",1,"completion_rate",n)),
            "tb_mbook_wq_reward_info",List.of(Map.of("reward_grade",1,"reward_exp_percent",n,"reward_need_item_id",0)),
            "tb_mbook_wq_reward_items",List.of(),
            "tb_mbook_wq_decks",List.of(Map.of("difficulty",0,"col1",7,"col2",8,"col3",9)));
    }
    static ResultSet rows(List<Map<String,Object>> list){
        int[] pos={-1};
        return proxy(ResultSet.class,(p,m,a)->{
            String n=m.getName();
            if(n.equals("next"))return ++pos[0]<list.size();
            if(n.equals("getMetaData"))return proxy(ResultSetMetaData.class,(q,x,b)->switch(x.getName()){
                case "getColumnCount"->1;case "getColumnLabel","getColumnName"->"class_id";default->zero(x.getReturnType());
            });
            if(n.startsWith("get")&&a!=null&&a.length>0&&pos[0]>=0&&pos[0]<list.size()){
                var val=list.get(pos[0]).get(String.valueOf(a[0]));
                if(val==null)return zero(m.getReturnType());
                if(val instanceof Number v)return switch(n){case "getInt"->v.intValue();case "getLong"->v.longValue();case "getShort"->v.shortValue();case "getByte"->v.byteValue();case "getDouble"->v.doubleValue();default->val;};
                return val;
            }
            return zero(m.getReturnType());
        });
    }
    static final class FakePool extends HikariDataSource{
        @Override public Connection getConnection(){
            final var defs=definitions;final String reject=failRead;
            final Map<Integer,byte[]> staged=new HashMap<>();
            return proxy(Connection.class,(p,m,a)->{
                String name=m.getName();
                if(name.equals("commit")){durable.putAll(staged);staged.clear();return null;}
                if(name.equals("rollback")){staged.clear();return null;}
                if(!name.equals("prepareStatement"))return zero(m.getReturnType());
                String sql=((String)a[0]).toLowerCase(Locale.ROOT);
                Map<Integer,Object> params=new HashMap<>();
                return proxy(PreparedStatement.class,(q,x,b)->{
                    String op=x.getName();
                    if(op.startsWith("set")&&b!=null&&b.length>=2&&b[0] instanceof Integer){
                        params.put((Integer)b[0],b[1]);return null;
                    }
                    if(op.equals("executeQuery")){
                        if(sql.contains("from tb_mbook_characterinfo")){
                            int id=(Integer)params.get(1);
                            byte[] blob=staged.getOrDefault(id,durable.get(id));
                            return rows(blob==null?List.of():List.of(Map.of("1",blob,"character_data",blob)));
                        }
                        for(String table:defs.keySet()){
                            if(sql.matches("(?s).*\\bfrom\\s+"+table+"\\b.*")){
                                if(reject.equals(table))throw new SQLException("injected read failure "+table);
                                return rows(defs.get(table));
                            }
                        }
                        return rows(List.of());
                    }
                    if(op.equals("executeUpdate")){
                        if(sql.startsWith("insert into tb_mbook_characterinfo")){
                            int id=(Integer)params.get(1);
                            if(!staged.containsKey(id)&&!durable.containsKey(id))staged.put(id,((byte[])params.get(2)).clone());
                            return 1;
                        }
                        if(sql.startsWith("update tb_mbook_characterinfo")){
                            attempts.incrementAndGet();
                            if(failWrites.getAndUpdate(n->Math.max(0,n-1))>0)throw new SQLException("injected update failure");
                            staged.put((Integer)params.get(2),((byte[])params.get(1)).clone());return 1;
                        }
                        return 1;
                    }
                    return zero(x.getReturnType());
                });
            });
        }
    }
    static void reject(Runnable task,String msg){
        boolean failed=false;try{task.run();}catch(IllegalStateException expected){failed=true;}
        check(failed,msg);
    }
    static UserMonsterBook snapshot(long version,eMonsterBookV2DeckState state,int quantity){
        var book=UserMonsterBook.newInstance();book.set_object_id(OWNER);book.set_decks_version(version);
        var progress=UserCard.newInstance();var p=CriteriaProgress.newInstance(7);p.set_quantity(quantity);
        progress.set_progress(p);progress.set_current_ahcievement_level(0);book.add_progresses(progress);
        var deck=MonsterBookV2Info.DeckT.newInstance();deck.set_index(0);deck.set_state(state);
        var card=MonsterBookV2Info.DeckT.CardT.newInstance();card.set_index(0);card.set_criteria_id(7);
        card.set_achievement_id(19);card.set_required_amount(3);card.set_amount(3);deck.add_cards(card);book.add_decks(deck);
        return book;
    }
    static void run()throws Exception{
        System.setProperty("l1j.jdbc.trace","false");
        field(DatabaseFactory.class,"DATABASE_POOL").set(null,new FakePool());
        MonsterBookManager.BQS_WQ_WIDTH=3;MonsterBookManager.BQS_WQ_HEIGHT=1;MonsterBookManager.BQS_WQ_STD_EXP=1;
        definitions=generation(10);
        var script=MonsterBookScript.getInstance();var savedCards=script.GetCardsByNpcId(NPC);
        check(savedCards.size()==3&&script.GetCard(7).getBookStep(0)==10,"one-to-many loaded");
        boolean immutable=false;try{savedCards.clear();}catch(UnsupportedOperationException e){immutable=true;}
        check(immutable&&script.createWeeks(2).isEmpty(),"immutable mapping and missing difficulty");
        var exp=MonsterBookRewardDB.getInstance();var weekly=WeeklyMonsterBookRewardDB.getInstance();
        var info=WeeklyMonsterBookInfoDB.getInstance();var decks=WeeklyMonsterBookDeckDB.getInstance();
        var oldWeekly=weekly.get();var oldDecks=decks.getDecks();var oldInfo=info.get(1);
        check(oldWeekly.get_rewards(1).get_reward_exp()==10&&oldDecks.get(0).get_cards().size()==3
            &&oldInfo.calc_amount(100)==10,"initial weekly definitions");
        definitions=generation(20);
        for(String table:List.of("tb_mbook_information","tb_mbook_reward_info","tb_mbook_reward_items",
                "tb_mbook_wq_information","tb_mbook_wq_reward_info","tb_mbook_wq_reward_items","tb_mbook_wq_decks")){
            failRead=table;
            switch(table){
                case "tb_mbook_information" -> {reject(MonsterBookScript::reload,table);check(MonsterBookScript.getInstance()==script,table+" retained");}
                case "tb_mbook_reward_info","tb_mbook_reward_items" -> {reject(MonsterBookRewardDB::reload,table);check(MonsterBookRewardDB.getInstance()==exp,table+" retained");}
                case "tb_mbook_wq_information" -> {reject(WeeklyMonsterBookInfoDB::reload,table);check(WeeklyMonsterBookInfoDB.getInstance()==info,table+" retained");}
                case "tb_mbook_wq_reward_info","tb_mbook_wq_reward_items" -> {reject(WeeklyMonsterBookRewardDB::reload,table);check(WeeklyMonsterBookRewardDB.getInstance()==weekly,table+" retained");}
                case "tb_mbook_wq_decks" -> {reject(WeeklyMonsterBookDeckDB::reload,table);check(WeeklyMonsterBookDeckDB.getInstance()==decks,table+" retained");}
            }
        }
        failRead="";
        MonsterBookScript.reload();MonsterBookRewardDB.reload();WeeklyMonsterBookInfoDB.reload();WeeklyMonsterBookRewardDB.reload();WeeklyMonsterBookDeckDB.reload();
        check(MonsterBookScript.getInstance().GetCard(7).getBookStep(0)==20
            &&script.GetCard(7).getBookStep(0)==10&&savedCards.size()==3,"old script survives publication");
        check(WeeklyMonsterBookRewardDB.getInstance().get().get_rewards(1).get_reward_exp()==20
            &&oldWeekly.get_rewards(1).get_reward_exp()==10,"old reward reader valid");
        check(WeeklyMonsterBookInfoDB.getInstance().get(1).calc_amount(100)==20&&info.get(1)==oldInfo
            &&info.get(-1)==null&&info.get(128)==null,"weekly level bounds and old reader");
        check(WeeklyMonsterBookDeckDB.getInstance()!=decks&&oldDecks.get(0).get_cards().size()==3,"old deck reader valid");
        final var pool=Executors.newFixedThreadPool(5);
        try{
            var start=new CountDownLatch(1);
            var writer=pool.submit(()->{start.await();for(int i=0;i<100;i++){
                definitions=generation(30+i);MonsterBookScript.reload();
            }return null;});
            var readers=new ArrayList<Future<?>>();
            for(int t=0;t<4;t++)readers.add(pool.submit(()->{start.await();for(int i=0;i<25000;i++){
                var gen=MonsterBookScript.getInstance();var c=gen.GetCardsByNpcId(NPC);
                check(c.size()==3&&gen.GetCard(7)==c.get(0)&&gen.GetCard(8)==c.get(1),"mixed card generation");
            }return null;}));
            start.countDown();writer.get(30,TimeUnit.SECONDS);for(var f:readers)f.get(30,TimeUnit.SECONDS);
        }finally{pool.shutdownNow();}
        System.out.println("PASS 7 injected definition read failures, 100 reloads / 100000 reads, previous generation preservation");
        var cache=CacheD.getInstance();
        durable.put(OWNER,snapshot(1000,eMonsterBookV2DeckState.DS_REWARDED,3).save());
        failWrites.set(1);
        UserMonsterBookDB.UpdateMonsterBookToDB(snapshot(1000,eMonsterBookV2DeckState.DS_COMPLETED,4),false);
        var observed=new AtomicReference<UserMonsterBook>();
        cache.submitDbJobOrdered(OWNER,()->observed.set(UserMonsterBook.load(durable.get(OWNER))));
        check(cache.flushDbOwner(OWNER,15000),"owner FIFO drains after injected failure");
        check(attempts.get()>=2,"actual ordered retry executed");
        check(observed.get()!=null&&observed.get().get_progress(7).getCurrentQuantity()==4
            &&observed.get().get_deck(0).get_state()==eMonsterBookV2DeckState.DS_REWARDED,
            "later owner job sees retried snapshot with claimed reward retained");
        UserMonsterBookDB.UpdateMonsterBookToDB(snapshot(999,eMonsterBookV2DeckState.DS_IN_PROGRESS,1),false);
        check(cache.flushDbOwner(OWNER,15000),"old version drained");
        check(UserMonsterBook.load(durable.get(OWNER)).get_progress(7).getCurrentQuantity()==4,"older week cannot overwrite durable state");
        UserMonsterBookDB.UpdateMonsterBookToDB(snapshot(2000,eMonsterBookV2DeckState.DS_IN_PROGRESS,5),false);
        check(cache.flushDbOwner(OWNER,15000),"new version drained");
        var newWeek=UserMonsterBook.load(durable.get(OWNER));
        check(newWeek.get_decks_version()==2000&&newWeek.get_deck(0).get_state()==eMonsterBookV2DeckState.DS_IN_PROGRESS,
            "new week does not inherit previous claim");
        var unsafe=(Unsafe)field(Unsafe.class,"theUnsafe").get(null);
        var pc=(L1PcInstance)unsafe.allocateInstance(L1PcInstance.class);
        field(L1Object.class,"_id").setInt(pc,OWNER);pc.SetMonsterBook(snapshot(2000,eMonsterBookV2DeckState.DS_COMPLETED,7));
        failWrites.set(1);var detached=pc.GetMonsterBook();
        UserMonsterBookDB.out(pc);
        check(pc.GetMonsterBook()==null&&!detached.has_object_id(),"logout retires live book");
        check(cache.flushDbOwner(OWNER,15000),"logout snapshot retried");
        var loaded=UserMonsterBookDB.readSnapshot(OWNER);
        check(loaded.get_progress(7).getCurrentQuantity()==7&&loaded.get_deck(0).get_state()==eMonsterBookV2DeckState.DS_COMPLETED,
            "logout/reconnect reads committed blob");
        System.out.println("PASS actual CacheD SQL rollback/retry FIFO, rewarded-deck protection, stale/new weeks, logout/readSnapshot; assertions="+checks.get());
    }
    public static void main(String[] args){
        try{run();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
