// 파티원이 탈퇴할 때 공통 파티 이탈 절차를 호출한다.
package l1j.server.server.shared;

import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.User;

public class Party extends CParty {
    @Override
    public void leaveMember(User pc) {
        leave(pc, false, false);
    }
}
