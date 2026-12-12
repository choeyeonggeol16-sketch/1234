package l1j.server.server.model.world.event.bugrace;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.model.npc.ai.CNPCServer;

public class RaceTest {
    static final String URL="jdbc:h2:mem:race;MODE=MySQL;DB_CLOSE_DELAY=-1";
    static CBugRace race;
    static final l1j.server.server.templates.L1RaceTicket prior=new l1j.server.server.templates.L1RaceTicket();
    static final boolean fixed=Boolean.getBoolean("fixed");
    static final Map<Integer,Integer> kept=new HashMap<>();
    static final List<Integer> all=new ArrayList<>();
    static Field field(String key)throws Exception{
        Field f=CBugRace.class.getDeclaredField(key);f.setAccessible(true);return f;
    }
    static Object call(String method,int...parameters)throws Exception{
        Class<?>[] types=new Class<?>[parameters.length];Arrays.fill(types,int.class);
        Method m=CBugRace.class.getDeclaredMethod(method,types);m.setAccessible(true);
        return m.invoke(race,Arrays.stream(parameters).boxed().toArray());
    }
    static void check(boolean ok,String issue){if(!ok)throw new AssertionError(issue);}
    static void cycle(int i,boolean sales)throws Exception{
        // Keep result logging outside this ticket test.
        field("persistence").set(race,new BugRacePersistence(ignored->{}));
        field("finishMask").set(race,0);
        field("_executeStatus").set(race,CBugRace.EXECUTE_STATUS_PROGRESS);
        race._round=i; race._ranking=0; race._complete=false;
        var racers=(L1NpcInstance[])field("_littleBugBear").get(race);
        for(int lane=0;lane<5;lane++){
            racers[lane]=CObjectDB.CreateNPC(13);
            racers[lane].setId(IdFactory.getInstance().nextId());
            racers[lane].SetPos(32768,32768,L1WorldMap.getInstance().findMap(0));
        }
        call("startSellTicket");
        var offers=ShopTable.getInstance().get(70035).getSellingItems();
        check(offers.size()==20,"missing offers");
        for(int id:race._ticket)all.add(id);
        if(i==71){
            var full=race.ReserveSale(race._ticket.clone(),new int[]{1,2,3,4,5});
            check(full!=null,"all-lane sale");
            full.Complete(true);
        } else if(sales){
            var commit=race.ReserveSale(new int[]{race._ticket[0],offers.get(6).getItemId()},new int[]{2,20000});
            check(commit!=null,"sale");
            var cancel=race.ReserveSale(new int[]{race._ticket[2]},new int[]{5});
            check(cancel!=null,"rollback");
            field("saleClosesAt").set(race,0L);
            check(((long)call("checkTicketSellTime"))>0L,"admitted sale must finish first");
            if(i==51){
                race.Deactivate();
                CObjectDB.ReloadItem();
                race.Init(System.currentTimeMillis());
                for(int id:race._ticket)check(CObjectDB.GetItem(id)!=null,"pending ticket missing after reload");
            }
            commit.Complete(true);cancel.Complete(false);
            commit.Complete(true);
            check(race._ticketCount[0]==22 && race._ticketCount[1]==20020 && race._ticketCount[2]==20,"sale totals");
        }
        field("saleClosesAt").set(race,0L);
        check(((long)call("checkTicketSellTime"))==0L,"sale closure");
        if(sales){kept.put(race._ticket[0],(int)(500*race._ration[0]));kept.put(race._ticket[1],0);}
        if(i==71){
            for(int lane=0;lane<5;lane++)kept.put(race._ticket[lane],lane==4?(int)(500*race._ration[lane]):0);
            for(int lane=4;lane>=0;lane--)call("GoalIn",lane,i);
        } else {
            for(int lane=0;lane<5;lane++)call("GoalIn",lane,i);
        }
        call("wrapUpRace");
        for(int j=5;j<20;j++)check(CObjectDB.GetItem(offers.get(j).getItemId())==null,"pack retained");
        for(int id:race._ticket)check(race.find_ticket_info(id)==null,"old SKU retained");
    }
    static void observe(String phase){
        check(CObjectDB.GetItem(prior.getItemId())==prior,"prior registered template lost");
        int retained=0;
        for(int id:all)if(CObjectDB.GetItem(id)!=null)retained++;
        System.out.printf("%s rounds=%d soldLanes=%d retainedTemplates=%d buybackOffers=%d unusedTemplates=%d%n",phase,all.size()/5,kept.size(),retained,race._purchasingList.size(),retained-kept.size());
        int expected=fixed?kept.size():all.size();
        check(retained==expected && race._purchasingList.size()==expected,"counts");
        for(int npc:new int[]{70035,70041,70042}){
            var shop=ShopTable.getInstance().get(npc);
            check(shop.getBuyingItems().size()==expected,"shop index");
            for(var entry:kept.entrySet())check(CObjectDB.GetItem(entry.getKey())!=null &&
                shop.getBuyItem(entry.getKey()).getPrice()==entry.getValue(),"ticket price changed");
        }
    }
    public static void main(String[] args)throws Exception{
        try(var pool=new HikariDataSource();var con=DriverManager.getConnection(URL);var st=con.createStatement()){
            pool.setJdbcUrl(URL);pool.setMaximumPoolSize(2);
            Field db=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            db.setAccessible(true);db.set(null,pool);
            st.execute("CREATE TABLE bug_history (round INT)");
            st.execute("CREATE TABLE util_racer (id INT,wins INT,losses INT)");
            CompanionClassInfo.do_load();
            CNPCServer.getInstance().start();
            prior.setItemId(8000001);
            CObjectDB.RegisterRaceTicket(prior);
            race=CBugRace.getInstance();
            race.Init(System.currentTimeMillis());
            for(int i=1;i<=50;i++)cycle(i,false);
            observe("empty");
            for(int i=51;i<=60;i++)cycle(i,true);
            CObjectDB.ReloadItem();
            for(int i=61;i<=70;i++)cycle(i,false);
            observe("mixed");
            cycle(71,false);
            observe("allLanes");
            System.out.println("preexistingTemplate=preserved itemCatalogReloads=2 pendingSale=preserved checkedShops=3 priorPrices=preserved");
            race.Stop();
        }finally{
            CNPCServer.getInstance().shutdown();
            CNPCServer.getInstance().awaitTermination(5,TimeUnit.SECONDS);
            l1j.server.server.model.network.thread.CIOThreadCallback.getInstance().shutdown();
        }
    }
}
