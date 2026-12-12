import java.lang.reflect.*;
import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;

public class ProtectionTest {
 static class Player extends L1PcInstance{
   CUserInventory inv=new CUserInventory(this) {
     @Override public int DeleteItemAmount(L1ItemInstance it,int n){
       if(fail)throw new IllegalStateException("synthetic delete interruption");
       return n;
     }
   };
   boolean fail;
   @Override public CUserInventory getInventory(){return inv==null?super.getInventory():inv;}
 }
 public static void main(String[] args)throws Exception {
   try {
     CompanionClassInfo.do_load();Config.ALT_ITEM_DELETION_TYPE="off";Config.MAX_NPC_ITEM=1000;
     var w=CWorld.getInstance();int start=w.objectCount();
     var pc=new Player();pc.setId(123);pc.setName("player");
     pc.SetPos(32768,32768,L1WorldMap.getInstance().findMap(0));
     var drop=L1PcInstance.class.getDeclaredMethod("dropProtectionItem",L1ItemInstance.class,int.class,String.class);
     drop.setAccessible(true);
     var src=new L1ItemInstance(CObjectDB.GetItem(4100122));
     int merges=0;
     for(int id:new int[]{3000122,4100120,4100119,738,739,592248}){
       for(int i=0;i<50;i++)drop.invoke(pc,src,id,"test");
       var tile=w.findGroundInventory(32768,32768,(short)0);
       int amount=0;
       for(var it:tile.getItems()){
         if(it.getItemId()!=id||w.findObject(it.getId())!=it)throw new AssertionError("identity");
         amount+=it.getCount();
       }
       if(amount!=50)throw new AssertionError("drop amount "+amount);
       merges+=amount-tile.getSize();
       tile.clearItems();
     }
     int left=w.objectCount()-start;pc.fail=true;
     for(int i=0;i<100;i++){
       try{drop.invoke(pc,src,4100120,"test");throw new AssertionError("delete");}
       catch(InvocationTargetException failure){if(!(failure.getCause() instanceof IllegalStateException))throw failure;}
     }
     int rejected=w.objectCount()-start-left;
     System.out.printf("drops=300 merges=%d retainedAfterClear=%d interrupted=100 heldOnInterruption=%d%n",merges,left,rejected);
     if(Boolean.parseBoolean(args[0]) && (left!=0||rejected!=0))throw new AssertionError("held");
   }finally{CIOThreadCallback.getInstance().shutdown();}
 }
}
