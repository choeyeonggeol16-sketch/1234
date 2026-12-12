package l1j.server.server.shared;

import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.User;

public class Party extends CParty {
    @Override
    public void leaveMember(User pc) {
        leave(pc, false, false);
    }
}
