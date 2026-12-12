package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.datatables.CFriendsDb;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.L1CharName;

public final class CS_AddBuddy {
    private CS_AddBuddy() {}

    public static void handle(CUserSocket client, String charName) {
        if (client == null || charName == null || charName.isEmpty()) return;
        final L1PcInstance pc = client.getActiveChar();
        if (pc == null || pc.isLogoutStarted() || pc.isGhost() || charName.equalsIgnoreCase(pc.getName())) return;
        final long epoch = pc.getCacheDSessionEpoch();
        final L1CharName character = CUserDb.getInstance().GetCharName(charName);
        if (character == null) {
            // Preserve the previous case-insensitive duplicate result.
            CFriendsDb.getInstance().MakeFriendList(pc, friends -> {
                if (!current(client, pc, epoch)) return;
                if (friends.HasFriend(charName)) SC_ServerMessage.send(pc, 1052, charName);
                else SC_ServerMessage.send(pc, 109, charName);
            }, () -> {
                if (current(client, pc, epoch)) SC_SystemMessage.send(pc, "친구 목록을 불러오지 못했습니다.");
            });
            return;
        }
        if (character.getId() == pc.getId()) return;
        CFriendsDb.getInstance().EstablishFriendship(pc, character.getId(), character.getName(), result -> {
            if (!current(client, pc, epoch)) return;
            if (result == CFriendsDb.DUPLICATE) SC_ServerMessage.send(pc, 1052, charName);
            else if (result == CFriendsDb.FAILED) SC_SystemMessage.send(pc, "친구 등록에 실패했습니다.");
        });
    }
    private static boolean current(CUserSocket client, L1PcInstance pc, long epoch) {
        return client.isCurrentCharacter(pc) && !pc.isLogoutStarted() && pc.getCacheDSessionEpoch() == epoch;
    }
}
