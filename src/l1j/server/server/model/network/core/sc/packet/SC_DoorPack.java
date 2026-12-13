// 화면에 나타난 문의 위치와 모양을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.ActionCodes;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.door.CDoor;

public final class SC_DoorPack {
    private SC_DoorPack() {}

    public static boolean send(User receiver, CDoor door) {
        return receiver != null && send(receiver.getNetConnection(), door);
    }

    public static boolean send(CUserSocket client, CDoor door) {
        if (client == null || !client.isConnected() || door == null ) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        int x = 0, y = 0, id = 0, spriteId = 0, statusCode = 0, poisonEffectId = 0;
        try {
            x = door.getX(); y = door.getY(); id = door.getId();
            spriteId = door.getCurrentSpriteId();
            final int maxHp = door.getMaxHp();
            final int doorStatus = door.getStatus();
            final int openStatus = door.getOpenStatus();
            if (door.isDead()) statusCode = doorStatus;
            else if (openStatus == ActionCodes.ACTION_Open) statusCode = openStatus;
            else if (maxHp > 1 && doorStatus != 0) statusCode = doorStatus;
            else statusCode = openStatus;
            if (door.getPoison() != null) poisonEffectId = door.getPoison().getEffectId();
        } catch (Exception ignored) {}
        final CIOFrame frame = connection.beginDirectFrame(96);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();

                    buffer.writeC(Opcodes.S_PUT_OBJECT);
                    buffer.writeH(x);
                    buffer.writeH(y);
                    buffer.writeD(id);
                    buffer.writeH(spriteId);
                    buffer.writeC(statusCode);
                    buffer.writeC(0);
                    buffer.writeC(0);
                    buffer.writeC(0);
                    buffer.writeD(1);
                    buffer.writeH(0);

                    if (spriteId == 12164 || spriteId == 12167 || spriteId == 12170 ||
                        spriteId == 12987 || spriteId == 12989 || spriteId == 12991 ||
                        spriteId == 12127 || spriteId == 12129 || spriteId == 12131 || spriteId == 12133) {
                        buffer.writeS("$440");
                    } else if (spriteId == 339 ||
                               spriteId == 1336 ||
                               spriteId == 12163) {
                        buffer.writeS("$441");
                    } else {
                        buffer.writeS(null);
                    }

                    buffer.writeS(null);

                    int status = 0;
                    if (poisonEffectId == 1) {
                        status |= 1;
                    }
                    buffer.writeC(status);
                    buffer.writeD(0);
                    buffer.writeS(null);
                    buffer.writeS(null);
                    buffer.writeC(0);
                    buffer.writeC(0xFF);
                    buffer.writeC(0);
                    buffer.writeC(0);
                    buffer.writeC(0);
                    buffer.writeC(0xFF);
                    buffer.writeC(0xFF);
                    buffer.writeC(0);
                    buffer.writeC(0);
                    buffer.writeC(0xFF);
                    buffer.writeH(0);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }

}
