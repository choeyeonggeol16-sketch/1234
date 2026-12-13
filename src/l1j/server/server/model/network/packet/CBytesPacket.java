// 조립된 바이트 배열을 송신 패킷으로 감싼다.
package l1j.server.server.model.network.packet;

import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;

public class CBytesPacket extends IPacketWriter<CUserSocket> implements IPacketWriter.DirectTail {
	private final byte[] _data;

	public CBytesPacket(byte[] data) {
		_data = data;
	}

	@Override
	public int maximumWireBytes() {
		return getClass() == CBytesPacket.class && _data != null && _data.length > 0
				&& _data.length <= 65533 ? _data.length + 2 : 0;
	}

	@Override
	public boolean write(CUserSocket client, Assemble buffer) {
		if (_data != null && _data.length > 0) {
			buffer.writeBytes(_data);
		}
		return true;
	}
}
