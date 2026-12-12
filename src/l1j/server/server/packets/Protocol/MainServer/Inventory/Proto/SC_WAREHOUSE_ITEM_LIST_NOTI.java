package l1j.server.server.packets.Protocol.MainServer.Inventory.Proto;

import l1j.server.server.datatables.CObjectDB;
import java.io.UnsupportedEncodingException;
import java.util.ArrayDeque;
import java.util.LinkedList;
import java.util.List;

import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.inventory.warehouse.ClanWarehouse;
import l1j.server.server.model.inventory.warehouse.PrivateWarehouse;
import l1j.server.server.model.inventory.warehouse.SupplementaryService;
import l1j.server.server.model.inventory.warehouse.WarehouseManager;
import l1j.server.server.model.item.collection.CollectionItem;
import l1j.server.server.model.item.collection.CollectionSpell;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.templates.L1Item;

/**
 * 창고 아이템 목록 통지 (0x0408)
 */
public final class SC_WAREHOUSE_ITEM_LIST_NOTI extends ProtoPacket {

    private static final int WH_CHUNK_MAX_ITEMS = 40;
    private static final int WH_CHUNK_MAX_BYTES = 12 * 1024;

    private Integer checker;              // 1 int32
    private Integer count;                // 2 int32
    private eWarehouseType warehouseType; // 3 enum
    private Integer price;                // 4 int32
    private Integer warehouseSize;        // 5 int32
    private final List<WarehouseItemInfo> items = new LinkedList<>();   // 6 (라이브)
    private final List<byte[]> rawItems = new LinkedList<>();           // 6 (선인코딩)
    private Boolean serialLast;           // 7 bool

    private SC_WAREHOUSE_ITEM_LIST_NOTI() {}

    public static SC_WAREHOUSE_ITEM_LIST_NOTI newInstance() { return new SC_WAREHOUSE_ITEM_LIST_NOTI(); }

    public SC_WAREHOUSE_ITEM_LIST_NOTI set_checker(int v)         { checker = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI set_count(int v)           { count = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI set_warehouse_type(eWarehouseType v) { warehouseType = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI set_price(int v)           { price = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI set_warehouse_size(int v)  { warehouseSize = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI set_serial_last(boolean v) { serialLast = v; return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI add_item_list(WarehouseItemInfo v)   { items.add(v); return this; }
    public SC_WAREHOUSE_ITEM_LIST_NOTI add_encoded_item(byte[] encodedBody){ rawItems.add(encodedBody); return this; }

    @Override
    public int msgId() { return ProtoMsg.SC_WAREHOUSE_ITEM_LIST_NOTI; }

    @Override
    protected void body(ProtoWriter w) {
        if (checker != null)       w.int32(1, checker);
        if (count != null)         w.int32(2, count);
        if (warehouseType != null) w.enumV(3, warehouseType.toInt());
        if (price != null)         w.int32(4, price);
        if (warehouseSize != null) w.int32(5, warehouseSize);
        for (WarehouseItemInfo wi : items) {
            w.msg(6);
            wi.body(w);
            w.end();
        }
        for (byte[] raw : rawItems) {
            w.bytes(6, raw);   // tag+varint+len+body = msg(6)/end()와 바이트 동일
        }
        if (serialLast != null) w.bool(7, serialLast);
    }

    // ============================================================
    // 1) 혈맹 창고
    // ============================================================
    public static void send_user_pledge_warehouse_items(L1PcInstance pc, int npc_object_id){
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        final int clanId = pc == null ? 0 : pc.getClanid();
        if (client == null) return;
        final int generation = client.BeginWarehouseView(pc, npc_object_id, 5, 0, clanId);
        if (generation == 0) return;
        if (pc.getInventory().getSize() >= 180){
            SC_ServerMessage.send(pc, 263);
            return;
        }
        if (pc.getClanRank() == L1Clan.수련) {
            SC_ServerMessage.send(pc, 728);
            return;
        }
        L1Clan clan = pc.getClan();
        if(clan == null || pc.getClanid() == 0){
            pc.sendPackets("혈맹창고를 사용하려면 혈맹이 있어야 합니다.");
            return;
        }
        ClanWarehouse whouse = WarehouseManager.getInstance().getClanWarehouse(clan.getClanName());
        if (!whouse.ItemsLoaded() && !WarehouseManager.RequestClanLoadItems(pc, clan, whouse, npc_object_id, 5, generation, () -> {
            if (pc.getClan() == clan && client.IsPendingClanWarehouseLoad(pc, npc_object_id, 5, clanId, generation))
                send_user_pledge_warehouse_items(pc, npc_object_id);
        })) return;
        final long lease = client.AcquirePledgeWarehouseView(pc, whouse, npc_object_id, clanId, generation);
        if (lease == 0L) {
            pc.sendPackets("다른 혈맹원이 창고를 이용 중이거나 이전 창고 처리가 진행 중입니다. 잠시 후 이용해 주세요.");
            return;
        }
        boolean opened = false;
        try {
            final List<L1ItemInstance> items = whouse.GetItemsSnapshot();
            if (items.isEmpty()) {
                SC_NPCTalkReturn.send(pc, npc_object_id, "noitemret", null);
                return;
            }
            final int[] listed = sendWarehouseItemsChunked(client, pc, npc_object_id, items,
                    500, eWarehouseType.TRADE_RETRIEVE_PLEDGE, 5, generation);
            opened = listed != null && pc.getClan() == clan
                    && client.BindPledgeWarehouseView(pc, npc_object_id, clanId, whouse, lease, generation, listed);
        } finally {
            if (!opened) client.ReleasePledgeWarehouseView(whouse, lease);
        }
    }

    // ============================================================
    // 2) 부가 창고
    // ============================================================
    public static void send_user_supplementary_service(L1PcInstance pc, int npc_object_id){
        send_user_supplementary_service(pc, npc_object_id, false);
    }

    public static void send_user_supplementary_service(L1PcInstance pc, int npc_object_id, boolean adenShop){
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        if (client == null) return;
        final int generation = client.BeginWarehouseView(pc, npc_object_id, 20, 0, 0);
        if (generation == 0) return;
        if (!adenShop && pc.getInventory().getSize() >= 180){
            SC_ServerMessage.send(pc, 263);
            return;
        }
        SupplementaryService whouse = WarehouseManager.getInstance().getSupplementaryService(pc.getAccountName());
        if (!whouse.ItemsLoaded(pc.getWarehouseCacheLease()) && !WarehouseManager.RequestLoadItems(pc, whouse, generation, () -> {
            if (client.IsPendingWarehouseView(pc, npc_object_id, 20, generation))
                send_user_supplementary_service(pc, npc_object_id, adenShop);
        })) return;
        if (whouse.getSize() <= 0){
            SC_ServerMessage.send(pc, adenShop ? 1625 : 263);
            return;
        }
        if (pc.getInventory().getSize() >= 180){
            SC_ServerMessage.send(pc, 263);
            return;
        }
        final int[] listed = sendWarehouseItemsChunked(client, pc, npc_object_id, whouse.GetItemsSnapshot(),
                0x00, eWarehouseType.TRADE_RETRIEVE_CONTRACT, 20, generation);
        if (listed != null) client.BindWarehouseView(pc, npc_object_id, 20, 0, 0, generation, listed);
    }

    // ============================================================
    // 3) 개인 창고
    // ============================================================
    public static void send_user_warehouse_items(L1PcInstance pc, int npc_object_id){
        final CUserSocket client = pc == null ? null : pc.getNetConnection();
        if (client == null) return;
        final int generation = client.BeginWarehouseView(pc, npc_object_id, 3, 0, 0);
        if (generation == 0) {
            // Password-protected accounts must use the existing CS_WarehouseControl authentication.
            if (client.IsWarehouseNpcInRange(pc, npc_object_id)
                    && !client.getAccount().isGamePasswordChanging()
                    && client.getAccount().getGamePassword() != 0) SC_ServerMessage.send(pc, 835);
            return;
        }
        if (pc.getInventory().getSize() >= 180){
            SC_ServerMessage.send(pc, 263);
            return;
        }
        PrivateWarehouse whouse = WarehouseManager.getInstance().getPrivateWarehouse(pc.getAccountName());
        if (!whouse.ItemsLoaded(pc.getWarehouseCacheLease()) && !WarehouseManager.RequestLoadItems(pc, whouse, generation, () -> {
            if (client.IsPendingWarehouseView(pc, npc_object_id, 3, generation))
                send_user_warehouse_items(pc, npc_object_id);
        })) return;
        if(whouse.getSize() <= 0){
            SC_NPCTalkReturn.send(pc, npc_object_id, "noitemret", null);
            return;
        }
        final int[] listed = sendWarehouseItemsChunked(client, pc, npc_object_id, whouse.GetItemsSnapshot(),
                300, eWarehouseType.TRADE_RETRIEVE, 3, generation);
        if (listed != null) client.BindWarehouseView(pc, npc_object_id, 3, 0, 0, generation, listed);
    }

    // ============================================================
    // 청크 전송 
    // ============================================================
    private static int[] sendWarehouseItemsChunked(CUserSocket client, L1PcInstance pc, int npc_object_id,
            List<L1ItemInstance> items, int price, eWarehouseType type, int kind, int generation){
        if (pc == null || items == null || items.isEmpty()
                || !client.IsPendingWarehouseView(pc, npc_object_id, kind, generation)) return null;

        final int totalSize = items.size();
        final int[] listedItemIds = new int[totalSize];
        int listed = 0;
        int count = 0;
        // Stage one complete row so a chunk boundary never rereads a mutable item.
        try (ProtoWriter chunk = ProtoWriter.borrow(); ProtoWriter row = ProtoWriter.borrow()) {
            for (L1ItemInstance item : items) {
                if (item == null || item.getItem() == null) continue;
                row.rewindBody(0);
                final int objectId = item.getId();
                try {
                    row.msg(6);
                    ItemInfo.writeWarehouseBody(row, item, objectId);
                    row.end();
                } catch (RuntimeException failure) {
                    System.err.println("[WH] Item display failed: pc=" + pc.getName() + " objId=" + objectId);
                    continue;
                }

                if (count > 0 && (count >= WH_CHUNK_MAX_ITEMS
                        || (long) chunk.length() + row.length() >= WH_CHUNK_MAX_BYTES)) {
                    if (!sendWarehouseViewChunk(client, pc, npc_object_id, price, totalSize, type, kind,
                            generation, chunk, count, false)) return null;
                    chunk.rewindBody(0);
                    count = 0;
                }
                listedItemIds[listed++] = objectId;
                if (row.length() >= WH_CHUNK_MAX_BYTES) {
                    if (!sendWarehouseViewChunk(client, pc, npc_object_id, price, totalSize, type, kind,
                            generation, row, 1, false)) return null;
                } else {
                    chunk.appendBody(row);
                    count++;
                }
            }
            if (listed == 0) return null;
            // An oversized last row is followed by the protocol's empty final chunk.
            return sendWarehouseViewChunk(client, pc, npc_object_id, price, totalSize, type, kind,
                    generation, chunk, count, true) ? listedItemIds : null;
        }
    }

    private static boolean sendWarehouseViewChunk(CUserSocket client, L1PcInstance pc, int checker,
            int price, int totalSize, eWarehouseType type, int kind, int generation,
            ProtoWriter rows, int count, boolean last) {
        if (!client.IsPendingWarehouseView(pc, checker, kind, generation)) return false;
        ProtoWriter frame = Proto.begin(client, ProtoMsg.SC_WAREHOUSE_ITEM_LIST_NOTI, Proto.capacityBound(128L + rows.length()));
        if (frame == null) return false;
        try {
            frame.int32(1, checker).int32(2, count);
            if (type != null) frame.enumV(3, type.toInt());
            frame.int32(4, price).int32(5, totalSize);
            frame.appendBody(rows);
            frame.bool(7, last);
            return Proto.commit(frame);
        } finally {
            Proto.abort(frame);
        }
    }

    public static boolean sendEncodedChunk(CUserSocket client, int checker, int price, int totalSize,
            eWarehouseType type, byte[][] bodies, int count, boolean last) {
        if (count < 0 || (count > 0 && (bodies == null || count > bodies.length)))
            throw new IllegalArgumentException("Invalid warehouse chunk range");
        long capacity = 128L;
        for (int i = 0; i < count; i++) capacity += 1L + ProtoWriter.varintLenOf(bodies[i].length) + bodies[i].length;
        return sendMeasuredChunk(client, checker, price, totalSize, type, bodies, count, capacity, last);
    }

    private static boolean sendMeasuredChunk(CUserSocket client, int checker, int price, int totalSize,
            eWarehouseType type, byte[][] bodies, int count, long capacity, boolean last) {
        ProtoWriter writer = Proto.begin(client, ProtoMsg.SC_WAREHOUSE_ITEM_LIST_NOTI, Proto.capacityBound(capacity));
        if (writer == null) return false;
        try {
            writer.int32(1, checker).int32(2, count);
            if (type != null) writer.enumV(3, type.toInt());
            writer.int32(4, price).int32(5, totalSize);
            for (int i = 0; i < count; i++) writer.bytes(6, bodies[i]);
            writer.bool(7, last);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    // ============================================================
    // CT / 디스플레이 생성
    // ============================================================
    public static SC_WAREHOUSE_ITEM_LIST_NOTI create_ct_sp_info(ArrayDeque<CollectionSpell> spQ){
        SC_WAREHOUSE_ITEM_LIST_NOTI noti = newInstance();
        noti.set_checker(1);
        int real_size = 0;

        // Preserve the per-list ID sequence, including empty lists, without publishing a preview.
        L1Item template = CObjectDB.GetItem(40005);
        int displayId = template == null ? 0 : IdFactory.getInstance().nextId();
        if (spQ != null && !spQ.isEmpty()) {
            if (template == null) throw new IllegalStateException("Missing spell display template 40005");
            L1ItemInstance item = new L1ItemInstance(template);
            item.setId(displayId);
            item.setBless(template.getType2());
            item.setIdentified(true);
            while(!spQ.isEmpty()){
                CollectionSpell ct_spell = spQ.poll();
                try {
                    ItemInfo iInfo = ItemInfo.newInstance(item, template.getUseType(),
                            ct_spell.name.getBytes("MS949"), item.getBless());
                    iInfo.set_icon_id(ct_spell.xicon);
                    WarehouseItemInfo wInfo = WarehouseItemInfo.newInstance()
                            .set_index(item.getId())
                            .set_item_info(iInfo);
                    noti.add_item_list(wInfo);
                    ++real_size;
                } catch (UnsupportedEncodingException e) {
                    e.printStackTrace();
                }
            }
        }
        noti.set_count(real_size).set_price(0).set_serial_last(true)
            .set_warehouse_size(real_size).set_warehouse_type(eWarehouseType.TRADE_RETRIEVE_PLEDGE);
        return noti;
    }

    public static SC_WAREHOUSE_ITEM_LIST_NOTI create_ct_item_info(ArrayDeque<CollectionItem> itemQ){
        SC_WAREHOUSE_ITEM_LIST_NOTI noti = newInstance();
        noti.set_checker(1);
        int real_size = 0;

        if(itemQ != null){
            while(!itemQ.isEmpty()){
                CollectionItem ct_item = itemQ.poll();
                L1Item temp = ct_item.item;
                L1ItemInstance item = new L1ItemInstance();
                item.setItem(temp);
                item.setId(ct_item.id);
                item.setBless(ct_item.bless);
                item.setIdentified(ct_item.iden != 0);
                item.setCount(ct_item.count);
                temp.setGfxId(temp.getGfxId());
                try {
                    ItemInfo iInfo = ItemInfo.newInstance(item, temp.getUseType(),
                            ct_item.toString().getBytes("MS949"), item.getBless());
                    WarehouseItemInfo wInfo = WarehouseItemInfo.newInstance()
                            .set_index(item.getId())
                            .set_item_info(iInfo);
                    noti.add_item_list(wInfo);
                    ++real_size;
                } catch (UnsupportedEncodingException e) {
                    e.printStackTrace();
                }
            }
        }
        noti.set_count(real_size).set_price(0).set_serial_last(true)
            .set_warehouse_size(real_size).set_warehouse_type(eWarehouseType.TRADE_RETRIEVE_PLEDGE);
        return noti;
    }

    public static SC_WAREHOUSE_ITEM_LIST_NOTI newDisplayInstance(int object_id, int index, int start, int count, boolean is_serial_last){
        SC_WAREHOUSE_ITEM_LIST_NOTI noti = newInstance();
        noti.set_checker(object_id);
        int real_size = 0;
        for(int i=0; i<count; ++i){
            L1Item temp = CObjectDB.LoadItem().getTemplate(40005);
            L1ItemInstance item = new L1ItemInstance();
            int real_number = start + i;
            int real_index = index + i;
            item.setId(real_index);
            item.setItem(temp);
            item.setBless(temp.getBless());
            item.setIdentified(false);
            item.setCount(real_number);
            temp.setGfxId(real_number);
            temp.setName(String.valueOf(real_number));
            temp.setNameId(String.valueOf(real_number));

            ItemInfo iInfo = ItemInfo.newInstance(item);
            WarehouseItemInfo wInfo = WarehouseItemInfo.newInstance()
                    .set_index(real_index)
                    .set_item_info(iInfo);
            noti.add_item_list(wInfo);
            ++real_size;
        }
        noti.set_count(real_size).set_price(300).set_serial_last(is_serial_last)
            .set_warehouse_size(real_size).set_warehouse_type(eWarehouseType.TRADE_RETRIEVE);
        return noti;
    }

    // ============================================================
    // 서브메시지
    // ============================================================
    public static final class WarehouseItemInfo {
        private Integer index;          // 1 int32
        private ItemInfo itemInfo;      // 2 message
        private byte[] rawItemBody;     // 2 (선인코딩)

        private WarehouseItemInfo() {}
        public static WarehouseItemInfo newInstance() { return new WarehouseItemInfo(); }

        public WarehouseItemInfo set_index(int v)              { index = v; return this; }
        public WarehouseItemInfo set_item_info(ItemInfo v)     { itemInfo = v; return this; }

        void body(ProtoWriter w) {
            if (index != null) w.int32(1, index);
            if (itemInfo != null) {
                w.msg(2);
                itemInfo.body(w);
                w.end();
            } else if (rawItemBody != null) {
                w.bytes(2, rawItemBody);
            }
        }

        /** 전체 본문 선인코딩 — 청킹 측정/재사용용 */
        public byte[] encodeBody() {
            try (ProtoWriter w = ProtoWriter.borrow()) {
                body(w);
                return w.bodyBytes();
            }
        }
    }

    public enum eWarehouseType{
        TRADE_RETRIEVE(3),
        TRADE_RETRIEVE_PLEDGE(5),
        TRADE_RETRIEVE_ELVEN(9),
        TRADE_RETRIEVE_CHAR(18),
        TRADE_RETRIEVE_CONTRACT(20);
        private final int value;
        eWarehouseType(int val){ value = val; }
        public int toInt(){ return value; }
        public static eWarehouseType fromInt(int i){
            switch(i){
            case 3:  return TRADE_RETRIEVE;
            case 5:  return TRADE_RETRIEVE_PLEDGE;
            case 9:  return TRADE_RETRIEVE_ELVEN;
            case 18: return TRADE_RETRIEVE_CHAR;
            case 20: return TRADE_RETRIEVE_CONTRACT;
            default: return null;
            }
        }
    }


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, long presentMask, int checker, int count, eWarehouseType warehouseType, int price, int warehouseSize, List<WarehouseItemInfo> items, List<byte[]> rawItems, boolean serialLast) {
        if ((presentMask & (1L << 0)) != 0) w.int32(1, checker);
            if ((presentMask & (1L << 1)) != 0) w.int32(2, count);
            if (warehouseType != null) w.enumV(3, warehouseType.toInt());
            if ((presentMask & (1L << 2)) != 0) w.int32(4, price);
            if ((presentMask & (1L << 3)) != 0) w.int32(5, warehouseSize);
            for (WarehouseItemInfo wi : items) {
                w.msg(6);
                wi.body(w);
                w.end();
            }
            for (byte[] raw : rawItems) {
                w.bytes(6, raw);
            }
            if ((presentMask & (1L << 4)) != 0) w.bool(7, serialLast);
    }

    public static boolean sendFields(L1PcInstance recipient, long presentMask, int checker, int count, eWarehouseType warehouseType, int price, int warehouseSize, List<WarehouseItemInfo> items, List<byte[]> rawItems, boolean serialLast) {
        return sendFields(
                recipient == null ? null : recipient.getNetConnection(), presentMask, checker, count, warehouseType, price,
                warehouseSize, items, rawItems, serialLast);
    }

    public static boolean sendFields(CUserSocket recipient, long presentMask, int checker, int count, eWarehouseType warehouseType, int price, int warehouseSize, List<WarehouseItemInfo> items, List<byte[]> rawItems, boolean serialLast) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_WAREHOUSE_ITEM_LIST_NOTI, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, presentMask, checker, count, warehouseType, price, warehouseSize, items, rawItems, serialLast);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(long presentMask, int checker, int count, eWarehouseType warehouseType, int price, int warehouseSize, List<WarehouseItemInfo> items, List<byte[]> rawItems, boolean serialLast) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, presentMask, checker, count, warehouseType, price, warehouseSize, items, rawItems, serialLast);
        return writer.finishWithTrailer(ProtoMsg.SC_WAREHOUSE_ITEM_LIST_NOTI);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        long proto102_present = 0L;
        int proto102_checker = 0;
        int proto102_count = 0;
        eWarehouseType proto102_warehouseType = null;
        int proto102_price = 0;
        int proto102_warehouseSize = 0;
        List<WarehouseItemInfo> proto102_items = new LinkedList<>();
        List<byte[]> proto102_rawItems = new LinkedList<>();
        boolean proto102_serialLast = false;


        return sendFields(
                protoRecipient, proto102_present, proto102_checker, proto102_count, proto102_warehouseType, proto102_price,
                proto102_warehouseSize, proto102_items, proto102_rawItems, proto102_serialLast);
    }

    public static boolean sendNewInstance(CUserSocket protoRecipient) {
        return sendCtor(protoRecipient);
    }

    public static boolean sendNewInstance(L1PcInstance protoRecipient) {
        return sendNewInstance(protoRecipient == null ? null : protoRecipient.getNetConnection());
    }
    public static boolean sendConstructed(CUserSocket protoRecipient) { return sendCtor(protoRecipient); }

    public static boolean sendConstructed(L1PcInstance protoRecipient) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection()); }

}
