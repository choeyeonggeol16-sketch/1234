// 새로 만든 캐릭터의 기본 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_NewCharPacket {
    private SC_NewCharPacket() {}

    public static boolean send(User receiver, User pc) {
        return receiver != null && send(receiver.getNetConnection(), pc);
    }

    public static boolean send(CUserSocket client, User pc) {
        if (client == null || !client.isConnected() || pc == null ) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final String name = pc.getName() == null ? "" : pc.getName();
        final int type = pc.getType(), sex = pc.get_sex(), lawful = pc.getLawful();
        final int maxHp = pc.getMaxHp(), maxMp = pc.getMaxMp();
        final int ac = pc.getAc();
        final int level = pc.getLevel();
        final int str = pc.GetStatStr();
        final int dex = pc.GetStatDex();
        final int con = pc.GetStatCon();
        final int wis = pc.GetStatWis();
        final int cha = pc.GetStatCha();
        final int intel = pc.GetStatInt();
        final int birthDay = pc.getBirthDay();
        final int code = level ^ str ^ dex ^ con ^ wis ^ cha ^ intel;
        final CIOFrame frame = connection.beginDirectFrame(64 + (name.length() << 1));
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();

                    buffer.writeC(Opcodes.S_NEW_CHAR_INFO);
                    buffer.writeS(name);
                    buffer.writeS("");
                    buffer.writeC(type);
                    buffer.writeC(sex);
                    buffer.writeH(lawful);
                    buffer.writeH(maxHp);
                    buffer.writeH(maxMp);
                    buffer.writeC(ac);
                    buffer.writeC(level);
                    buffer.writeC(str);
                    buffer.writeC(dex);
                    buffer.writeC(con);
                    buffer.writeC(wis);
                    buffer.writeC(cha);
                    buffer.writeC(intel);
                    buffer.writeC(0);
                    buffer.writeD(birthDay);
                    buffer.writeC(code & 0xFF);
                    buffer.writeD(0000);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

}
