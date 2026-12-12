package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.CReplyChecker;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class CS_InvitePartyTarget {

	private CS_InvitePartyTarget() {
	}

	public static void handle(CUserSocket client, int type, int targetId, String targetName) {

		if (client == null) {
			return;
		}

		final L1PcInstance pc = client.getActiveChar();

		if (pc == null || pc.isGhost()) {
			return;
		}

		if (pc.getMapId() == 5554 || !pc.is_world()) {
			SC_SystemMessage.send(pc, "해당 맵에서는 파티 기능을 사용 할 수 없습니다.");
			return;
		}

		if (pc.getAutoHunt()) {
			SC_SystemMessage.send(pc, "현재 상태에서는 사용 할 수 없습니다.");
			return;
		}

		switch (type) {
			case 0:
			case 1:
			case 4:
			case 5:
				handleNormalPartyInvite(pc, type, targetId, targetName);
				return;
			case 2:
				handleChatPartyInvite(pc, targetName);
				return;
			case 3:
				handlePassLeader(pc, targetId);
				return;
			default:
				return;
		}
	}

	private static void handleNormalPartyInvite(L1PcInstance pc, int type, int targetId, String targetName) {

		CWorldObject targetObject;

		/*
		 * 4/5 = 이름 기반 초대
		 */
		if (type == 4 || type == 5) {
			if (targetName == null || targetName.isEmpty()) {
				SC_ServerMessage.send(pc, 109);
				return;
			}

			final L1PcInstance target = CWorld.getInstance().getPlayer(targetName);

			if (target == null) {
				SC_ServerMessage.send(pc, 109, targetName);
				return;
			}

			targetObject = target;

		} else {
			/*
			 * 0/1 = objectId 기반 초대
			 */
			targetObject = CWorld.getInstance().findObject(targetId);
		}

		if (!(targetObject instanceof L1PcInstance)) {
			return;
		}

		final L1PcInstance targetPc = (L1PcInstance) targetObject;

		if (pc.getId() == targetPc.getId()) {
			return;
		}

		if (targetPc.isInParty()) {
			SC_ServerMessage.send(pc, 415);
			return;
		}

		/*
		 * 이미 파티에 속해 있음.
		 */
        final var party = pc.getParty();
        if (party != null && !party.isLeader(pc)) {
            SC_ServerMessage.send(pc, 416);
            return;
        }
        final boolean auto = party == null ? (type == 1 || type == 5) : party.GetRoutingType() == 1;
        final int kind = auto ? CReplyChecker.RANDOM_PARTY : CReplyChecker.PARTY;
        if (!CReplyChecker.AttachReplyChecker(pc, targetPc, kind))
            SC_SystemMessage.send(pc, "이미 승인 대기 중이거나 초대할 수 없는 상태입니다.");
	}

	private static void handleChatPartyInvite(L1PcInstance pc, String targetName) {

		if (targetName == null || targetName.isEmpty()) {
			return;
		}

		final L1PcInstance targetPc = CWorld.getInstance().getPlayer(targetName);

		if (targetPc == null) {
			SC_ServerMessage.send(pc, 109, targetName);
			return;
		}

		if (pc.getId() == targetPc.getId()) {
			return;
		}

		if (targetPc.isInChatParty()) {
			SC_ServerMessage.send(pc, 415);
			return;
		}

		final var chatParty = pc.getChatParty();
		if (chatParty != null && !chatParty.isLeader(pc)) {
			SC_ServerMessage.send(pc, 416);
			return;
		}
        if (!CReplyChecker.AttachReplyChecker(pc, targetPc, CReplyChecker.CHAT_PARTY))
            SC_SystemMessage.send(pc, "이미 승인 대기 중이거나 초대할 수 없는 상태입니다.");
	}

	private static void handlePassLeader(L1PcInstance pc, int targetId) {

		final CWorldObject targetObject = CWorld.getInstance().findObject(targetId);

		if (!(targetObject instanceof L1PcInstance)) {
			return;
		}

		final L1PcInstance targetPc = (L1PcInstance) targetObject;

		if (pc.getId() == targetPc.getId()) {
			return;
		}

		if (!pc.isInParty()) {
			return;
		}

		if (!targetPc.isInParty()) {
			SC_ServerMessage.send(pc, 1696);
			return;
		}

		if (!pc.getParty().isLeader(pc)) {
			SC_ServerMessage.send(pc, 1697);
			return;
		}

		if (pc.getTileLineDistance(targetPc) >= 16) {
			SC_ServerMessage.send(pc, 1695);
			return;
		}

		final var currentParty = pc.getParty();
		if (currentParty != null) currentParty.HandOverMaster(pc, targetPc);
	}
}