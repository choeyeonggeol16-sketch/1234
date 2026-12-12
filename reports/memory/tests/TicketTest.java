import java.sql.DriverManager;
import java.util.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.character.combat.arena.dogfight.history.*;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.KeyValuePair;

public class TicketTest {
 static final CWorld w=CWorld.getInstance();
 static class Owner extends L1PcInstance{
   Inv inv=new Inv(this);
   @Override public CUserInventory getInventory(){return inv==null?super.getInventory():inv;}
 }
 static class Inv extends CUserInventory{
   boolean paid=false;
   Inv(Owner owner){super(owner);}
   @Override public boolean HaveItemByClassId(int id,int count){return id==40308 || super.HaveItemByClassId(id,count);}
   @Override public boolean DeleteItemInInventory(int id,int count){return paid;}
   @Override public synchronized void insertItem(L1ItemInstance it){addItemCountCache(it.getItemId(),it.getCount());}
   @Override public void updateItem(L1ItemInstance it){}
 }
 static void test(boolean fixed) throws Exception{
   int start=w.objectCount();
   var ctor=DogFightHistoryInfo.class.getDeclaredConstructor();ctor.setAccessible(true);
   var history=ctor.newInstance().set_ticket_price(10);
   var ticket=CObjectDB.LoadItem().create_dogfight_ticket(CObjectDB.GetItem(4100283),11000123,"local");
   var list=new ArrayList<DogFightTicketInfo>();
   list.add(DogFightTicketInfo.newInstance().set_template(ticket).set_corner_id(0).set_win_rate(1));
   var f=DogFightHistoryInfo.class.getDeclaredField("m_tickets_info");f.setAccessible(true);f.set(history,list);
   var pair=new ArrayList<KeyValuePair<Integer,Integer>>();pair.add(new KeyValuePair<>(0,1));
   var pc=new Owner();pc.setName("buyer");pc.setId(100);
   for(int i=0;i<200;i++)history.on_buy_ticket(pc,pair,10);
   int rejected=w.objectCount()-start;
   if(pc.inv.getSize()!=0||history.get_total_ticket_count()!=0)throw new AssertionError("refusal");
   pc.inv.paid=true;
   for(int i=0;i<200;i++)history.on_buy_ticket(pc,pair,10);
   var row=pc.inv.GetFirstItemByClassID(ticket.getItemId());
   if(row==null||row.getCount()!=200||history.get_total_ticket_count()!=200||w.findObject(row.getId())!=row)throw new AssertionError("count");
   pc.inv.clearItems();
   int left=w.objectCount()-start;
   System.out.printf("refusals=200 retainedOnRefusal=%d sold=200 retainedOnMerge=%d totalLeft=%d%n",rejected,left-rejected,left);
   if(fixed && (left!=0||rejected!=0))throw new AssertionError("world");
 }
 public static void main(String[] args) throws Exception{
   String url="jdbc:h2:mem:tickets;MODE=MySQL;DB_CLOSE_DELAY=-1";
   try(var pool=new HikariDataSource();var db=DriverManager.getConnection(url);var stmt=db.createStatement()){
     pool.setJdbcUrl(url);
     var f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");f.setAccessible(true);f.set(null,pool);
     stmt.execute("CREATE TABLE dogfight_history(game_number INT,winner_item_id INT,winner_dividend DOUBLE,ticket_price INT)");
     CompanionClassInfo.do_load();
     test(Boolean.parseBoolean(args[0]));
   }finally{CIOThreadCallback.getInstance().shutdown();}
 }
}
