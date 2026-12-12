import java.sql.DriverManager;
import java.util.*;
import java.util.logging.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.item.pride.PrideLoadManager;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

public class PrideTest {
 static CWorld w=CWorld.getInstance();
 static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
 public static void main(String[] args) throws Exception {
   String url="jdbc:h2:mem:pride;MODE=MySQL;DB_CLOSE_DELAY=-1";
   try(var pool=new HikariDataSource(); var db=DriverManager.getConnection(url); var st=db.createStatement()){
     pool.setJdbcUrl(url);
     var f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");f.setAccessible(true);f.set(null,pool);
     st.execute("create table pride_items (object_id int primary key,target_object_id int,target_name varchar)");
     Logger.getLogger("l1j.server.server.storage.CacheD").setLevel(Level.OFF);
     Logger.getLogger("l1j.server.DatabaseFactory").setLevel(Level.OFF);
     Config.ALT_ITEM_DELETION_TYPE="off";CompanionClassInfo.do_load();
     var p=PrideLoadManager.getInstance();
     var cache=CacheD.getInstance();check(cache.drainBeforeOwnerShutdown(5000),"cache");
     var pc=new L1PcInstance();pc.setName("test");pc.setId(100);
     pc.SetPos(32768,32768,L1WorldMap.getInstance().findMap(0));
     var money=new L1ItemInstance(CObjectDB.GetItem(40308),2000000);money.setId(IdFactory.getInstance().nextId());
     pc.getInventory().loadItems(List.of(money),null);
     int start=w.objectCount();
     List<Integer> ids=new ArrayList<>();
     for(int i=0;i<=200;i++){
       p.on_kill(pc);
       var ground=w.findGroundInventory(32768,32768,(short)0);
       check(ground!=null&&ground.getSize()==1,"drop");
       var it=ground.GetFirstItemByClassID(4100205);
       int id=it.getId();
       check(p.get_pride(id)!=null,"metadata");
       if(i==200){
         ground.Pop(it);
         check(p.get_pride(id)!=null,"transfer");
         w.removeObject(it);
         check(p.get_pride(id)!=null,"offline identity");
       }else{
         ids.add(id);
         if(i%2==0)ground.clearItems();
         else check(ground.DeleteItemAmount(it)==1,"expiry");
         check(w.findObject(id)==null,"world");
       }
     }
     int previous=w.objectCount();
     pc.SetPos(-1,32768);
     try{p.on_kill(pc);}catch(IllegalStateException failure){
       if(Boolean.parseBoolean(args[0])||!failure.getMessage().startsWith("Ground tile unavailable"))throw failure;
     }
     int invalid=w.objectCount()-previous;
     check(cache.flushAll(5000),"drain");
     check(cache.shutdown(5000),"shutdown");
     long held=ids.stream().filter(i->p.get_pride(i)!=null).count();
     var r=st.executeQuery("select count(*) from pride_items");r.next();
     int rows=r.getInt(1)-1;
     System.out.printf("deleted=200 worldDelta=%d metadata=%d databaseExtra=%d invalidTileLeft=%d preservedTransfer=1%n",previous-start,held,rows-invalid,invalid);
     if(Boolean.parseBoolean(args[0]))check(held==0&&rows==0&&invalid==0&&w.objectCount()==start,"retirement");
   }finally{CIOThreadCallback.getInstance().shutdown();}
 }
}
