// 소지품 무게와 적재 상태를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Weight {
    private SC_Weight() {}

    public static boolean send(CUserSocket client, int weight100, int weight, int maxWeight) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(32);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
            buffer.writeC(0xe5);
            buffer.writeC(0x01);
            buffer.writeC(0x08);
            buffer.writeC(weight100);
            buffer.writeC(0x10);
            write7B(buffer, weight);
            buffer.writeC(0x18);
            write7B(buffer, maxWeight);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(User pc, int weight100, int weight, int maxWeight) {
        return pc != null && send(pc.getNetConnection(), weight100, weight, maxWeight);
    }
    public static boolean send(User pc) {
        if (pc == null || pc.getInventory() == null) return false;
        if (pc.getInventory().IsInventoryUpdatePending()) return true;
        if (CUserEquipment.deferPresetUi(pc, CUserEquipment.PRESET_UI_WEIGHT)) return true;
        return send(pc, pc.getInventory().getWeight100(), pc.getInventory().GetCarryingWeight(), pc.getMaxWeight());
    }

    private static void write7B(Assemble buffer, int value) {
        while ((value & ~0x7F) != 0) {
            buffer.writeC((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        buffer.writeC(value);
    }

}
