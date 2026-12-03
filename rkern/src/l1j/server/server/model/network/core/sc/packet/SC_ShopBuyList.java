package l1j.server.server.model.network.core.sc.packet;


import l1j.server.server.model.shop.NpcShopView;
import java.util.List;

import l1j.server.server.Opcodes;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.shop.L1AssessedItem;
import l1j.server.server.model.shop.CBuySell;

public final class SC_ShopBuyList {

    private SC_ShopBuyList() {}

    public static boolean send(int objid, L1PcInstance pc) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;

        final CWorldObject object = CWorld.getInstance().findObject(objid);
        if (!(object instanceof L1NpcInstance)) {
            throw new IllegalArgumentException(String.format(
                    "알 수 없는 오브젝트가 상점 구매목록으로 전송되었습니다.[objectid : %d, CWorldObject : %d]",
                    objid, object == null ? 0 : object.getL1Type()));
        }
        final L1NpcInstance npc = (L1NpcInstance) object;
        final int npcId = npc.getNpcTemplate().get_npcId();
        if (npcId == 7320055) return false;
        final CBuySell shop = ShopTable.getInstance().get(npcId);
        if (shop == null) {
            SC_NoSell.send(pc, npc);
            throw new IllegalArgumentException(
                    String.format("판매 샵을 찾을 수 없습니다.[npcid : %d]", npcId));
        }

        final List<L1AssessedItem> assessedItems = shop.assessItems(pc.getInventory());
        int count = 0;
        if (assessedItems != null) {
            for (int i = 0, n = assessedItems.size(); i < n; ++i) {
                if (assessedItems.get(i) != null) ++count;
            }
        }
        if (count == 0) SC_NoSell.send(pc, npc);
        if (count > 65535) return false;
        final int[] itemData = new int[count << 1];
        final int[] saleIds = new int[count];
        if (assessedItems != null) {
            int offset = 0;
            for (int i = 0, n = assessedItems.size(); i < n; ++i) {
                final L1AssessedItem item = assessedItems.get(i);
                if (item == null) continue;
                saleIds[offset >>> 1] = item.getTargetId();
                itemData[offset++] = item.getTargetId();
                itemData[offset++] = item.getAssessedPrice();
            }
        }

        int adenDesc = 0x07;
         if (npcId == 7000077) {
            adenDesc = 14921;
        }

        final long needed = 11L + (long) count * 8L;
        if (needed > Integer.MAX_VALUE) return false;
        final NpcShopView view = NpcShopView.sale(connection, pc, npc, shop, saleIds);
        final CIOFrame frame = connection.beginDirectFrame((int) needed);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_SELL_LIST);
            buffer.writeD(objid);
            buffer.writeH(count);
            for (int i = 0; i < itemData.length; i += 2) {
                buffer.writeD(itemData[i]);
                buffer.writeD(itemData[i + 1]);
            }
            buffer.writeH(adenDesc);
            committed = connection.commitDirectFrame(frame);
            if (committed) connection.publishNpcShopView(pc, view);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
