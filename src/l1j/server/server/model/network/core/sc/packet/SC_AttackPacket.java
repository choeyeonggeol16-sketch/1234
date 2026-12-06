package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_AttackPacket {

	private static final int MODE_1 = 1;
	private static final int MODE_2 = 2;
	private static final int MODE_3 = 3;

	private static final int WIRE_SIZE_MODE_1 =
			CIOConfig.HEADER_SIZE + 18;

	private static final int WIRE_SIZE_MODE_2 =
			CIOConfig.HEADER_SIZE + 18;

	private static final int WIRE_SIZE_MODE_3 =
			CIOConfig.HEADER_SIZE + 24;

	private SC_AttackPacket() {
	}

	public static boolean send(
			CUserSocket client,
			L1Character cha,
			int objId,
			int type) {

		final int chaId =
				cha != null ? cha.getId() : 0;

		final int heading =
				cha != null ? cha.getHeading() : 0;

		return send0(
				client,
				MODE_1,
				chaId,
				objId,
				type,
				heading,
				0,
				0);
	}

	public static boolean send(
			CUserSocket client,
			L1Character cha,
			int objId,
			int type,
			int attackType) {

		final int chaId =
				cha != null ? cha.getId() : 0;

		final int heading =
				cha != null ? cha.getHeading() : 0;

		return send0(
				client,
				MODE_2,
				chaId,
				objId,
				type,
				heading,
				attackType,
				0);
	}

	public static boolean send(
			CUserSocket client,
			L1Character cha,
			int objId,
			int type,
			int attackType,
			int gfx) {

		final int chaId =
				cha != null ? cha.getId() : 0;

		final int heading =
				cha != null ? cha.getHeading() : 0;

		return send0(
				client,
				MODE_3,
				chaId,
				objId,
				type,
				heading,
				attackType,
				gfx);
	}

	public static void broadcast(
			L1Character cha,
			int objId,
			int type) {

		if (cha == null) {
			return;
		}

		broadcast0(
				cha,
				MODE_1,
				objId,
				type,
				0,
				0);
	}

	public static void broadcast(
			L1Character cha,
			int objId,
			int type,
			int attackType) {

		if (cha == null) {
			return;
		}

		broadcast0(
				cha,
				MODE_2,
				objId,
				type,
				attackType,
				0);
	}

	public static void broadcast(
			L1Character cha,
			int objId,
			int type,
			int attackType,
			int gfx) {

		if (cha == null) {
			return;
		}

		broadcast0(
				cha,
				MODE_3,
				objId,
				type,
				attackType,
				gfx);
	}

    /** Preserve the melee swing; the target owner publishes any accepted impact. */
    public static void sendAndBroadcastSwing(CUserSocket client, L1Character cha, int objId, int type, int attackType) {
        send0(client, MODE_2, cha.getId(), objId, type, cha.getHeading(), attackType, 0, true);
        broadcast0(cha, MODE_2, objId, type, attackType, 0, true);
    }

    private static void broadcast0(L1Character cha, int mode, int objId, int type, int attackType, int gfx) {
        broadcast0(cha, mode, objId, type, attackType, gfx, false);
    }

    private static void broadcast0(L1Character cha, int mode, int objId, int type, int attackType,
            int gfx, boolean swingOnly) {
        final int chaId=cha.getId();
        final int heading=cha.getHeading();
        final int nativeKind = switch(mode) {
            case MODE_1 -> CSharedBroadcast.FORMAT_ATTACKPACKET1;
            case MODE_2 -> CSharedBroadcast.FORMAT_ATTACKPACKET2;
            case MODE_3 -> CSharedBroadcast.FORMAT_ATTACKPACKET3;
            default -> throw new IllegalArgumentException("Unsupported attack mode " + mode);
        };
        CSharedBroadcast.sendExtended(cha, nativeKind, Opcodes.S_ATTACK, 0, chaId, objId, type, heading, attackType, gfx, swingOnly ? 1 : 0, 0, 0, 0, true);
    }

private static boolean send0(
			CUserSocket client,
			int mode,
			int chaId,
			int objId,
			int type,
			int heading,
			int attackType,
			int gfx) {
        return send0(client, mode, chaId, objId, type, heading, attackType, gfx, false);
    }

    private static boolean send0(CUserSocket client, int mode, int chaId, int objId,
            int type, int heading, int attackType, int gfx, boolean swingOnly) {
		if (client == null || !client.isConnected()) {
			return false;
		}

		final CUserSocket connection = client;
		if (connection == null || !connection.isClientConnected()) {
			return false;
		}

		final int wireSize;

		switch (mode) {
		case MODE_1:
			wireSize = WIRE_SIZE_MODE_1;
			break;

		case MODE_2:
			wireSize = WIRE_SIZE_MODE_2;
			break;

		case MODE_3:
			wireSize = WIRE_SIZE_MODE_3;
			break;

		default:
			return false;
		}

		final CIOFrame frame =
				connection.beginDirectFrame(
						wireSize);

		if (frame == null) {
			return false;
		}

		final Assemble buffer = frame.buffer();
		boolean committed = false;

		try {
			buffer.writeC(Opcodes.S_ATTACK);
			buffer.writeC(type);

			switch (mode) {
			case MODE_1:
				buffer.writeD(objId);
				buffer.writeD(chaId);
				buffer.writeC(0x4E);
				buffer.writeC(0);
				buffer.writeC(heading);
				buffer.writeD(0x00000000);
				buffer.writeC(0x00);
				break;

			case MODE_2:
				buffer.writeD(chaId);
				buffer.writeD(objId);
				buffer.writeH(swingOnly ? 0 : 2);
				buffer.writeC(heading);
				buffer.writeH(0x0000);
				buffer.writeH(0x0000);
				buffer.writeC(attackType);
				break;

			case MODE_3:
				buffer.writeD(chaId);
				buffer.writeD(objId);
				buffer.writeC(0x01);
				buffer.writeC(0x00);
				buffer.writeC(heading);
				buffer.writeH(0x0000);
				buffer.writeH(0x0000);
				buffer.writeC(attackType);
				buffer.writeH(gfx);
				buffer.writeH(0x00);
				buffer.writeH(0x00);
				break;
			}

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
