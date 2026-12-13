// 클라이언트가 보낸 버전 정보를 확인한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.safe.CPacketFilter;

public final class CS_CLIENT_VERSION_INFO {
	private CS_CLIENT_VERSION_INFO() {}

	public static void handleRequest(CUserSocket clnt, ProtoReader r) {
		int clientVersion = 0;
		int instanceCount = 0;

		while (!r.isAtEnd()) {
			final int tag = r.tag();
			switch (tag) {
			case 0x08: r.varint32(); break;
			case 0x10: r.varint32(); break;
			case 0x18: r.varint32(); break;
			case 0x20: clientVersion = r.varint32(); break;
			case 0x28: instanceCount = r.varint32(); break;
			default:
				respond(clnt, clientVersion, instanceCount);
				return;
			}
		}
		respond(clnt, clientVersion, instanceCount);
	}

	private static void respond(CUserSocket clnt, int clientVersion, int instanceCount) {
		if (clientVersion == CPacketFilter.NS_CLIENT_VERSION
				&& instanceCount >= 1 && instanceCount <= 2) {
			SC_SERVER_VERSION_INFO.send(clnt);
		} else {
			SC_SERVER_VERSION_INFO.denial(clnt);
		}
	}
}
