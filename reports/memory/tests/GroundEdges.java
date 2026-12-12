import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.L1GroundInventory;
import l1j.server.server.model.map.L1WorldMap;

public class GroundEdges {
    static final CWorld world = CWorld.getInstance();
    static final L1Location loc = new L1Location(32768,32768,0);
    static L1GroundInventory tile() {
        return world.findGroundInventory(loc.getX(),loc.getY(),(short)0);
    }
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    static L1ItemInstance give(int enchant) {
        return L1GroundInventory.dropNewItem(loc,CObjectDB.GetItem(40308),2,enchant);
    }
    public static void main(String[] args) throws Exception {
        CompanionClassInfo.do_load();
        int start = world.objectCount();
        Config.ALT_ITEM_DELETION_TYPE = "off";
        var reserved = give(0);
        Object receipt = new Object();
        check(reserved.reserveGroundPickup(receipt));
        var free = give(0);
        check(reserved != free && reserved.getCount() == 2);
        check(give(0)==free && free.getCount()==4);
        reserved.releaseGroundPickup(receipt);
        tile().clearItems();
        var claimed = give(0);
        claimed.startItemOwnerTimerForOfflinePlayer(12345);
        free = give(0);
        check(free != claimed && claimed.getCount()==2 && give(0)==free && free.getCount()==4);
        tile().clearItems();
        var enchanted = give(4);
        check(give(4)==enchanted && enchanted.getEnchantLevel()==4 && enchanted.getCount()==4);
        check(give(0)!=enchanted && tile().getSize()==2);
        tile().clearItems();
        var lamp = CObjectDB.GetItem(40005);
        var ordinary = L1GroundInventory.dropNewItem(loc,lamp,1,0);
        var raid = L1GroundInventory.dropRaidReward(loc,lamp,1);
        check(ordinary.getRemainingTime()==L1ItemInstance.GetInitialRemainingTime(lamp));
        check(raid.getRemainingTime()==0 && raid.getChargeCount()==0);
        System.out.println("fuel normal="+ordinary.getRemainingTime()+" raid="+raid.getRemainingTime());
        tile().clearItems();
        var treasure = CObjectDB.GetItem(810010);
        var a = L1GroundInventory.dropNewItem(loc,treasure,1,0);
        var b = L1GroundInventory.dropNewItem(loc,treasure,1,0);
        check(a==b && a.getCount()==2 && tile().getSize()==1);
        tile().clearItems();
        check(L1GroundInventory.dropNewItem(new L1Location(1,1,0),treasure,1,0)==null);
        check(world.objectCount()==start && tile()==null);
        System.out.println("reservation, owner, enchant, raid, fantasy, bounds OK");
        Config.ALT_ITEM_DELETION_TYPE = "auto";
        Config.ALT_ITEM_DELETION_TIME = 1;
        var timers = l1j.server.server.model.network.thread.CIOThreadCallback.getInstance();
        try {
            var timed = give(0);
            check(timed != null && give(0) == timed && timed.getCount()==4);
            tile().clearItems();
            check(world.objectCount()==start && tile()==null);
            System.out.println("live timer registration and merge OK");
        } finally {
            timers.shutdown();
        }
        try {
            give(0);
            throw new AssertionError("timer accepted after shutdown");
        } catch (java.util.concurrent.RejectedExecutionException expected) {
            check(tile()==null && world.objectCount()==start);
            System.out.println("timer rejection rolled back, no tile and no registered object");
        }
    }
}
