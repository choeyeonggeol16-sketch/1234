package l1j.server.server.model.world.instance.inn;
import java.lang.ref.WeakReference;
import java.util.*;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.network.thread.CIOThreadCallback;

public class InnKeyTest {
 static List<WeakReference<L1PcInstance>> players=new ArrayList<>();
 static List<WeakReference<L1ItemInstance>> items=new ArrayList<>();
 static CWorld world=CWorld.getInstance();
 static int next(){return IdFactory.getInstance().nextId();}
 static L1ItemInstance make(int id){
   var item=new L1ItemInstance(CObjectDB.GetItem(InnHelper.INN_KEYID),1);
   item.setId(id);item.SetEndTimeMillis(System.currentTimeMillis()+3600000L);return item;
 }
 static L1PcInstance load(L1ItemInstance key){
   var pc=new L1PcInstance();pc.setId(next());pc.setName("guest"+pc.getId());
   pc.getInventory().loadItems(List.of(key),null);
   if(!InnRoom.hasUsableKey(pc)||key._cha!=pc||world.findObject(key.getId())!=key)throw new AssertionError("load");
   return pc;
 }
 static void logout(int id){
   var key=make(id);
   var pc=load(key);
   players.add(new WeakReference<>(pc));items.add(new WeakReference<>(key));
   pc.getInventory().clearItems();
   if(pc.getInventory().getSize()!=0)throw new AssertionError("inventory");
 }
 static void control() throws Exception {
   var ctor=InnMapInfo.class.getDeclaredConstructor();ctor.setAccessible(true);
   var info=ctor.newInstance();
   var room=InnRoom.reserve(info);
   if(room==null)throw new AssertionError("room");
   int id=next();
   room.finishRental(new int[]{id});
   logout(id);
   if(info.usageCount.get()!=1)throw new AssertionError("rental lost at logout");
   var replacement=make(id);
   var pc=load(replacement);
   if(info.usageCount.get()!=1)throw new AssertionError("rental lost at reentry");
   world.removeObject(replacement);
   if(info.usageCount.get()!=0)throw new AssertionError("destruction did not release room");
   pc.getInventory().clearItems();
 }
 public static void main(String[] args) throws Exception {
   try {
     CompanionClassInfo.do_load();
     InnHelper.USAGECOUNT=10;
     int start=world.objectCount();control();
     for(int i=0;i<200;i++)logout(next());
     for(int i=0;i<5;i++){System.gc();Thread.sleep(60);}
     long held=players.stream().filter(r->r.get()!=null).count(),keys=items.stream().filter(r->r.get()!=null).count();
     int left=world.objectCount()-start;
     System.out.printf("logouts=200 worldDelta=%d retainedPC=%d retainedKey=%d rentalReentryAndRemoval=OK%n",left,held,keys);
     if(Boolean.parseBoolean(args[0])&&(left!=0||held!=0||keys!=0))throw new AssertionError();
   }finally{CIOThreadCallback.getInstance().shutdown();}
 }
}
