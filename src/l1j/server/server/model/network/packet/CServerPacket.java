// 서버 송신 패킷의 공통 작성 방식을 정의한다.
package l1j.server.server.model.network.packet;

import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;

public abstract class CServerPacket extends IPacketWriter<CUserSocket> {
    @Override
    protected boolean write(CUserSocket client, Assemble buffer) {
        writeImpl(client, buffer);
        return true;
    }

    protected abstract void writeImpl(CUserSocket client, Assemble buffer);
}
