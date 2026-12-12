package l1j.server.server.model.network.core.sc.packet;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_UseArrowSkill {

	private static final AtomicInteger SEQ =
			new AtomicInteger(0);

	private static final int WIRE_SIZE =
			CIOConfig.HEADER_SIZE + 33;

	private SC_UseArrowSkill() {
	}

	public static boolean send(
			CUserSocket client,
			int attackerId,
			int ox,
			int oy,
			int oh,
			int actId,
			int targetId,
			int spellGfx,
			int tx,
			int ty,
			boolean isHit) {

		final int seq = nextSeq();

		return send0(
				client,
				attackerId,
				ox,
				oy,
				oh,
				actId,
				targetId,
				spellGfx,
				tx,
				ty,
				isHit,
				seq);
	}

	public static boolean send(
			CUserSocket client,
			L1Character cha,
			int targetObj,
			int spellGfx,
			int x,
			int y,
			boolean isHit) {

		int attackerId = 0;
		int ox = 0;
		int oy = 0;
		int oh = 0;
		int actId = 1;

		if (cha != null) {
			attackerId = cha.getId();
			ox = cha.getX();
			oy = cha.getY();
			oh = cha.getHeading();

			actId =
					resolveActIdBySprite(
							cha.getCurrentSpriteId());
		}

		final int seq = nextSeq();

		return send0(
				client,
				attackerId,
				ox,
				oy,
				oh,
				actId,
				targetObj,
				spellGfx,
				x,
				y,
				isHit,
				seq);
	}

	public static boolean sendAndBroadcast(
			L1PcInstance pc,
			int targetObj,
			int spellGfx,
			int x,
			int y,
			boolean isHit) {

		if (pc == null) {
			return false;
		}

		return sendAndBroadcast(pc, pc.getX(), pc.getY(), pc.getHeading(),
				resolveActIdBySprite(pc.getCurrentSpriteId()), targetObj, spellGfx, x, y, isHit);
	}

	/** Send one projectile using the caller's captured attack geometry. */
	public static boolean sendAndBroadcast(L1PcInstance pc,
			int ox, int oy, int oh, int actId, int targetObj, int spellGfx,
			int x, int y, boolean isHit) {
		if (pc == null) return false;
		final int attackerId = pc.getId();
		final int seq = nextSeq();

		final boolean selfSent =
				send0(
						pc.getNetConnection(),
						attackerId, ox, oy, oh, actId,
						targetObj, spellGfx, x, y, isHit, seq);

        CSharedBroadcast.sendExtended(pc, CSharedBroadcast.FORMAT_ARROWSKILL, Opcodes.S_ATTACK, attackerId, ox, oy, oh, actId, targetObj, spellGfx, x, y, (isHit ? 1 : 0), seq, true);
        return selfSent;
}

	public static void broadcast(
			L1Character cha,
			int targetObj,
			int spellGfx,
			int x,
			int y,
			boolean isHit) {

		if (cha == null) {
			return;
		}

		final int attackerId = cha.getId();
		final int ox = cha.getX();
		final int oy = cha.getY();
		final int oh = cha.getHeading();

		final int actId =
				resolveActIdBySprite(
						cha.getCurrentSpriteId());

		final int seq = nextSeq();

        CSharedBroadcast.sendExtended(cha, CSharedBroadcast.FORMAT_ARROWSKILL, Opcodes.S_ATTACK, attackerId, ox, oy, oh, actId, targetObj, spellGfx, x, y, (isHit ? 1 : 0), seq, true);
}

	public static void broadcast(
			L1Character anchor,
			int attackerId,
			int ox,
			int oy,
			int oh,
			int actId,
			int targetId,
			int spellGfx,
			int tx,
			int ty,
			boolean isHit) {

		if (anchor == null) {
			return;
		}

		final int seq = nextSeq();

        CSharedBroadcast.sendExtended(anchor, CSharedBroadcast.FORMAT_ARROWSKILL, Opcodes.S_ATTACK, attackerId, ox, oy, oh, actId, targetId, spellGfx, tx, ty, (isHit ? 1 : 0), seq, true);
}

	static boolean send0(
			CUserSocket client,
			int attackerId,
			int ox,
			int oy,
			int oh,
			int actId,
			int targetId,
			int spellGfx,
			int tx,
			int ty,
			boolean isHit,
			int seq) {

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
			buffer.writeC(Opcodes.S_ATTACK);
			buffer.writeC(actId);
			buffer.writeD(attackerId);
			buffer.writeD(targetId);
			buffer.writeC(isHit ? 6 : 0);
			buffer.writeC(0x00);
			buffer.writeC(oh);
			buffer.writeD(seq);
			buffer.writeH(spellGfx);

			buffer.writeC(0);

			buffer.writeH(ox);
			buffer.writeH(oy);
			buffer.writeH(tx);
			buffer.writeH(ty);

			buffer.writeC(0);
			buffer.writeC(0);
			buffer.writeC(0);
			buffer.writeC(0);
			buffer.writeC(0);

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
	
	public static void sendToReceivers(
			ArrayList<CWorldObject> receivers,
			int attackerId,
			int ox,
			int oy,
			int oh,
			int actId,
			int targetId,
			int spellGfx,
			int tx,
			int ty,
			boolean isHit) {

		if (receivers == null || receivers.isEmpty()) {
			return;
		}

		final int seq = nextSeq();

        CSharedBroadcast.sendExtendedObjects(
                receivers,CSharedBroadcast.FORMAT_ARROWSKILL,Opcodes.S_ATTACK,
                attackerId,ox,oy,oh,actId,targetId,spellGfx,tx,ty,
                isHit?1:0,seq);
}

	private static int nextSeq() {
		return SEQ.incrementAndGet();
	}

	private static int resolveActIdBySprite(
			int spriteId) {

		switch (spriteId) {
		case 3860:
		case 15053:
			return 21;

		case 21090:
		case 21094:
			return 82;

		case 16198:
			return 18;

		default:
			return 1;
		}
	}



}
