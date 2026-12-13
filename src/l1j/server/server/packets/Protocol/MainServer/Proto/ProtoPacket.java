// 확장 패킷의 메시지 번호와 본문을 전송 형식으로 변환한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.Opcodes;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.packet.CServerPacket;

public abstract class ProtoPacket extends CServerPacket {

	public abstract int msgId();
	protected abstract void body(ProtoWriter w);

	@Override
	protected final void writeImpl(CUserSocket client, Assemble buffer) {
		writeTo(buffer, true);
	}

	final void writeTo(Assemble buffer, boolean trailer) {
		buffer.writeC(Opcodes.S_EXTENDED_PROTOBUF);
		buffer.writeH(msgId());

		final ProtoWriter w = ProtoWriter.direct(buffer);

		try {
			body(w);
			w.finishDirect(trailer);
		} finally {
			w.detachDirect();
		}
	}

	public final byte[] encode() {
		try (ProtoWriter w = ProtoWriter.borrow()) {
			body(w);
			return w.finishWithTrailer(msgId());
		}
	}

}
