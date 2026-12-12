package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;

import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;

public final class SC_SlotOpen {
    private SC_SlotOpen() {}

    /** Full persisted unlock mask; a new slot must not hide previously opened slots. */
    public static boolean sendCurrent(L1PcInstance pc) {
        return pc != null && send(pc, SC_ReturnedStat.SUBTYPE_RING, computeSlotOpenStatus(pc));
    }

    private static int computeSlotOpenStatus(L1PcInstance pc) {
        int slotStatus = 0;
        if (pc.getQuest().isEnd(CQuestSystem.QUEST_SLOT76))   slotStatus |= SC_ReturnedStat.OPEN_SLOT_LRING;
        if (pc.getQuest().isEnd(CQuestSystem.QUEST_SLOT81))   slotStatus |= SC_ReturnedStat.OPEN_SLOT_RRING;
        if (pc.getQuest().isEnd(CQuestSystem.QUEST_SLOT59))   slotStatus |= SC_ReturnedStat.OPEN_SLOT_EARRING;
        if (pc.getQuest().isEnd(CQuestSystem.QUEST_SLOT_SHOULD)) slotStatus |= SC_ReturnedStat.OPEN_SLOT_SHOULD;
        if (pc.getQuest().isEnd(CQuestSystem.QUEST_SLOT_BADGE))  slotStatus |= SC_ReturnedStat.OPEN_SLOT_BADGE;
        return slotStatus;
    }

    public static boolean send(CUserSocket client, int subType, int value) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CIOFrame frame = connection.beginDirectFrame(35);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_VOICE_CHAT);
            buffer.writeC(0x43);
            buffer.writeD(subType);
            buffer.writeC(value);
            buffer.writeD(0);
            buffer.writeD(0);
            buffer.writeD(0);
            buffer.writeD(0);
            buffer.writeD(0);
            buffer.writeD(0);
            buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

    public static boolean send(L1PcInstance pc, int subType, int value) {
        return pc != null && send(pc.getNetConnection(), subType, value);
    }

}
