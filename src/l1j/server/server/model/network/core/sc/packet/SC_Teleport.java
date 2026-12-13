// 캐릭터의 순간이동 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_Teleport {

	private static final int WIRE_SIZE =
			CIOConfig.HEADER_SIZE + 1;

	private SC_Teleport() {
	}

	public static boolean send(CUserSocket client) {
		if (client == null || !client.isConnected()) {
			return false;
		}

		final CUserSocket connection = client;
		if (connection == null || !connection.isClientConnected()) {
			return false;
		}

		final CIOFrame frame =
				connection.beginDirectFrame(
						WIRE_SIZE);

		if (frame == null) {
			return false;
		}

		final Assemble buffer = frame.buffer();
		boolean committed = false;

		try {
			buffer.writeC(Opcodes.S_REQUEST_SUMMON);

			committed =
					connection.commitDirectFrame(
							frame);

			return committed;

		} finally {
			if (!committed) {
				connection.abortDirectFrame(frame);
			}
		}
	}

	public static boolean send(User pc) {
		return pc != null
				&& send(pc.getNetConnection());
	}
}
