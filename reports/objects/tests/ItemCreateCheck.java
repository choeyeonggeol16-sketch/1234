import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.templates.CEtcItem;

public final class ItemCreateCheck {
    public static void main(String[] args) {
        try {
            CWorld world = CWorld.getInstance();
            int start = world.objectCount();
            CEtcItem t = new CEtcItem();
            t.setItemId(41001);
            t.setBless(3);
            t.setName("factory");
            if (CObjectDB.CreateItem((CEtcItem)null) != null) throw new AssertionError();
            for (int turn=0; turn<4096; turn++) {
                CItem item = (turn&1)==0 ? CObjectDB.CreateItem(t) : CObjectDB.CreateItem(t,true);
                try {
                    assert world.findObject(item.getId()) == item && item.getId() > 0;
                    assert item.getItem() == t && item.getCount()==1 && item.getBless()==3;
                    assert item.isIdentified() == ((turn&1)!=0);
                    item.setEnchantLevel(-7);
                    item.setCount(92);
                    item.setChargeCount(14);
                    item.setKeyId(213);
                    item.setHotel_Town("Inn");
                    item.setPackage(true);
                    item.SetEndTimeMillis(1711560600175L);
                    item.getLastStatus().updateAll();
                    CItem copy = item.CopyDetachedImage(0,12,8);
                    assert copy!=item && copy.getId()==0 && copy.getCount()==12 && copy.getChargeCount()==8;
                    assert copy.getItem()==t && copy.getEnchantLevel()==-7 && copy.isPackage();
                    assert copy.GetEndTimeValue().equals(item.GetEndTimeValue());
                    assert copy.getKeyId()==213 && copy.getHotel_Town().equals("Inn");
                    copy.setCount(3);
                    copy.setChargeCount(1);
                    assert item.getCount()==92 && item.getChargeCount()==14 && item.getRecordingColumns()==0;
                    assert world.objectCount()==start+1;
                } finally {world.removeObject(item);}
            }
            assert world.objectCount()==start;
            System.out.println("PASS 4096 create, publish, detached copy and remove cycles, world count restored");
            System.exit(0);
        } catch(Throwable t) {t.printStackTrace(); System.exit(1);}
    }
}
