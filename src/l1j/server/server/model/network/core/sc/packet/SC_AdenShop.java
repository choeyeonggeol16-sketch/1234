// 아덴 상점의 상품과 이용 정보를 전송한다.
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

public final class SC_AdenShop {
    private static final int DEFAULT_NPC_ID = 5;
    private static final Charset MS949 = Charset.forName("MS949");

    private SC_AdenShop() {}

    public static boolean send(User receiver, User pc) {
        return receiver != null && send(receiver.getNetConnection(), pc);
    }

    public static boolean send(CUserSocket client, User pc) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CBuySell shop = ShopTable.getInstance().get(DEFAULT_NPC_ID);
        final List<CShopItem> list = shop == null ? null : shop.getSellingItems();
        final int length = list == null ? 0 : list.size();
        final CShopItem[] offers = new CShopItem[length];
        final int[] values = new int[length * 3];
        final String[] names = new String[length];
        final byte[][] statuses = new byte[length][];
        int count = 0;
        long capacity = 11L;
        final CTaxCalculator taxes = new CTaxCalculator(shop == null ? 0 : shop.getNpcId());
        for (int i = 0; i < length; ++i) {
            final CShopItem shopItem = list.get(i);
            if (!shop.canOffer(shopItem, pc)) continue;
            final int price = shop.checkoutPrice(shopItem, taxes);
            if (price < 0) continue;
            final CItemConstInfo item = shopItem.getItem();
            final String name = shopItem.getPackCount() > 1
                    ? item.getName() + " (" + shopItem.getPackCount() + ")" : item.getName();
            final CItemConstInfo template = CObjectDB.GetItem(item.getItemId());
            byte[] status = null;
            if (template != null) {
                final CItem dummy = new CItem();
                dummy.setItem(template);
                status = CItemAssemblerSendToCLNT.AssembleShopStatus(dummy);
            }
            if (status != null && status.length > 255) return false;
            if (count >= 65535) return false;
            capacity += 16L + name.getBytes(MS949).length + (status == null ? 0 : status.length);
            if (capacity > Integer.MAX_VALUE) return false;
            final int j = count * 3;
            values[j] = item.getGfxId();
            values[j + 1] = price;
            values[j + 2] = Math.max(0, item.getUseType());
            names[count] = name;
            offers[count] = shopItem;
            statuses[count++] = status;
        }
        final NpcShopView view = pc != null && shop != null
                ? NpcShopView.aden(connection, pc, 7626, shop, offers) : null;
        final CIOFrame frame = connection.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BUY_LIST);
            buffer.writeD(7626);
            buffer.writeH(count);
            for (int i = 0; i < count; ++i) {
                final int j = i * 3;
                buffer.writeD(i);
                buffer.writeH(values[j]);
                buffer.writeD(values[j + 1]);
                buffer.writeS(names[i]);
                buffer.writeD(values[j + 2]);
                final byte[] status = statuses[i];
                buffer.writeC(status == null ? 0 : status.length);
                if (status != null) buffer.writeByte(status);
            }
            buffer.writeH(30050);
            committed = connection.commitDirectFrame(frame);
            if (committed) connection.publishNpcShopView(pc, view);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
