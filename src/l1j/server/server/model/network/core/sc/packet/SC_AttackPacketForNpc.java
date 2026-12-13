// 몬스터의 공격 동작과 대상 정보를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_AttackPacketForNpc {

	private static final int WIRE_SIZE =
			CIOConfig.HEADER_SIZE + 18;

	private SC_AttackPacketForNpc() {
	}

	public static boolean send(
			CUserSocket client,
			CCreature cha,
			int npcObjectId,
			int type) {

		final int chaId =
				cha != null ? cha.getId() : 0;

		final int heading =
				cha != null ? cha.getHeading() : 0;

		return send0(
				client,
				type,
				npcObjectId,
				chaId,
				heading);
	}

	public static void broadcast(
			CCreature cha,
			int npcObjectId,
			int type) {

		if (cha == null) {
			return;
		}

		broadcast(
				cha,
				cha,
				npcObjectId,
				type);
	}

	public static void broadcast(
			CCreature anchor,
			CCreature cha,
			int npcObjectId,
			int type) {
        broadcast(anchor, cha, npcObjectId, type, false);
    }

    public static void broadcastSwing(CCreature anchor, CCreature target, int npcObjectId, int type) {
        broadcast(anchor, target, npcObjectId, type, true);
    }

    private static void broadcast(CCreature anchor, CCreature cha, int npcObjectId, int type, boolean swingOnly) {
        if (anchor == null) return;
        final int chaId = cha != null ? cha.getId() : 0;
        final int heading = cha != null ? cha.getHeading() : 0;
        CSharedBroadcast.sendExtended(anchor, CSharedBroadcast.FORMAT_ATTACKNPC, Opcodes.S_ATTACK,
                type, npcObjectId, chaId, heading, swingOnly ? 1 : 0, 0, 0, 0, 0, 0, 0, true);
    }

	private static boolean send0(
			CUserSocket client,
			int type,
			int npcObjectId,
			int chaId,
			int heading) {

		if (client == null || !client.isConnected()) {
			return false;
		}

		final CUserSocket connection =
				client;

		if (connection == null
				|| !connection.isClientConnected()) {
			return false;
		}

		final CIOFrame frame =
				connection.beginDirectFrame(
						WIRE_SIZE);

		if (frame == null) {
			return false;
		}

		final Assemble buffer =
				frame.buffer();

		boolean committed = false;

		try {
			buffer.writeC(Opcodes.S_ATTACK);
			buffer.writeC(type);
			buffer.writeD(npcObjectId);
			buffer.writeD(chaId);
			buffer.writeH(0x01);
			buffer.writeC(heading);
			buffer.writeH(0x0000);
			buffer.writeH(0x0000);
			buffer.writeC(0x00);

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
}
