package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_RemoveObject {

	private static final int WIRE_SIZE =
			CIOConfig.HEADER_SIZE
					+ 1
					+ Integer.BYTES
					+ Short.BYTES;

	private SC_RemoveObject() {
	}

	public static boolean send(
			CUserSocket client,
			CWorldObject obj) {

		return send(
				client,
				obj != null ? obj.getId() : 0);
	}

	public static boolean send(
			CUserSocket client,
			int objectId) {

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
			buffer.writeC(Opcodes.S_REMOVE_OBJECT);
			buffer.writeD(objectId);
			buffer.writeH(0);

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

	public static void broadcast(CWorldObject obj) {
		if (obj == null) {
			return;
		}

		broadcast(
				obj,
				obj.getId());
	}

	public static void broadcast(
			CWorldObject anchor,
			int objectId) {

		if (anchor == null) {
			return;
		}

        CSharedBroadcast.sendFormatted(
                anchor, CSharedBroadcast.FORMAT_REMOVE_OBJECT,
                Opcodes.S_REMOVE_OBJECT, objectId, 0, 0, 0, true, -1, null);
    }


    /** Immutable remove-object frame, including the original 2-byte trailer. */

    public static CSharedBroadcast.NativeWireWriter nativeWriter(int objectId) {
        return b -> b.put((byte)Opcodes.S_REMOVE_OBJECT).putInt(objectId).putShort((short)0);
    }


}
