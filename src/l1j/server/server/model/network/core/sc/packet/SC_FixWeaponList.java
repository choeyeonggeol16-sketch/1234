// 수리할 수 있는 무기와 수리 비용을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_FixWeaponList {

    private SC_FixWeaponList() {}

    public static boolean send(User pc) {
        if (pc == null || pc.getInventory() == null) return false;
        final CUserSocket client = pc.getNetConnection();
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CItem[] items = pc.getInventory().GetItemsByKinds(1);
        final int[] entries = new int[items.length << 1];
        int size = 0;
        for (CItem item : items) {
            if (item == null || item.getItem() == null || item.getItem().getType2() != 1) continue;
            final int durability = item.get_durability();
            if (durability <= 0) continue;
            entries[size << 1] = item.getId();
            entries[(size << 1) + 1] = durability;
            size++;
        }
        final CIOFrame frame = connection.beginDirectFrame(9 + size * 5);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_FIXABLE_ITEM_LIST);
            buffer.writeD(0x000000c8);
            buffer.writeH(size);
            for (int i = 0; i < size; i++) {
                buffer.writeD(entries[i << 1]);
                buffer.writeC(entries[(i << 1) + 1]);
            }
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

}
