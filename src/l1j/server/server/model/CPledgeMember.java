package l1j.server.server.model;

import l1j.server.server.model.Instance.User;

/** Online state of a roster entry. The public character fields remain on CPledge.ClanMember. */
abstract class CPledgeMember {
    // Temporary position guarded by the owning list. Never retain a player or a socket.
    int m_nOnlineIndex;

    abstract int GetDBID();

    final User FindOnlineMember(CWorld world, int clanId) {
        if (world.findObject(GetDBID()) instanceof User pc
                && pc.getClanid() == clanId
                && pc.getOnlineStatus() == 1
                && !pc.isLogoutStarted()
                && world.isOnlinePlayer(pc)) return pc;
        return null;
    }
}
