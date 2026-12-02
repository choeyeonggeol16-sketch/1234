import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.hash.TIntHashSet;
import l1j.server.server.model.monsterbook.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Object;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.eMonsterBookV2DeckState;
import sun.misc.Unsafe;

public final class MonsterBookOwnershipRegression {
    static final AtomicInteger checks=new AtomicInteger();
    static Field field(Class<?> c,String name)throws Exception{
        var f=c.getDeclaredField(name);f.setAccessible(true);return f;
    }
    static Method method(String name,Class<?>...types)throws Exception{
        var m=UserMonsterBook.class.getDeclaredMethod(name,types);m.setAccessible(true);return m;
    }
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);checks.incrementAndGet();}
    static MonsterBookCard card(int criteria,int achievement,int difficulty,int...steps)throws Exception{
        var c=MonsterBookCard.newInstance();
        field(MonsterBookCard.class,"criteriaId").setInt(c,criteria);
        field(MonsterBookCard.class,"achievementId").setInt(c,achievement);
        field(MonsterBookCard.class,"npcId").setInt(c,70001);
        field(MonsterBookCard.class,"week_difficulty").setInt(c,difficulty);
        field(MonsterBookCard.class,"week_completed_count").setInt(c,2);
        field(MonsterBookCard.class,"bookSteps").set(c,steps);
        return c;
    }
    static UserMonsterBook book(int id){
        var b=UserMonsterBook.newInstance();b.set_object_id(id);return b;
    }
    static void ordinaryCompletionDefersSnapshot(Unsafe unsafe)throws Exception{
        var definition=card(33,97,-1,1,2,3);
        var script=(MonsterBookScript)unsafe.allocateInstance(MonsterBookScript.class);
        var byNpc=new TIntObjectHashMap<List<MonsterBookCard>>();
        byNpc.put(definition.getNpcId(),List.of(definition));
        field(MonsterBookScript.class,"byNpc").set(script,byNpc);
        var instance=field(MonsterBookScript.class,"instance");
        var original=instance.get(null);
        boolean updateBooks=MonsterBookManager.BQS_IS_ONUPDATE_BOOKS;
        try{
            instance.set(null,script);
            MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=true;
            var pc=(L1PcInstance)unsafe.allocateInstance(L1PcInstance.class);
            field(L1Object.class,"_id").setInt(pc,81);
            var b=book(81);
            pc.SetMonsterBook(b);
            var snapshots=new AtomicInteger();
            b.set_decks(new ArrayList<MonsterBookV2Info.DeckT>(){
                @Override public Iterator<MonsterBookV2Info.DeckT> iterator(){
                    snapshots.incrementAndGet();
                    throw new IllegalStateException("Injected snapshot failure before CacheD admission");
                }
            });
            b.IncrementMonsterCardKillCount(pc,definition.getNpcId());
            var needsSave=field(UserMonsterBook.class,"m_NeedCompletionSave");
            check(snapshots.get()==0&&needsSave.getBoolean(b),"ordinary completion must defer full snapshot");
            check(b.get_progress(33).getCurrentQuantity()==1&&b.get_achievement(97)!=null,"completion immediately authoritative");
            b.MergeMonsterBook(pc);
            check(snapshots.get()==1&&needsSave.getBoolean(b),"heartbeat attempts snapshot and retains failed admission");
            b.set_decks(new ArrayList<>());
            check(method("BeginReward",L1PcInstance.class,MonsterBookCard.class,int.class)
                    .invoke(b,pc,definition,97)==null,"a completed card can be claimed before standalone saving");
        }finally{
            instance.set(null,original);
            MonsterBookManager.BQS_IS_ONUPDATE_BOOKS=updateBooks;
        }
    }
    static void run()throws Exception{
        var accumulate=method("AccumulateCard",MonsterBookCard.class);
        var dirty=field(UserMonsterBook.class,"m_DirtyCriteria");
        var done=field(UserMonsterBook.class,"m_DirtyAchievements");
        var save=field(UserMonsterBook.class,"m_NeedCompletionSave");
        var pending=field(UserMonsterBook.class,"m_NeedClientUpdate");
        var b=book(77);var c=card(7,19,-1,3,5,7);
        for(int i=1;i<=3;i++)check((Boolean)accumulate.invoke(b,c)==(i==3),"completion boundary "+i);
        check(b.get_progress(7).getCurrentQuantity()==3&&b.get_achievement(19)!=null,"ordinary completion");
        for(int i=0;i<100;i++)check(!(Boolean)accumulate.invoke(b,c),"saturated criterion no duplicate completion");
        check(b.get_progress(7).getCurrentQuantity()==3&&((TIntHashSet)dirty.get(b)).size()==1
            &&((TIntHashSet)done.get(b)).size()==1&&save.getBoolean(b),"coalesced dirty completion");
        b.MarkSnapshotAdmitted();check(!save.getBoolean(b),"successful snapshot admission");
        b.get_progress(7).increase_current_achievement_level();
        check(!(Boolean)accumulate.invoke(b,c)&&(Boolean)accumulate.invoke(b,c),"next reward stage");
        check(b.get_progress(7).getCurrentQuantity()==5&&b.get_achievement(20)!=null,"second completion");
        var snapshot=UserMonsterBook.load(b.save());
        check(snapshot.get_progress(7).getCurrentQuantity()==5&&snapshot.get_achievement(19)!=null&&snapshot.get_achievement(20)!=null,"blob preserves completed progress");
        check(!pending.getBoolean(snapshot)&&!save.getBoolean(snapshot),"runtime dirty state not persisted");
        check(Arrays.equals(b.resetProgress(),new int[]{7})&&b.get_progress(7)==null&&b.get_achievement(20)==null,"atomic reset");
        check(((TIntHashSet)dirty.get(b)).isEmpty()&&((TIntHashSet)done.get(b)).isEmpty(),"reset cancels stale notifications");
        b.MarkSnapshotAdmitted();
        var invalid=UserCard.newInstance(c);invalid.set_current_ahcievement_level(-1);
        check(!invalid.onUpdateIsComplete(c),"negative stage guard");invalid.set_current_ahcievement_level(3);
        check(!invalid.onUpdateIsComplete(c),"completed stage guard");
        b.dispose();check(!(Boolean)accumulate.invoke(b,c)&&!pending.getBoolean(b)&&!save.getBoolean(b),"retired book cannot accept kills");

        var race=book(78);var high=card(99,295,-1,100001,100002,100003);
        var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(8)){
            var calls=new ArrayList<Future<?>>();
            for(int t=0;t<8;t++)calls.add(pool.submit(()->{start.await();for(int i=0;i<12500;i++)
                check(!(Boolean)accumulate.invoke(race,high),"concurrent partial kill");return null;}));
            start.countDown();for(var f:calls)f.get(30,TimeUnit.SECONDS);
        }
        check(race.get_progress(99).getCurrentQuantity()==100000&&((TIntHashSet)dirty.get(race)).size()==1,"100000 kills, one dirty criterion");
        var unsafe=(Unsafe)field(Unsafe.class,"theUnsafe").get(null);
        ordinaryCompletionDefersSnapshot(unsafe);
        var pc=(L1PcInstance)unsafe.allocateInstance(L1PcInstance.class);
        field(L1Object.class,"_id").setInt(pc,78);pc.SetMonsterBook(race);
        race.IncrementMonsterCardKillCount(pc,card(101,301,-1,5,10,15));
        check(race.get_progress(101).getCurrentQuantity()==1,"actual user kill method");
        race.MergeMonsterBook(pc);
        check(pending.getBoolean(race)&&((TIntHashSet)dirty.get(race)).size()==2,"failed/no socket notification retained");
        pc.SetMonsterBook(book(78));race.IncrementMonsterCardKillCount(pc,card(101,301,-1,5,10,15));
        check(race.get_progress(101).getCurrentQuantity()==1,"stale owner rejected");

        var weekly=book(79);var wc=card(648,1944,0,10,20,30);
        var deck=MonsterBookV2Info.DeckT.newInstance();
        deck.set_index(0);deck.set_state(eMonsterBookV2DeckState.DS_IN_PROGRESS);
        deck.add_cards(MonsterBookV2Info.DeckT.CardT.newInstance(wc,0));
        weekly.add_decks(deck);
        var update=method("onDeck",L1PcInstance.class,MonsterBookCard.class);
        check(!(Boolean)update.invoke(weekly,null,wc),"weekly first kill");
        check((Boolean)update.invoke(weekly,null,wc)&&deck.get_state()==eMonsterBookV2DeckState.DS_COMPLETED
                &&deck.get_card(0).get_amount()==2&&save.getBoolean(weekly),"weekly completion");
        check(!(Boolean)update.invoke(weekly,null,wc)&&deck.get_card(0).get_amount()==2,"weekly no overflow");
        var next=MonsterBookV2Info.DeckT.newInstance();next.set_index(0);next.set_state(eMonsterBookV2DeckState.DS_IN_PROGRESS);
        next.add_cards(MonsterBookV2Info.DeckT.CardT.newInstance(wc,0));
        weekly.set_decks(new ArrayList<>(List.of(next)));
        check(deck.get_card(0).get_amount()==2&&weekly.get_deck(0)==next&&next.get_card(0).get_amount()==0,"old deck survives rollover for readers");
        var malformed=MonsterBookV2Info.DeckT.newInstance();
        check(malformed.findCard(1)==null&&!malformed.onUpdateIsComplete(null,1),"missing legacy deck fields guarded");
        check(MonsterBookV2Info.DeckT.CardT.newInstance(null,0)!=null,"missing card definition placeholder");
        System.out.println("PASS MonsterBook authoritative mutation, dirty coalescing, 100000 concurrent kills, stale owner, retry flags, weekly and old blob; assertions="+checks.get());
    }
    public static void main(String[] args){
        try{run();System.exit(0);}catch(Throwable failure){failure.printStackTrace();System.exit(1);}
    }
}
