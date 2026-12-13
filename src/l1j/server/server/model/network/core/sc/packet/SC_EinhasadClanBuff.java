// 혈맹에 적용된 아인하사드 강화 효과를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_EinhasadClanBuff {
    private SC_EinhasadClanBuff() {}

    public static boolean send(User receiver, User pc) {
        return receiver != null && send(receiver.getNetConnection(), pc);
    }

    public static boolean send(CUserSocket client, User pc) {
        if (client == null || !client.isConnected() || pc == null ) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CPledge clan = CWorld.getInstance().getClan(pc.getClanid());
        final boolean hasClan = clan != null;
        final int buffFirst = hasClan ? clan.getBuffFirst() : 0;
        final int buffSecond = hasClan ? clan.getBuffSecond() : 0;
        final int buffThird = hasClan ? clan.getBuffThird() : 0;
        final int einhasadBlessBuff = hasClan ? clan.getEinhasadBlessBuff() : 0;
        final CIOFrame frame = connection.beginDirectFrame(48);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();

                    buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
                    buffer.writeC(0xfb);
                    buffer.writeC(0x03);

                    if (!hasClan) {
                        buffer.writeC(0xfb);
                        buffer.writeC(0x03);
                        buffer.writeC(0x0a);
                        buffer.writeC(0x00);
                        buffer.writeH(0x00);

                    }

                     else {
            if (buffFirst != 0) {
                        buffer.writeC(0x0a);
                        buffer.writeC(0x05);
                        buffer.writeC(0x08);
                        buffer.writeBit(buffFirst);
                        buffer.writeC(0x10);
                        if (einhasadBlessBuff == 0) {
                            buffer.writeC(0x01);
                        } else if (einhasadBlessBuff == buffFirst) {
                            buffer.writeC(0x02);
                        } else {
                            buffer.writeC(0x03);
                        }
                    }

                    if (buffSecond != 0) {
                        buffer.writeC(0x0a);
                        buffer.writeC(0x05);
                        buffer.writeC(0x08);
                        buffer.writeBit(buffSecond);
                        buffer.writeC(0x10);
                        if (einhasadBlessBuff == 0) {
                            buffer.writeC(0x01);
                        } else if (einhasadBlessBuff == buffSecond) {
                            buffer.writeC(0x02);
                        } else {
                            buffer.writeC(0x03);
                        }
                    }

                    if (buffThird != 0) {
                        buffer.writeC(0x0a);
                        buffer.writeC(0x05);
                        buffer.writeC(0x08);
                        buffer.writeBit(buffThird);
                        buffer.writeC(0x10);
                        if (einhasadBlessBuff == 0) {
                            buffer.writeC(0x01);
                        } else if (einhasadBlessBuff == buffThird) {
                            buffer.writeC(0x02);
                        } else {
                            buffer.writeC(0x03);
                        }
                    }

                    buffer.writeC(0x10);
                    buffer.writeC(0x01);

                    buffer.writeH(0x00);

            }
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

}
