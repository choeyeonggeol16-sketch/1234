package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CUserEquipment;

public final class SC_SPMR {
    private SC_SPMR() {}

    public static boolean send(L1PcInstance pc) {
        if (pc == null || !pc.IsResistanceActive()) return false;
        if (CUserEquipment.deferPresetUi(pc, CUserEquipment.PRESET_UI_MAGIC)) return true;
        if (pc.ParamChanged(L1PcInstance.PCB_MAGIC)) return true;
        int sp = pc.GetStatSp() - pc.GetStatBaseSp();
        if (pc.hasSkillEffect(l1j.server.server.model.character.skill.L1SkillId.STATUS_WISDOM_POTION)) sp -= 2;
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
