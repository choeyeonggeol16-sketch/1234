package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CPledgeJoin;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_LeavePledge {
    private CS_LeavePledge() {}

    public static void handle(CUserSocket client) {
        CPledgeJoin.LeavePledge(client);
    }

    /** Existing tutorial/automatic-leave callers retain their entry point. */
    public static void leaveClanMember(CPledge clan, User player) {
        CPledgeJoin.LeaveMember(clan, player);
    }
}
