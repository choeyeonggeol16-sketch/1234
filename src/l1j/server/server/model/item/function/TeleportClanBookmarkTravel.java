package l1j.server.server.model.item.function;

import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;

import l1j.server.Config;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.BookmarkSlot;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.ClientAutomationSession;


/** Bookmark mass teleport nearby clan-member fanout. */
final class TeleportClanBookmarkTravel {
    private TeleportClanBookmarkTravel() {}
    static void teleportClanMembersAroundBookmarkMass(User pc,
                                                             int bx, int by, short mapId,
                                                             CMap map) {
        final int clanId = pc.getClanid();
        if (clanId == 0) return;

        try (var neighbors = CWorld.getInstance().GetNeighborUsers(pc, 3)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User m = neighbors.get(index);
                if (m == null) continue;
                if (m.getClanid() != clanId) continue;
                if (m.getId() == pc.getId()) continue;
                if (m.isPrivateShop()) continue;

                int nx = bx + GameRandom.nextInt(3) + 1;
                int ny = by + GameRandom.nextInt(3) + 1;

                if (map.isInMap(nx, ny) && map.isPassable(nx, ny)) {
                    m.TeleportToLocation(nx, ny, mapId, m.getHeading(), 169, true, true);
                } else {
                    m.TeleportToLocation(bx, by, mapId, m.getHeading(), 169, true, true);
                }
            }
        }
    }
}
