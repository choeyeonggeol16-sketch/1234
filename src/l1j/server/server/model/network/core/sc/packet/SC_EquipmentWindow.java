// 장비 창에 표시할 착용 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_EquipmentWindow {
    public static final byte EQUIPMENT_INDEX_HEML = 1;
    public static final byte EQUIPMENT_INDEX_ARMOR = 2;
    public static final byte EQUIPMENT_INDEX_T = 3;
    public static final byte EQUIPMENT_INDEX_CLOAK = 4;
    public static final byte EQUIPMENT_INDEX_PAIR = 5;
    public static final byte EQUIPMENT_INDEX_BOOTS = 6;
    public static final byte EQUIPMENT_INDEX_GLOVE = 7;
    public static final byte EQUIPMENT_INDEX_SHIELD = 8;
    public static final byte EQUIPMENT_INDEX_WEAPON = 9;
    public static final byte EQUIPMENT_INDEX_NECKLACE = 11;
    public static final byte EQUIPMENT_INDEX_BELT = 12;
    public static final byte EQUIPMENT_INDEX_EARRING = 13;
    public static final byte EQUIPMENT_INDEX_EARRING1 = 14;
    public static final byte EQUIPMENT_INDEX_RING1 = 19;
    public static final byte EQUIPMENT_INDEX_RING2 = 20;
    public static final byte EQUIPMENT_INDEX_RING3 = 21;
    public static final byte EQUIPMENT_INDEX_RING4 = 22;
    public static final byte EQUIPMENT_INDEX_RUNE1 = 23;
    public static final byte EQUIPMENT_INDEX_RUNE2 = 24;
    public static final byte EQUIPMENT_INDEX_RUNE3 = 25;
    public static final byte EQUIPMENT_INDEX_RUNE4 = 26;
    public static final byte EQUIPMENT_INDEX_RUNE5 = 27;
    public static final byte EQUIPMENT_INDEX_SHOULD = 0x1D;
    public static final byte EQUIPMENT_INDEX_BADGE = 0x1E;
    public static final byte EQUIPMENT_run2 = 28;
    private SC_EquipmentWindow() {}

    public static boolean send(User pc, int itemObjId, int index, boolean equipped) {
        return pc != null && send(pc.getNetConnection(), itemObjId, index, equipped);
    }

    public static boolean send(CUserSocket client, int itemObjId, int index, boolean equipped) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(10);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_VOICE_CHAT);
            buffer.writeC(0x42);
            buffer.writeD(itemObjId);
            buffer.writeC(index);
            buffer.writeC(equipped ? 1 : 0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
