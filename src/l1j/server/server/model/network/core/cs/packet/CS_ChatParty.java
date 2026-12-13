// 파티원에게 채팅 메시지를 전달한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CChatParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Party;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class CS_ChatParty {

    private CS_ChatParty() {}

    public static void handle(CUserSocket client, int type, String name) {

        if (client == null) {
            return;
        }

        final User pc = client.getActiveChar();

        if (pc == null || pc.isGhost()) {
            return;
        }

        switch (type) {
            case 0:
                handleKick(pc, name);
                return;

            case 1:
                if (pc.isInChatParty()) {
                    final CChatParty party = pc.getChatParty();

                    if (party != null) {
                        party.leaveMember(pc);
                    }
                }
                return;

            case 2:
            case 4:
            case 5:
                sendPartyInfo(pc);
                return;

            default:
                return;
        }
    }

    private static void handleKick(User pc, String name) {

        if (name == null || name.isEmpty()) {
            return;
        }

        if (!pc.isInChatParty()) {
            SC_ServerMessage.send(pc, 425);
            return;
        }

        final CChatParty chatParty = pc.getChatParty();

        if (chatParty == null) {
            return;
        }

        if (!chatParty.isLeader(pc)) {
            SC_ServerMessage.send(pc, 427);
            return;
        }

        final User target = CWorld.getInstance().getPlayer(name);

        if (target == null) {
            SC_ServerMessage.send(pc, 109, name);
            return;
        }

        if (pc.getId() == target.getId()) {
            return;
        }

        if (chatParty.isMember(target)) {
            chatParty.kickMember(target);
        } else {
            SC_ServerMessage.send(pc, 426, name);
        }
    }

    private static void sendPartyInfo(User pc) {

        final CChatParty chatParty = pc.getChatParty();
        final User leader = chatParty == null ? null : chatParty.getLeader();

        if (leader != null) {
            SC_Party.sendHypertext(pc, "party", pc.getId(),
                    leader.getName(), chatParty.getMembersNameList());
        } else {
            SC_Party.sendHypertext(pc, "party", pc.getId());
        }
    }
}
