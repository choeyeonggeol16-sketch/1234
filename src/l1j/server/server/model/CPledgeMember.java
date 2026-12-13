// 혈맹원 명단의 항목을 현재 접속한 캐릭터와 연결한다.
package l1j.server.server.model;

import l1j.server.server.model.Instance.User;

abstract class CPledgeMember {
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
