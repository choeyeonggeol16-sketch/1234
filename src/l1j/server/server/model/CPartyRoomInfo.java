// 파티 모집 글의 작성자와 레벨 제한, 만료 시각을 보관한다.
package l1j.server.server.model;

import l1j.server.server.model.Instance.User;

record CPartyRoomInfo(int masterId, long smartId, int session, int minLevel, int maxLevel,
        String title, long partyId, long expiresAt) {
    boolean IsMaster(CWorld world, User pc) {
        return pc.getSessionStamp() == session && world.findObjectBySmartId(smartId) == pc;
    }

    boolean IsBetweenLevelLimit(int level) {
        return minLevel <= level && level <= maxLevel;
    }

    static int MemberCount(User pc, CParty party, long expectedParty) {
        if (party == null) return expectedParty == 0 ? 1 : 0;
        if (expectedParty != 0 && expectedParty != party.GetLootIdentity()) return 0;
        final CParty.Roster roster = party.GetAllMember();
        return roster.GetLeader() == pc ? roster.GetMemberCount() : 0;
    }
}
