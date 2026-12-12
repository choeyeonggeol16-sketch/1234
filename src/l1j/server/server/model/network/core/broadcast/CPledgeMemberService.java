package l1j.server.server.model.network.core.broadcast;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1ExcludingList;
import l1j.server.server.model.network.core.connection.CUserSocket;

/** One stateless service for all three native pledge chat channels. */
@FunctionalInterface
public interface CPledgeMemberService {
    CPledgeMemberService CHAT = CPledgeMemberService::ServeChat;

    void Serve(L1Clan pledge, L1PcInstance recipient, L1PcInstance speaker,
            int channel, CAsyncSendConstBuffer shared);

    private static boolean IsOfficer(L1PcInstance pc) {
        final int rank = pc.getClanRank();
        return rank == L1Clan.군주 || rank == L1Clan.수호;
    }

    private static void ServeChat(L1Clan pledge, L1PcInstance recipient, L1PcInstance speaker,
            int channel, CAsyncSendConstBuffer shared) {
        if (shared == null || speaker.getClan() != pledge || speaker.isLogoutStarted()) return;
        final CUserSocket socket = recipient.getNetConnection();
        final int stamp = recipient.getSessionStamp();
        if (socket == null || !socket.isCurrentCharacter(recipient)) return;
        if (recipient.IsInBlockList(L1ExcludingList.CHAT, speaker.getId(), speaker.getName())) return;
        switch (channel) {
            case 4 -> { }
            case 13 -> { if (!IsOfficer(speaker) || !IsOfficer(recipient)) return; }
            case 17 -> { if (!speaker.isCrown() || speaker.getId() != pledge.getLeaderId()) return; }
            default -> { return; }
        }
        if (recipient.getSessionStamp() != stamp || recipient.getClan() != pledge) return;
        try {
            // Native shared-send rechecks the socket and online roster after
            // freezing the writer and immediately before FIFO admission.
            shared.sendClanMember(socket, recipient, pledge, true);
        } catch (RuntimeException failure) {
            Logger.getLogger(CPledgeMemberService.class.getName()).log(Level.FINE, "Pledge chat send", failure);
        }
    }
}
