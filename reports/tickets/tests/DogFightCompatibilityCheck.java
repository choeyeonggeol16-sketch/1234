import java.sql.Statement;
import java.sql.Connection;
import java.sql.SQLException;
import java.lang.reflect.Proxy;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.Locale;
import java.util.ArrayList;
import l1j.server.server.shared.KeyValuePair;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameManager;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.logd.CLogD;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameInfo;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistoryInfo;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.model.world.event.bugrace.CBugRace;

/** Isolated, local H2. Production definitions, ticket manager, reload and payout logic. */
public final class DogFightCompatibilityCheck {
    private static final int START=12_000_000, NEXT=START+100;
    private static final String[] TABLES={"character_items","character_warehouse","clan_warehouse",
        "character_special_warehouse","character_elf_warehouse","character_package_warehouse"};
    private static final int[] ORDINARY={8100003,9000241,9977998,30001111};
    private static final int[] LIVE={START,START+1,START+17,START+24,START+50,NEXT-1};
    private static void require(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);
    }
    private static int scalar(Statement sql,String query) throws Exception {
        try(var rs=sql.executeQuery(query)) {
            require(rs.next(),"empty query "+query);
            return rs.getInt(1);
        }
    }
    private static void schema(Statement sql) throws Exception {
        sql.execute("create table dogfight_item_id(identity int primary key,last_date varchar(100),last_item_id int)");
        sql.execute("insert into dogfight_item_id values(0,'initial',"+NEXT+")");
        sql.execute("create table dogfight_history(game_number int primary key,winner_item_id int,winner_dividend double,ticket_price int)");
        sql.execute("insert into dogfight_history values(1,"+START+",1.75,501),(50,"+(NEXT-1)+",1.95,500)");
        for(int i=0;i<TABLES.length;i++) {
            sql.execute("create table "+TABLES[i]+"(item_id int not null)");
            sql.execute("insert into "+TABLES[i]+" values("+LIVE[i]+"),(40308),(8000001)");
        }
        sql.execute("insert into character_warehouse values("+START+"),("+START+")");
        sql.execute("insert into character_items values("+(START-1)+"),("+NEXT+"),("+(NEXT+1)+")");
    }
    private static CItemConstInfo restored(int id) {
        var template=CObjectDB.LoadItem().getTemplate(id);
        require(template!=null && template.getItemId()==id,"missing template "+id);
        String name="#"+((id-START)/2+1)+"회차 투견티켓";
        require(name.equals(template.getName()) && name.equals(template.getNameId()),"template name "+id+" "+template.getName());
        var base=CObjectDB.LoadItem().getTemplate(DogFightSettings.TICKET_ITEM_ID);
        require(template.isStackable()==base.isStackable() && template.getGfxId()==base.getGfxId()
                && template.getBless()==base.getBless() && template.getWeight()==base.getWeight(),"attributes "+id);
        return template;
    }
    private static void batch(Statement sql,DogFightTicketIdManager ids,boolean after) throws Exception {
        final int n=24_000, first=ids.get_current_id();
        var issued=ids.next_ids(n);
        for(int i=0;i<n;i++) require(issued[i]==first+i,"ID sequence");
        require(ids.get_current_id()==first+n && scalar(sql,"select last_item_id from dogfight_item_id")==first+n,"durable cursor");
        sql.execute("insert into clan_warehouse values("+first+"),("+(first+n-1)+")");
        for(int pass=0;pass<2;pass++) {
            CObjectDB.ReloadItem();
            var data=CObjectDB.LoadItem();
            int total=data.getAllTemplates().size(), etc=data._etcitems.size();
            immediate(after,START,first,first+n-1);
            ids.update_item_template();
            for(int i=0;i<n;i++) restored(first+i);
            require(data.getTemplate(START+2)==null && data.getTemplate(first+n)==null,"unissued hole");
            for(int id:LIVE) restored(id);
            int delta=data.getAllTemplates().size()-total;
            int etcDelta=data._etcitems.size()-etc;
            int expected=after?0:n+LIVE.length+3;
            require(delta==expected && etcDelta==expected,"dynamic retention "+delta+"/"+etcDelta);
            System.out.println("batch reload="+(pass+1)+" restored="+n+" saved=2 allTemplatesDelta="+delta+" etcItemsDelta="+etcDelta);
        }
        // A fresh item catalog and manager should recognize only the rows persisted above.
        Field instance=DogFightTicketIdManager.class.getDeclaredField("m_instance");
        instance.setAccessible(true);
        instance.set(null,null);
        CObjectDB.ReloadItem();
        var reboot=DogFightTicketIdManager.getInstance();
        require(reboot!=ids && reboot.get_current_id()==first+n,"resume saved cursor");
        for(int id:LIVE) restored(id);
        restored(first); restored(first+n-1); restored(NEXT);
        require(CObjectDB.LoadItem().getTemplate(NEXT+1)==null,"forgotten active ticket");
        for(int i=1;i<n-1;i++) require(CObjectDB.LoadItem().getTemplate(first+i)==null,"retired batch "+i);
        require(reboot.next_id()==first+n,"first ID after restart");
        System.out.println("fresh manager persistedBatch=2 retiredBatch="+(n-2)+" nextId="+(first+n));
    }
    // Exercise real sale, lookup, item registration, removal, and award code. Only
    // the inventory persistence and client notification hooks are replaced locally.
    private static final class LocalInventory extends CUserInventory {
        LocalInventory(User owner) { super(owner); }
        @Override public synchronized void insertItem(CItem item) {
            addItemCountCache(item.getItemId(),item.getCount());
        }
        @Override public synchronized void Pop(CItem item) {
            _items.Pop(item);
            removeItemCountCache(item.getItemId(),item.getCount());
        }
    }
    private static final class LocalPlayer extends User {
        final LocalInventory bag=new LocalInventory(this);
        @Override public CUserInventory getInventory() { return bag!=null?bag:super.getInventory(); }
    }
    private static void sale(DogFightHistory history,DogFightHistoryInfo round) throws Exception {
        LocalPlayer pc=new LocalPlayer();
        pc.setId(920003);
        pc.setName("TestPlayer");
        var won=pc.bag.CreateOrAddItem(START,3);
        var lost=pc.bag.CreateOrAddItem(START+1,2);
        var active=pc.bag.CreateOrAddItem(NEXT,1);
        require(won!=null && lost!=null && active!=null,"ticket payout to player");
        Field current=DogFightHistory.class.getDeclaredField("m_current_history_info");
        current.setAccessible(true);
        current.set(history,round);
        var list=history.find_sellable_tickets(pc);
        require(list.size()==2 && list.stream().anyMatch(row->row.key==won.getId() && row.value==876)
                && list.stream().anyMatch(row->row.key==lost.getId() && row.value==0),"sell list");
        history.on_sell_ticket(pc,new int[]{won.getId(),lost.getId()},new long[]{3,2},2,1);
        require(pc.bag.GetItemAmount(40308)==2628 && pc.bag.GetByServerID(won.getId())==null
                && pc.bag.GetByServerID(lost.getId())==null && pc.bag.GetByServerID(active.getId())==active,"credited amount");
        history.on_sell_ticket(pc,new int[]{won.getId()},new long[]{3},1,1);
        require(pc.bag.GetItemAmount(40308)==2628,"repeat sale");
        CLogD.getInstance().shutdown();
        current.set(history,null);
        System.out.println("sale won=3 lost=2 activeExcluded=1 credited=2628 duplicateCredit=0");
    }
    private static void immediate(boolean after,int... ids) {
        for(int id:ids) {
            if(after) restored(id);
            else require(CObjectDB.GetItem(id)==null,"baseline reload gap "+id);
        }
    }
    private static void manager(Statement sql,boolean after) throws Exception {
        var ids=DogFightTicketIdManager.getInstance();
        require(ids.get_current_id()==NEXT && ids.is_ticket_item_id(START) && ids.is_ticket_item_id(NEXT-1)
                && !ids.is_ticket_item_id(START-1) && !ids.is_ticket_item_id(NEXT),"boot range");
        for(int id:LIVE) restored(id);
        for(int id:new int[]{START-1,START+2,NEXT,NEXT+1})
            require(CObjectDB.LoadItem().getTemplate(id)==null,"unexpected template "+id);
        sql.execute("delete from character_items where item_id>="+NEXT);
        System.out.println("manager boot tables=6 live=6 duplicateRows=2 range=["+START+","+NEXT+")");
        int external=START+7;
        require(ids.ensure_template(external)==null,"absent ticket");
        sql.execute("insert into character_package_warehouse values("+external+")");
        require(ids.ensure_template(external)!=null,"external payout");
        restored(external);
        require(ids.ensure_template(NEXT)==null,"future ticket");
        require(ids.ensure_template(40308)==CObjectDB.LoadItem().getTemplate(40308),"ordinary template");
        var history=DogFightHistory.getInstance();
        var win=history.get_old_ticket_info(START);
        require(win!=null && win.get_price_by_ticket(3)==2628 && win.get_price_by_ticket(0)==0
                && win.get_price_by_ticket(Integer.MAX_VALUE)==Integer.MAX_VALUE,"old payout floor/cap");
        require(history.get_old_ticket_info(START+1)==null,"losing ticket");
        require(history.get_old_ticket_info(NEXT-1).get_price_by_ticket(3)==2925,"old payout");
        System.out.println("external restored="+external+" unowned=refused future=refused oldWinner=2628 loser=0 cap=2147483647");
        DogFightGameInfo.do_load();
        var round=DogFightHistoryInfo.newInstance(history.get_current_game_number(),DogFightGameInfo.get_game_info(0));
        require(round.get_ticket_width()==2,"two corners");
        for(int i=0;i<2;i++){
            var ticket=round.get_tickets_info().get(i);
            require(ticket.get_template().getItemId()==NEXT+i,"issued ID");
            String name=String.format(DogFightSettings.TICKET_NAME,history.get_current_game_number(),
                    ticket.get_corner_id()+1,ticket.get_corner_name());
            require(name.equals(ticket.get_template().getName()) &&
                    name.equals(CObjectDB.GetItem(NEXT+i).getName()),"corner name");
        }
        var held=CObjectDB.CreateItem(NEXT);
        String heldName=held.getName();
        int third=ids.next_id();
        require(third==NEXT+2 && ids.get_current_id()==NEXT+3,"issued single");
        require(scalar(sql,"select last_item_id from dogfight_item_id where identity=0")==NEXT+3,"persisted next ID");
        for(String table:TABLES) require(scalar(sql,"select count(*) from "+table+" where item_id>="+NEXT)==0,"pre-save");
        CObjectDB.ReloadItem();
        immediate(after,START,NEXT-1,NEXT,NEXT+1,NEXT+2);
        System.out.println("reload beforeExplicitUpdate historicalAndSessionVisible="+(after?5:0)+"/5");
        ids.update_item_template();
        for(int id:LIVE) restored(id);
        restored(external);
        for(int id=NEXT;id<NEXT+3;id++) restored(id);
        require(CObjectDB.LoadItem().getTemplate(NEXT+3)==null,"reload future");
        require(held.getItemId()==NEXT && heldName.equals(held.getName()) &&
                !heldName.equals(CObjectDB.GetItem(NEXT).getName()),"carried ticket metadata changed");
        l1j.server.server.model.CWorld.getInstance().removeObject(held);
        round.do_calculate(round.get_tickets_info().get(0).get_corner_id());
        require(round.get_winner_item_id()==NEXT && round.get_winner_dividend()==1.95
                && round.get_winner_ticket_count()==10 && round.get_winner_price()==9750,"settlement");
        System.out.println("reload carriedName=preserved beforeSave=3 historical=7 next="+ids.get_current_id()+" roundWinner="+round.get_winner_item_id()+" dividend=1.95 payout=9750");
        sql.execute("insert into character_items values("+NEXT+")");
        sql.execute("delete from character_package_warehouse where item_id="+external);
        CObjectDB.ReloadItem();
        ids.update_item_template();
        for(int id=NEXT;id<NEXT+3;id++) restored(id);
        require(CObjectDB.LoadItem().getTemplate(external)==null,"retired old ticket");
        require(history.get_old_ticket_info(START).get_price_by_ticket(3)==2628,"payout after reload");
        System.out.println("reload saved=1 unsaved=2 removedHistorical=1 historicalPayout=2628");
        sale(history,round);
        batch(sql,ids,after);
    }
    private static void raceBoundary(Statement sql,boolean after) throws Exception {
        sql.execute("create table bug_history(round int)");
        CBugRace race=CBugRace.getInstance();
        Field cursor=CBugRace.class.getDeclaredField("_nextTicketId");
        cursor.setAccessible(true);

        var next=CBugRace.class.getDeclaredMethod("next_ticket_id");
        next.setAccessible(true);
        cursor.setInt(race,8100003);
        int skip=(Integer)next.invoke(race);
        require(skip>8100003 && skip<START && CObjectDB.GetItem(skip)==null,"skip occupied ID");
        cursor.setInt(race,START-1);
        require(next.invoke(race).equals(START-1),"last race ID");
        boolean refused=false;
        int value=0;
        try {
            value=(Integer)next.invoke(race);
        } catch(InvocationTargetException error) {
            if(!(error.getCause() instanceof IllegalStateException)) throw error;
            refused=true;
        }
        require(after?refused:(!refused && value==START),"race issuance boundary");
        System.out.println("bugRace last="+(START-1)+" next="+(refused?"exhausted":String.valueOf(value)));
    }
    private static void boot(Statement sql,boolean after) throws Exception {
        raceBoundary(sql,after);
        for(int i=0;i<TABLES.length;i++) {
            sql.execute("insert into "+TABLES[i]+" values(8000000),(11999999),(119999999),(120000000)");
            for(int id:ORDINARY) {
                require(CObjectDB.GetItem(id)!=null,"ordinary definition "+id);
                sql.execute("insert into "+TABLES[i]+" values("+id+")");
            }
        }
        CObjectDB.LoadItem().initRace();
        var ids=DogFightTicketIdManager.getInstance();
        int rows=0,visible=0,race=0,ordinary=0;
        for(int i=0;i<TABLES.length;i++) {
            rows+=scalar(sql,"select count(*) from "+TABLES[i]+" where item_id="+LIVE[i]);
            if(CObjectDB.LoadItem().getTemplate(LIVE[i])!=null) visible++;
            race+=scalar(sql,"select count(*) from "+TABLES[i]+" where item_id=8000001");
            boolean special=i==3;
            for(int id:ORDINARY) {
                int kept=scalar(sql,"select count(*) from "+TABLES[i]+" where item_id="+id);
                require(kept==(after||special?1:0),"ordinary ID "+id+" in "+TABLES[i]);
                ordinary+=kept;
            }
            int expected=after||special?1:0;
            require(scalar(sql,"select count(*) from "+TABLES[i]+" where item_id="+LIVE[i])==expected,
                    "saved dogfight ticket "+TABLES[i]);
            require(scalar(sql,"select count(*) from "+TABLES[i]+" where item_id=119999999")==expected,"high ID");
            require(scalar(sql,"select count(*) from "+TABLES[i]+" where item_id in (11999999,8000001)")==
                    (special?2:0),"race bounds "+TABLES[i]);
            require(scalar(sql,"select count(*) from "+TABLES[i]+" where item_id in (40308,8000000,120000000)")==3,"ordinary item");
        }
        System.out.println("ordinary templates=8100003,9000241,9977998,30001111 kept="+ordinary+"/24");
        System.out.println("initRace before manager representativeRows="+rows+"/6 templates="+visible+"/6 bugRaceRows="+race+"/6");
        require(ids.get_current_id()==NEXT && rows==visible && rows==(after?6:1) && race==1,"startup order");
    }
    // H2 MySQL mode implements REPLACE VALUES, but not MySQL's REPLACE SET form.
    // Restrict the adapter to this one statement and keep production parameter order.
    private static final class PurchasePool extends HikariDataSource {
        PurchasePool(HikariConfig cfg) { super(cfg); }
        @Override public Connection getConnection() throws SQLException {
            var con=super.getConnection();
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},
                    (proxy,method,args)->{
                        if(method.getName().equals("prepareStatement") && args.length==1 &&
                                args[0].equals("REPLACE INTO dogfight_history SET game_number=?, winner_dividend=?, winner_item_id=?, ticket_price=?"))
                            return con.prepareStatement("REPLACE INTO dogfight_history(game_number,winner_dividend,winner_item_id,ticket_price) VALUES(?,?,?,?)");
                        try { return method.invoke(con,args); }
                        catch(InvocationTargetException failure) { throw failure.getCause(); }
                    });
        }
    }
    private static void purchase(Statement sql,boolean after) throws Exception {
        require(l1j.server.server.storage.CacheD.class.getField("H2_TEST_ONLY").getBoolean(null),"missing test-only worker");
        sql.execute("delete from character_items where item_id>="+NEXT);
        var ids=DogFightTicketIdManager.getInstance();
        var history=DogFightHistory.getInstance();
        DogFightGameInfo.do_load();
        var manager=DogFightGameManager.newInstance(new ArrayList<>(),1)
                .set_game_info(DogFightGameInfo.get_game_info(0));
        var round=history.create_new_history(manager);
        var pc=new LocalPlayer();
        pc.setId(920004);
        pc.setName("TestBuyer");
        require(pc.bag.CreateOrAddItem(40308,1500)!=null,"fund purchase");
        String sold=CObjectDB.GetItem(NEXT).getName();
        String unsold=CObjectDB.GetItem(NEXT+1).getName();
        var order=new ArrayList<KeyValuePair<Integer,Integer>>();
        order.add(new KeyValuePair<>(0,3));
        round.on_buy_ticket(pc,order,1500);
        require(pc.bag.GetItemAmount(40308)==0 && pc.bag.GetItemAmount(NEXT)==3
                && pc.bag.GetItemAmount(NEXT+1)==0,"purchase inventory");
        require(round.get_tickets_info().get(0).get_ticket_count()==13,"purchase counts");
        var carried=pc.bag.getItems().get(0);
        require(carried.getName().equals(sold),"purchase name");
        round.do_calculate(round.get_tickets_info().get(0).get_corner_id());
        history.update_game();
        require(history.get_current_history()==null,"round end");
        int game=round.get_game_number();
        require(scalar(sql,"select winner_item_id from dogfight_history where game_number="+game)==NEXT,"history SQL");
        require(scalar(sql,"select ticket_price from dogfight_history where game_number="+game)==500,"price SQL");
        require(CObjectDB.GetItem(NEXT).getName().equals(sold),"sold name after settlement");
        if(after) restored(NEXT+1);
        else require(CObjectDB.GetItem(NEXT+1).getName().equals(unsold),"baseline unsold name");
        System.out.println("purchase count=3 cost=1500 historyRow="+game+" soldName=preserved unsoldName="
                +(after?"generic":"original"));
        CObjectDB.ReloadItem();
        ids.update_item_template();
        restored(NEXT); restored(NEXT+1);
        require(carried.getName().equals(sold),"carried name after reload");
        int payout=history.get_old_ticket_info(NEXT).get_price_by_ticket(3);
        require(payout>0,"nonzero payout");
        history.on_sell_ticket(pc,new int[]{carried.getId()},new long[]{3},1,1);
        require(pc.bag.GetItemAmount(40308)==payout && pc.bag.GetItemAmount(NEXT)==0,"paid ticket sale");
        System.out.println("postSettlement reloadGeneric=2 heldName=preserved redeemed="+payout);
        CLogD.getInstance().shutdown();
    }
    private static void collision(Statement sql,boolean after,boolean single) throws Exception {
        final int reserved=30_001_111;
        sql.execute("update dogfight_item_id set last_item_id="+(single?reserved:reserved-1));
        var ordinary=CObjectDB.GetItem(reserved);
        require(ordinary!=null,"static collision fixture");
        var ids=DogFightTicketIdManager.getInstance();
        var history=DogFightHistory.getInstance();
        DogFightGameInfo.do_load();
        var manager=DogFightGameManager.newInstance(new ArrayList<>(),1)
                .set_game_info(DogFightGameInfo.get_game_info(0));
        final int singleId=single?ids.next_id():0;
        if(single) require(singleId==reserved+(after?1:0),"single issue collision");
        var round=history.create_new_history(manager);
        var tickets=round.get_tickets_info();
        int first=tickets.get(0).get_template().getItemId();
        int second=tickets.get(1).get_template().getItemId();
        require(first==(single?singleId+1:reserved-1) && second==(single?first+1:reserved+(after?1:0)),"pair collision");
        require(ids.get_current_id()==second+1 && scalar(sql,"select last_item_id from dogfight_item_id")==second+1,"cursor after collision");
        require(ids.is_ticket_item_id(reserved)!=after,"static ID classification");
        require(ids.is_ticket_item_id(first) && ids.is_ticket_item_id(second),"sale classification");
        require((CObjectDB.GetItem(reserved)==ordinary)==(single||after),"static collision overwrite");
        history.do_cancel_game();
        if(after) { restored(first); restored(second); }
        CObjectDB.ReloadItem();
        if(after) {
            restored(first); restored(second);
            if(single) restored(singleId);
            require(ordinary.getName().equals(CObjectDB.GetItem(reserved).getName()),"static name");
        }
        ids.update_item_template();
        restored(first); restored(second);
        if(single) restored(singleId);
        require(ordinary.getName().equals(CObjectDB.GetItem(reserved).getName())==after,"static after reload");
        var again=history.create_new_history(manager).get_tickets_info();
        require(again.get(0).get_template().getItemId()==second+1 && again.get(1).get_template().getItemId()==second+2,"following round");
        System.out.println("reserved="+reserved+" singleId="+(single?Integer.toString(singleId):"n/a")+" pair="+first+","+second
                +" staticAfterReload="+after+" followingRound="+(second+1)+","+(second+2));
    }
    private static void empty(Statement sql) throws Exception {
        for(String name:TABLES) sql.execute("delete from "+name);
        sql.execute("delete from dogfight_item_id");
        sql.execute("delete from dogfight_history");
        var ids=DogFightTicketIdManager.getInstance();
        require(ids.get_current_id()==START && !ids.is_ticket_item_id(START),"initial cursor");
        require(scalar(sql,"select last_item_id from dogfight_item_id where identity=0")==START,"persist empty cursor");
        require(CObjectDB.GetItem(START)==null,"no ticket at boot");
        var pair=ids.next_ids(2);
        require(pair.length==2 && pair[0]==START && pair[1]==START+1,"first pair");
        CObjectDB.ReloadItem();
        ids.update_item_template();
        restored(START); restored(START+1);
        require(CObjectDB.GetItem(START+2)==null && !ids.is_ticket_item_id(START+2),"first pair upper bound");
        require(scalar(sql,"select last_item_id from dogfight_item_id where identity=0")==START+2,"persist first pair");
        System.out.println("empty initial="+START+" firstRoundReload=2 next="+(START+2));
    }
    private static void run(String version,String mode) throws Exception {
        require(version.equals("before")||version.equals("after"),"version");
        Locale.setDefault(Locale.US);
        var cfg=new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:ticket_check;MODE=MySQL;NON_KEYWORDS=IDENTITY");
        cfg.setMaximumPoolSize(4);
        cfg.setMinimumIdle(1);
        Field f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        f.setAccessible(true);
        require(f.get(null)==null,"isolated process required");
        try(var pool=mode.equals("purchase")?new PurchasePool(cfg):new HikariDataSource(cfg); var conn=pool.getConnection(); var sql=conn.createStatement()) {
            require(conn.getMetaData().getURL().startsWith("jdbc:h2:mem:"),"expected H2 memory only");
            f.set(null,pool);
            schema(sql);
            DogFightSettings.do_load();
            require(DogFightSettings.TICKET_ITEM_ID==4100283 && CObjectDB.LoadItem().getTemplate(4100283)!=null,"base ticket");
            boolean after=version.equals("after");
            switch(mode) {
                case "single" -> collision(sql,after,true);
                case "collision" -> collision(sql,after,false);
                case "purchase" -> purchase(sql,after);
                case "empty" -> empty(sql);
                case "manager" -> manager(sql,after);
                case "boot" -> boot(sql,after);
                default -> throw new AssertionError(mode);
            }
            System.out.println("PASS "+version+" "+mode);
        } finally { f.set(null,null); }
    }
    public static void main(String[] args) {
        try { run(args[0],args[1]); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
