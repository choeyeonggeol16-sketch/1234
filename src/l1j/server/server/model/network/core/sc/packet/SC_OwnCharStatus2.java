// 장비와 효과를 반영한 세부 능력치를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_OwnCharStatus2 {
    private SC_OwnCharStatus2() {}

    public static boolean send(User pc) {
        if (pc == null) return false;
        if (CUserEquipment.deferPresetUi(pc, CUserEquipment.PRESET_UI_PRIMARY)) return true;
        int str = 0, intel = 0, wis = 0, dex = 0, con = 0, cha = 0;
        {
            str = pc.GetTotalStatStr();
            intel = pc.GetTotalStatInt();
            wis = pc.GetTotalStatWis();
            dex = pc.GetTotalStatDex();
            con = pc.GetTotalStatCon();
            cha = pc.GetTotalStatCha();
        }
        final int weight = pc.getInventory() != null ? pc.getInventory().getWeight100() : 0;
        return send(pc.getNetConnection(), str, intel, wis, dex, con, cha, weight);
    }

    private static boolean send(CUserSocket client, int str, int intel, int wis, int dex,
                                int con, int cha, int weight) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(10);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_ABILITY_SCORES);
            buffer.writeC(str);
            buffer.writeC(intel);
            buffer.writeC(wis);
            buffer.writeC(dex);
            buffer.writeC(con);
            buffer.writeC(cha);
            buffer.writeC(weight);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
