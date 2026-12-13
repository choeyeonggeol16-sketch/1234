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


/** Random-location teleport, including random clan mass teleport and action packets. */
final class TeleportRandomTravel {
    private TeleportRandomTravel() {}
    static void doRandomTeleport(User pc, int skillId, CItem consumeItem) {
        final CLocation loc = pc.randomLocation(200, true);
        final int x = loc.getX();
        final int y = loc.getY();
        final short mapId = (short) loc.getMapId();

        if (consumeItem != null) {
            TeleportItemPayment.use(pc, consumeItem, x, y, mapId, false, () -> {
                try {
                    pc.cancelAbsoluteBarrier();
                } finally {
                    pc.cancelMoebius();
                }
            }, true);
        } else {
            executeRandomTeleport(pc, skillId, x, y, mapId);
        }
    }


    static void executeRandomTeleport(User pc, int skillId,
                                              int x, int y, short mapId) {
        if (skillId == CSkillId.MASS_TELEPORT) {
            doMassTeleportRandom(pc, x, y, mapId);
        } else if (skillId == CSkillId.TELEPORT) {
            startAction(pc);
            pc.TeleportToLocation(x, y, mapId, pc.getHeading(), 169, true, true);
        } else {
            pc.TeleportToLocation(x, y, mapId, pc.getHeading(), 169, true, false);
        }
    }


    static void doMassTeleportRandom(User pc, int x, int y, short mapId) {
        final int clanId = pc.getClanid();
        if (clanId == 0) { // 원본도 clan 체크 있었음
            startAction(pc);
            pc.TeleportToLocation(x, y, mapId, pc.getHeading(), 169, true, true);
            return;
        }

        final CMap map = CWorldMap.getInstance().getMap(mapId);
        startAction(pc);

        try (var neighbors = CWorld.getInstance().GetNeighborUsers(pc, 3)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User m = neighbors.get(index);
                if (m == null) continue;
                if (m.getClanid() != clanId) continue;
                if (m.getId() == pc.getId()) continue;
                if (m.isPrivateShop()) continue;

                int nx = x + GameRandom.nextInt(3) + 1;
                int ny = y + GameRandom.nextInt(3) + 1;

                if (map.isInMap(nx, ny) && map.isPassable(nx, ny)) {
                    m.TeleportToLocation(nx, ny, mapId, m.getHeading(), 169, true, true);
                } else {
                    m.TeleportToLocation(x, y, mapId, m.getHeading(), 169, true, true);
                }
            }
        }

        int nx = x + GameRandom.nextInt(3) + 1;
        int ny = y + GameRandom.nextInt(3) + 1;

        if (map.isInMap(nx, ny) && map.isPassable(nx, ny)) {
            pc.TeleportToLocation(nx, ny, mapId, pc.getHeading(), 169, true, true);
        } else {
            pc.TeleportToLocation(x, y, mapId, pc.getHeading(), 169, true, true);
        }
    }

    static void startAction(User pc) {
    	SC_DoActionGFX.send(
    	        pc.getNetConnection(),
    	        pc.getId(),
    	        19);

    	SC_DoActionGFX.broadcast(
    	        pc,
    	        19);
    }
}
