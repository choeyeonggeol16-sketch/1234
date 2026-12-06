package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.community.CCommunity;

public final class CS_BoardList {
    private CS_BoardList() { }

    public static void handle(CUserSocket client, int objectId, int before) {
        CCommunity.RequestBBSList(client, objectId, before);
    }
}
