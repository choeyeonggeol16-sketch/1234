// 혈맹원에게 보낼 알림과 명단을 구성한다.
package l1j.server.server.model.network.core.broadcast;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CExcludingList;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

@FunctionalInterface
public interface CPledgeMemberService {
    CPledgeMemberService CHAT = CPledgeMemberService::ServeChat;

    void Serve(CPledge pledge, User recipient, User speaker,
            int channel, CAsyncSendConstBuffer shared);

    private static boolean IsOfficer(User pc) {
        final int rank = pc.getClanRank();
        return rank == CPledge.군주 || rank == CPledge.수호;
    }

    private static void ServeChat(CPledge pledge, User recipient, User speaker,
            int channel, CAsyncSendConstBuffer shared) {
        if (shared == null || speaker.getClan() != pledge || speaker.isLogoutStarted()) return;
        final CUserSocket socket = recipient.getNetConnection();
        final int stamp = recipient.getSessionStamp();
        if (socket == null || !socket.isCurrentCharacter(recipient)) return;
        if (recipient.IsInBlockList(CExcludingList.CHAT, speaker.getId(), speaker.getName())) return;
        switch (channel) {
            case 4 -> { }
            case 13 -> { if (!IsOfficer(speaker) || !IsOfficer(recipient)) return; }
            case 17 -> { if (!speaker.isCrown() || speaker.getId() != pledge.getLeaderId()) return; }
            default -> { return; }
        }
        if (recipient.getSessionStamp() != stamp || recipient.getClan() != pledge) return;
        try {
            shared.sendClanMember(socket, recipient, pledge, true);
        } catch (RuntimeException failure) {
            Logger.getLogger(CPledgeMemberService.class.getName()).log(Level.FINE, "Pledge chat send", failure);
        }
    }
}
