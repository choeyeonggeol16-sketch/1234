import java.util.*;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.packets.Protocol.MainServer.Proto.CS_CRAFT_MAKE_REQ;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoReader;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftInputItemSlotInfo;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftInputItemSlotInfo.TemporaryRemovedItemInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputItem;
import l1j.server.server.templates.CEtcItem;

/** Verify slot selection and release without writing a database or starting a session. */
public final class CraftSlotCheck {
    static int assertions;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("check "+(assertions+1));
        assertions++;
    }

    static final class Inventory extends CInventory {
        final List<Integer> debits = new ArrayList<>();
        void add(CItem item) { _items.Push(item); }
        @Override public synchronized int DeleteItemAmount(CItem item, int count) {
            check(_items.Have(item) && count>0 && count<=item.getCount());
            debits.add(item.getId());
            debits.add(count);
            item.setCount(item.getCount()-count);
            return count;
        }
    }
    static CItem item(int id, int description, int count, boolean stackable) {
        var template=new CEtcItem();
        template.setItemId(1000+id);
        template.setItemDescId(description);
        template.set_stackable(stackable);
        var item=new CItem(template,count);
        item.setId(id);
        item.setBless(1);
        item.setEnchantLevel(6);
        item.setAttrEnchantLevel(CItem.calculateElementalEnchant(2,3));
        return item;
    }
    static CraftInputItemSlotInfo slot(int number, int description, int count) throws Exception {
        byte[] bytes={8,(byte)number,16,(byte)description,24,(byte)count,32,6,40,2,48,3,56,1};
        var method=CS_CRAFT_MAKE_REQ.class.getDeclaredMethod("parseSlot",ProtoReader.class);
        method.setAccessible(true);
        var s=(CraftInputItemSlotInfo)method.invoke(null,new ProtoReader(bytes,0,bytes.length));
        check(s.get_input_slot_no()==number && s.get_item_name_id()==description && s.get_count()==count);
        return s;
    }
    static void stagedRows() throws Exception {
        var inventory=new Inventory();
        var a=item(1,10,1,false);
        var b=item(2,11,9,true);
        var c=item(3,10,1,false);
        var d=item(4,10,1,false);
        var wrong=item(5,10,1,false);
        wrong.setBless(2);
        for(int i=6;i<=13;i++) inventory.add(item(i,12,1,false));
        for(var row:List.of(wrong,a,b,c,d)) inventory.add(row);
        var entry=new TemporaryRemovedItemInstance(a,1);
        check(entry.item==a && entry.count==1);
        var pair=slot(1,10,2);
        var stack=slot(2,11,4);
        var single=slot(3,10,1);
        var missing=slot(4,19,1);
        check(pair.isInput(a) && !pair.isInput(wrong) && !pair.isInput(b));
        var slots=new LinkedList<>(List.of(pair,stack,single,missing));
        check(inventory.fillCraftInputItem(slots)==3);
        check(pair.hasRemoved() && stack.hasRemoved() && single.hasRemoved() && !missing.hasRemoved());
        for(var s:slots) s.clearRemoved();
        check(!pair.hasRemoved() && !stack.hasRemoved() && !single.hasRemoved() && inventory.debits.isEmpty());
        check(inventory.fillCraftInputItem(slots)==3);
        pair.doRemoved(inventory);
        stack.doRemoved(inventory);
        single.doRemoved(inventory);
        check(inventory.debits.equals(List.of(1,1,3,1,2,4,4,1)));
        check(!pair.hasRemoved() && !stack.hasRemoved() && !single.hasRemoved() && b.getCount()==5);
        pair.doRemoved(inventory);
        check(inventory.debits.size()==8);
        stack.addTemporaryRemovedItems(b,4);
        b.setCount(2);
        stack.doRemoved(inventory);
        check(b.getCount()==0 && !stack.hasRemoved() && inventory.debits.getLast()==2);
        System.out.println("PASS craft staged rows, cancellation, duplicate descriptions, debit order="+inventory.debits);
    }
    static void inheritance() throws Exception {
        var source=slot(1,10,1);
        var secondary=slot(2,11,1);
        var first=item(20,10,1,false);
        var second=item(21,10,1,false);
        second.setEnchantLevel(8);
        var other=item(22,11,1,false);
        other.setAttrEnchantLevel(14);
        source.recordConsumption(first);
        source.recordConsumption(second);
        secondary.recordConsumption(other);
        check(source.consumedItem()==first);
        var output=new CraftOutputItem();
        output.set_nameId(10);
        output.set_inheritEnchantFrom(10);
        output.set_inheritElementalEnchantFrom(11);
        var inherit=CS_CRAFT_MAKE_REQ.class.getDeclaredMethod("applyInheritance",
                CItem.class,CraftOutputItem.class,List.class);
        inherit.setAccessible(true);
        var reward=new CItem();
        var slots=List.of(source,secondary);
        inherit.invoke(null,reward,output,slots);
        check(reward.getEnchantLevel()==6 && reward.getAttrEnchantLevel()==14);
        source.resetConsumedItem();
        secondary.resetConsumedItem();
        check(source.consumedItem()==null && secondary.consumedItem()==null);
        source.recordConsumption(second);
        inherit.invoke(null,reward,output,slots);
        check(reward.getEnchantLevel()==8 && reward.getAttrEnchantLevel()==8);
        source.resetConsumedItem();
        System.out.println("PASS craft parse, first consumption, reset, explicit and fallback inheritance");
    }
    public static void main(String[] args) throws Exception {
        stagedRows();
        inheritance();
        System.out.println("PASS craft assertions="+assertions);
    }
}
