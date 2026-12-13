import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemFactory;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.storage.cached.CCachedItem.ItemSnapshot;
import l1j.server.server.templates.CEtcItem;
import static l1j.server.server.model.inventory.CUserInventory.*;

public final class ItemBindingCheck {
    private static final class Trace extends CItem {
        StringBuilder calls;
        LastStatus locked;
        private void note(char token) {
            if (calls == null) return;
            if (locked != null && !Thread.holdsLock(locked)) throw new AssertionError("missing status monitor");
            calls.append(token);
        }
        @Override public int getItemId() { note('i'); return super.getItemId(); }
        @Override public int getCount() { note('c'); return super.getCount(); }
        @Override public boolean isEquipped() { note('e'); return super.isEquipped(); }
        @Override public boolean isIdentified() { note('a'); return super.isIdentified(); }
        @Override public boolean isPackage() { note('p'); return super.isPackage(); }
        @Override public String getHotel_Town() { note('t'); return super.getHotel_Town(); }
        @Override public int get_durability() { note('d'); return super.get_durability(); }
        @Override public int getEnchantLevel() { note('n'); return super.getEnchantLevel(); }
        @Override public int getChargeCount() { note('q'); return super.getChargeCount(); }
        @Override public int getRemainingTime() { note('r'); return super.getRemainingTime(); }
        @Override public int getBless() { note('b'); return super.getBless(); }
        @Override public int getAttrEnchantLevel() { note('x'); return super.getAttrEnchantLevel(); }
        @Override public int getSpecialEnchant() { note('s'); return super.getSpecialEnchant(); }
        @Override public int get_bless_level() { note('l'); return super.get_bless_level(); }
        @Override public int get_bless_level2() { note('m'); return super.get_bless_level2(); }
        @Override public int get_item_level() { note('v'); return super.get_item_level(); }
    }
    static void order() {
        final String packed = "iceaptdnqrbxslmv", expanded = "ciendqarbxslmpvt";
        Trace item = new Trace();
        item.setCount(20);
        item.setItemId(100);
        item.setIdentified(true);
        item.calls = new StringBuilder();
        assert item.getRecordingColumns() == (COL_COUNT | COL_ITEMID);
        assert item.calls.toString().equals(packed) : item.calls;
        item.calls = null;
        CItemFactory.InitInventory(new ArrayList<>(List.of(item)));
        item.setChargeCount(4);
        item.calls = new StringBuilder();
        assert item.getRecordingColumns() == COL_CHARGE_COUNT;
        assert item.calls.toString().equals(packed) : item.calls;
        item.calls.setLength(0);
        item.locked = item.getLastStatus();
        assert item.getRecordingColumns() == COL_CHARGE_COUNT;
        assert item.calls.toString().equals(expanded) : item.calls;
        System.out.println("PASS fresh, compact and expanded getter order and expanded status lock");
    }
    static ItemSnapshot sample(int id, int owner, boolean withTime) {
        CEtcItem type = new CEtcItem();
        type.setItemId(15002);
        type.setName("표본" + owner);
        CItem item = new CItem(type, 17 + owner);
        item.setId(id);
        item.setEquipped(true);
        item.setIdentified(true);
        item.setEnchantLevel(-7);
        item.set_durability(45);
        item.setChargeCount(64 + owner);
        item.setRemainingTime(-149);
        item.setBless(73);
        item.setAttrEnchantLevel(17);
        item.setSpecialEnchant(0x80456789);
        item.setPackage(true);
        item.set_bless_level(56005);
        item.set_bless_level2(-40000);
        item.set_item_level(199);
        if (withTime) {
            item.setLastUsed(Timestamp.valueOf("2023-02-04 05:06:07.123456789"));
            item.setEndTime(Timestamp.valueOf("2041-04-08 12:08:09.987654321"));
        }
        item.setHotel_Town(withTime ? "여관" : null);
        return ItemSnapshot.capture(item, owner);
    }
    static void verify(Connection con, ItemSnapshot v, int equipped) throws Exception {
        Object[] fields = {v.id,v.itemId,v.ownerId,v.itemName,v.count,equipped,v.enchant,v.identified,
                v.durability,v.charge,v.remaining,ItemTime.toTimestamp(v.lastUsed),v.bless,v.attr,v.special,
                ItemTime.toTimestamp(v.endTime),v.pack,v.blessLevel,v.blessLevel2,v.itemLevel,v.hotelTown};
        try (var ps = con.prepareStatement("SELECT id,item_id,char_id,item_name,count,is_equipped,enchantlvl,is_id,"
                + "durability,charge_count,remaining_time,last_used,bless,attr_enchantlvl,special_enchant,end_time,"
                + "package,bless_level,bless_level2,item_level,Hotel_Town,buy_time FROM character_items WHERE id=?")) {
            ps.setInt(1, v.id);
            try (var rs = ps.executeQuery()) {
                assert rs.next();
                for (int i = 0; i < fields.length; i++)
                    assert Objects.equals(rs.getObject(1+i), fields[i]) : "field=" + i;
                assert rs.getTimestamp(22) != null;
                assert !rs.next();
            }
        }
    }
    interface Operation { void run() throws SQLException; }
    static void reject(Operation op) throws Exception {
        try { op.run(); throw new AssertionError("unexpected write"); }
        catch (SQLException expected) {}
    }
    static void sql() throws Exception {
        try (Connection con = DriverManager.getConnection("jdbc:h2:mem:binding;MODE=MySQL;NON_KEYWORDS=COUNT,PACKAGE")) {
            try (var stmt = con.createStatement()) {
                stmt.execute("create table character_items(id int primary key,char_id int,item_id int,item_name varchar(100),"
                        + "count int,is_id int,is_equipped int,enchantlvl int,durability int,charge_count int,remaining_time int,"
                        + "last_used timestamp(9),bless int,attr_enchantlvl int,end_time timestamp(9),package int,bless_level int,"
                        + "bless_level2 int,item_level int,Hotel_Town varchar(100),special_enchant int,buy_time timestamp)");
            }
            ItemSnapshot initial = sample(1001, 71, true);
            ItemSnapshot withoutTime = sample(1001, 71, false);
            ItemSnapshot next = sample(1001, 97, true);
            ItemSnapshot another = sample(1002, 99, false);
            CCachedItem.insertTradeSnapshot(con, initial);
            verify(con, initial, 0);
            reject(() -> CCachedItem.insertTradeSnapshot(con, next));
            reject(() -> CCachedItem.updateTradeSnapshot(con, next, 88));
            reject(() -> CCachedItem.updateWarehouseSnapshot(con, initial, initial.count + 1));
            verify(con, initial, 0);
            CCachedItem.updateEconomySnapshot(con, withoutTime, 71);
            verify(con, withoutTime, 1);
            CCachedItem.updateWarehouseSnapshot(con, initial, initial.count);
            verify(con, initial, 0);
            CCachedItem.updateTradeSnapshot(con, next, 71);
            verify(con, next, 0);
            CCachedItem.updateEconomySnapshot(con, withoutTime, 97);
            verify(con, withoutTime, 0);
            CCachedItem.storeSnapshot(con, initial);
            verify(con, initial, 0);
            CCachedItem.storeSnapshot(con, another);
            verify(con, another, 0);
            reject(() -> CCachedItem.storeSnapshot(con, next));
            verify(con, initial, 0);
            System.out.println("PASS INSERT/UPDATE 22 fields, timestamps and nulls, equipment, trade, owner and amount checks");
        }
    }
    public static void main(String[] args) throws Exception {
        order();
        sql();
    }
}
