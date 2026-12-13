// 펫에게 내릴 수 있는 명령 목록을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_PetCtrlMenu {
	private SC_PetCtrlMenu() {}

	public static boolean send(User receiver, CNPC npc, boolean open) {
		return receiver != null && send(receiver.getNetConnection(), receiver, npc, open);
	}

	public static boolean send(User receiver, User statePc, CNPC npc, boolean open) {
		return receiver != null && send(receiver.getNetConnection(), statePc, npc, open);
	}

	public static boolean send(CUserSocket client, User pc, CNPC npc, boolean open) {
		if (client == null || !client.isConnected() || npc == null || pc == null ) return false;
		final CUserSocket connection = client;
		if (connection == null || !connection.isClientConnected()) return false;
		final int petListSize = pc.getPetList() == null ? 0 : pc.getPetList().size();
		final int npcObjId = npc.getId();
		final int mapId = npc.getMapId(), x = npc.getX(), y = npc.getY();
		final String nameId = npc.getNameId() == null ? "" : npc.getNameId();
		final CIOFrame frame = connection.beginDirectFrame(44 + (nameId.length() << 1));
		if (frame == null) return false;
		boolean committed = false;
		try {
			final Assemble buffer = frame.buffer();

			buffer.writeC(Opcodes.S_VOICE_CHAT);
			buffer.writeC(0x0c);

			if (open) {
				buffer.writeH(petListSize * 3);
				buffer.writeD(0x00000000);
				buffer.writeD(npcObjId);
				buffer.writeH(mapId);
				buffer.writeH(0x0000);
				buffer.writeH(x);
				buffer.writeH(y);
				buffer.writeC(0x00);
				buffer.writeS(nameId);
			} else {
				buffer.writeH(petListSize * 3 - 3);
				buffer.writeD(0x00000001);
				buffer.writeD(npcObjId);
			}
			committed = connection.commitDirectFrame(frame);
			return committed;
		} finally {
			if (!committed) connection.abortDirectFrame(frame);
		}
	}

}
