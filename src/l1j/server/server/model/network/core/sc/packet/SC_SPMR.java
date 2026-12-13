// 주문력과 마법 저항 수치를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_SPMR {
    private SC_SPMR() {}

    public static boolean send(User pc) {
        if (pc == null || !pc.IsResistanceActive()) return false;
        if (CUserEquipment.deferPresetUi(pc, CUserEquipment.PRESET_UI_MAGIC)) return true;
        if (pc.ParamChanged(User.PCB_MAGIC)) return true;
        int sp = pc.GetStatSp() - pc.GetStatBaseSp();
        if (pc.hasSkillEffect(CSkillId.STATUS_WISDOM_POTION)) sp -= 2;
        if (sp < -128) sp = -128;
        if (sp > 300) sp = 300;
        final int mr = pc.GetMDefend() - pc.GetOrgMDefend();
        return sendRaw(pc.getNetConnection(), sp, mr);
    }
    private static boolean sendRaw(CUserSocket client, int sp, int mr) {

        if (client == null || !client.isConnected()) return false;
        final CUserSocket conn = client;
        if (conn == null || !conn.isClientConnected()) return false;
        final CIOFrame frame = conn.beginDirectFrame(7);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_MAGIC_STATUS);
            buffer.writeC(sp);
            buffer.writeH(mr);
            buffer.writeC(0);
            committed = conn.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) conn.abortDirectFrame(frame);
        }

    }
}
