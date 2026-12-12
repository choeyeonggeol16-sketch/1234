package l1j.server.server.model;

import l1j.server.server.model.Instance.L1PcInstance;

/** A listing is tied to one world registration and one login. It owns no player or party. */
record CPartyRoomInfo(int masterId, long smartId, int session, int minLevel, int maxLevel,
        String title, long partyId, long expiresAt) {
    boolean IsMaster(CWorld world, L1PcInstance pc) {
        return pc.getSessionStamp() == session && world.findObjectBySmartId(smartId) == pc;
    }

    boolean IsBetweenLevelLimit(int level) {
        return minLevel <= level && level <= maxLevel;
    }

    /** A solo advertiser may form a party. A former leader must post again after disbanding. */
    static int MemberCount(L1PcInstance pc, CParty party, long expectedParty) {
        if (party == null) return expectedParty == 0 ? 1 : 0;
        // GetLootIdentity is the party's stable, process-unique numeric ID.
        if (expectedParty != 0 && expectedParty != party.GetLootIdentity()) return 0;
        final CParty.Roster roster = party.GetAllMember();
        return roster.GetLeader() == pc ? roster.GetMemberCount() : 0;
    }
}
