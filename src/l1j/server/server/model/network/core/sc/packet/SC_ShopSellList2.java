// 운영자용 상점에서 구매할 수 있는 물품 목록을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;
import java.util.List;

import l1j.server.server.Opcodes;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CTaxCalculator;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.assembly.CItemAssemblerSendToCLNT;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.shop.CBuySell;
import l1j.server.server.model.shop.NpcShopView;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.templates.CShopItem;

public final class SC_ShopSellList2 {
    private static final Charset MS949 = Charset.forName("MS949");
    private static final int DEFAULT_NPC_ID = 8;
    private static final int CHECK_PACKET_ID = 8626;

    private SC_ShopSellList2() {}

    public static boolean send(User gm) {
        if (gm == null) return false;
        final CUserSocket client = gm.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;

        final CBuySell shop = ShopTable.getInstance().get(DEFAULT_NPC_ID);
        final List<CShopItem> list = shop == null ? null : shop.getSellingItems();
        final int limit = list == null ? 0 : list.size();
        final CShopItem[] offers = new CShopItem[limit];
        final int[] integers = new int[limit * 4];
        final String[] names = new String[limit];
        final byte[][] statuses = new byte[limit][];
        final CItem dummy = limit == 0 ? null : new CItem();
        int count = 0;
        long wire = 11;
        final CTaxCalculator taxes = new CTaxCalculator(shop == null ? 0 : shop.getNpcId());
        for (int i = 0; i < limit; ++i) {
            final CShopItem shopItem = list.get(i);
            if (!shop.canOffer(shopItem, gm)) continue;
            final int price = shop.checkoutPrice(shopItem, taxes);
            if (price < 0) continue;
            final CItemConstInfo item = shopItem.getItem();
            int gfxId;
            try { gfxId = item.getGfxId(); } catch (Exception ignored) { gfxId = 0; }
            final String itemName = shopItem.getPackCount() > 1
                    ? item.getName() + " (" + shopItem.getPackCount() + ")" : item.getName();
            final int useType = Math.max(0, item.getUseType());
            byte[] status = null;
            final CItemConstInfo template = CObjectDB.GetItem(item.getItemId());
            if (template != null) {
                dummy.setItem(template);
                dummy.setEnchantLevel(shopItem.getEnchant());
                status = CItemAssemblerSendToCLNT.AssembleShopStatus(dummy);
            }
            if (status == null) status = new byte[0];
            if (status.length > 255) return false;
            final long next = wire + 16L + itemName.getBytes(MS949).length + status.length;
            if (next > Integer.MAX_VALUE || count >= 65535) return false;
            wire = next;
            final int j = count << 2;
            integers[j] = i;
            offers[i] = shopItem;
            integers[j + 1] = gfxId;
            integers[j + 2] = price;
            integers[j + 3] = useType;
            names[count] = itemName;
            statuses[count++] = status;
        }
        final NpcShopView view = shop != null
                ? NpcShopView.gmSearch(connection, gm, CHECK_PACKET_ID, shop, offers) : null;
        final CIOFrame frame = connection.beginDirectFrame((int) wire);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BUY_LIST);
            buffer.writeD(CHECK_PACKET_ID);
            buffer.writeH(count);
            for (int i = 0; i < count; ++i) {
                final int j = i << 2;
                buffer.writeD(integers[j]);
                buffer.writeH(integers[j + 1]);
                buffer.writeD(integers[j + 2]);
                buffer.writeS(names[i]);
                buffer.writeD(integers[j + 3]);
                buffer.writeC(statuses[i].length);
                buffer.writeByte(statuses[i]);
            }
            buffer.writeH(0x07);
            committed = connection.commitDirectFrame(frame);
            if (committed) connection.publishNpcShopView(gm, view);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
