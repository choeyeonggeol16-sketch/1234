package l1j.server.server.model.network.core.sc.packet;

import java.util.ArrayList;

import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketInfo;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.item.assembly.CItemAssemblerSendToCLNT;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_DogFightBuyList {
    private SC_DogFightBuyList() {}

    public static boolean send(L1PcInstance pc, int objectId, ArrayList<DogFightTicketInfo> tickets, int price) {
        if (pc == null) return false;
        final CUserSocket socket = pc.getNetConnection();
        if (socket == null || !socket.isConnected()) return false;
        final CUserSocket connection = socket;
        if (connection == null || !connection.isClientConnected()) return false;
        final int count = tickets == null ? 0 : tickets.size();
        if (count > 0xFFFF) return false;
        final byte[][] status = count == 0 ? null : new byte[count][];
        long capacity = 2L + 1 + 4 + 2 + 2;
        for (int i = 0; i < count; ++i) {
            final DogFightTicketInfo info = tickets.get(i);
            final L1ItemInstance dummy = new L1ItemInstance();
            dummy.setItem(info.get_template());
            final byte[] bytes = CItemAssemblerSendToCLNT.AssembleShopStatus(dummy);
            status[i] = bytes;
            capacity += 4L + 2 + 4 + 2L * info.get_template().getName().length() + 1 + 4 + 1 + bytes.length;
        }
        if (capacity > Integer.MAX_VALUE) return false;
        final CIOFrame frame = connection.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_BUY_LIST);
            buffer.writeD(objectId);
            buffer.writeH(count);
            for (int i = 0; i < count; ++i) {
                final DogFightTicketInfo info = tickets.get(i);
                buffer.writeD(i);
                buffer.writeH(info.get_template().getGfxId());
                buffer.writeD(price);
                buffer.writeS(info.get_template().getName());
                buffer.writeD(info.get_template().getUseType());
                final byte[] bytes = status[i];
                buffer.writeC(bytes.length);
                for (byte b : bytes) buffer.writeC(b & 0xFF);
            }
            buffer.writeH(7);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
