// 직업별 상점의 상품 목록을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Opcodes;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CTaxCalculator;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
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

public final class SC_ClassShop {
    private static final Charset MS949 = Charset.forName("MS949");
    private static final Logger LOG = Logger.getLogger(SC_ClassShop.class.getName());
    private SC_ClassShop() {}

    public static boolean send(User pc, int objId) {
        if (pc == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CWorldObject npcObj = CWorld.getInstance().findObject(objId);
        if (!(npcObj instanceof CNPC)) return false;
        int npcId = ((CNPC) npcObj).getNpcTemplate().get_npcId();
        final int offset = getClassOffset(pc);
        if (offset > 0) {
            if (npcId == 7320121 || npcId == 7320085) npcId = 73201210 + offset;
            else if (npcId == 2020561) npcId = 2020561 + offset;
            else if (npcId == 415333) npcId = 2020569 + offset;
        }
        final CBuySell shop = ShopTable.getInstance().get(npcId);
        if (shop == null) {
            LOG.log(Level.WARNING, "SC_ClassShop 존재하지 않는 상점 ID - npcId: " + npcId);
            return false;
        }
        final List<CShopItem> list = shop.getSellingItems();
        final int limit = list == null ? 0 : list.size();
        final CShopItem[] offers = new CShopItem[limit];
        final int[] values = new int[limit << 2];
        final String[] names = new String[limit];
        final byte[][] statuses = new byte[limit][];
        final CItem dummy = limit > 0 ? new CItem() : null;
        int count = 0;
        long size = 11L;
        final CTaxCalculator taxes = new CTaxCalculator(shop == null ? 0 : shop.getNpcId());
        for (int i = 0; i < limit; i++) {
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
                dummy.setItem(template);
                status = CItemAssemblerSendToCLNT.AssembleShopStatus(dummy);
            }
            if (status != null && status.length > 255) return false;
            if (count >= 65535) return false;
            size += 16L + name.getBytes(MS949).length + (status == null ? 0 : status.length);
            if (size > Integer.MAX_VALUE) return false;
            final int j = count << 2;
            values[j] = i;
            offers[i] = shopItem;
            values[j + 1] = item.getGfxId();
            values[j + 2] = price;
            values[j + 3] = Math.max(0, item.getUseType());
            names[count] = name;
            statuses[count++] = status;
        }
        final NpcShopView view = NpcShopView.purchase(connection, pc, (CNPC) npcObj, npcId, shop, offers);
        final CIOFrame frame = connection.beginDirectFrame((int) size);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BUY_LIST);
            buffer.writeD(npcId);
            buffer.writeH(count);
            for (int i = 0; i < count; ++i) {
                final int j = i << 2;
                buffer.writeD(values[j]);
                buffer.writeH(values[j + 1]);
                buffer.writeD(values[j + 2]);
                buffer.writeS(names[i]);
                buffer.writeD(values[j + 3]);
                final byte[] status = statuses[i];
                buffer.writeC(status == null ? 0 : status.length);
                if (status != null) buffer.writeByte(status);
            }
            buffer.writeH(7);
            committed = connection.commitDirectFrame(frame);
            if (committed) connection.publishNpcShopView(pc, view);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    private static int getClassOffset(User pc) {
        if (pc.isCrown()) return 1;
        if (pc.isWizard()) return 2;
        if (pc.isElf()) return 3;
        if (pc.isDarkelf()) return 4;
        if (pc.isDragonknight()) return 5;
        if (pc.isBlackwizard()) return 6;
        if (pc.isWarrior()) return 7;
        if (pc.isKnight()) return 8;
        return 0;
    }
}
