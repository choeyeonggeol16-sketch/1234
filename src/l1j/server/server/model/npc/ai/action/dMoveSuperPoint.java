// NPC가 정해진 경유지를 차례로 이동하며 각 지점에서 대기하도록 한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CSuperPoint;
import l1j.server.server.model.npc.ai.CSuperPointManager;
import l1j.server.server.utils.GameUtils;

final class dMoveSuperPoint {
    private dMoveSuperPoint() {}

    static boolean waiting(CNPC npc) {
        return npc._moveSuperPointContext != null && npc._moveSuperPointContext.resumeAt != 0;
    }

    static void onTick(CNPC npc, long now) {
        final CSuperPoint path = CSuperPointManager.Find(npc);
        if (path == null || !CDesirePQ.canMoveSuperPoint(npc)
                || !CWorld.getInstance().hasRecognizePlayerFast(npc)
                || (npc instanceof CMonster monster
                    && (CNpcGetItemAction.prepareMonsterItem(monster, now)
                        || !CDesirePQ.isMoveAroundTop(monster, now)))) {
            CNpcController.think(npc);
            return;
        }
        if (!CCreatureSkillMod.CanMoveNpc(npc)) {
            CNpcController.sleep(npc, 300L);
            return;
        }
        var cursor = npc._moveSuperPointContext;
        if (cursor == null) npc._moveSuperPointContext = cursor = new CSuperPoint.MoveSuperPointContext();
        if (cursor.generation != path.Generation()) {
            cursor.generation = path.Generation();
            cursor.index = cursor.blocked = 0;
            cursor.resumeAt = 0;
            CNpcMoveAction.invalidatePath(npc);
        }
        if (now < cursor.resumeAt) {
            CNpcController.sleep(npc, Math.min(1000L, cursor.resumeAt - now));
            return;
        }
        cursor.resumeAt = 0;
        final var point = path.GetPath(cursor.index);
        if (npc.getX() == point.x() && npc.getY() == point.y()) {
            cursor.index = (cursor.index + 1) % path.Size();
            cursor.blocked = 0;
            cursor.resumeAt = now + point.delay();
            CNpcController.sleep(npc, Math.min(1000, Math.max(100, point.delay())));
            if (point.socialNumber() >= 0) SC_DoActionGFX.broadcast(npc, point.socialNumber());
            if (!point.message().isEmpty()) SC_NpcChatPacket.broadcastNpcFast(npc, npc, point.message(), 0);
            return;
        }

        int radius = npc.getMovementDistance();
        if (radius <= 0 && npc instanceof CMonster)
            radius = npc.getMaxHp() >= 100000 ? Config.Boss_Location : Config.Npc_Location;
        final int generation = npc.npcActionGeneration();
        if (radius <= 0 || Math.hypot(point.x() - npc.getHomeX(), point.y() - npc.getHomeY()) <= radius) {
            int dir = CNpcMoveAction.direction(npc, point.x(), point.y());
            if (dir >= 0 && dir < 8 && (radius <= 0 || Math.hypot(
                    npc.getX() + GameUtils.HEADING_TABLE_X[dir] - npc.getHomeX(),
                    npc.getY() + GameUtils.HEADING_TABLE_Y[dir] - npc.getHomeY()) <= radius)
                    && CNpcMoveAction.moveOneStep(npc, dir)) {
                cursor.blocked = 0;
                return;
            }
        }
        if (generation != npc.npcActionGeneration()) return;
        if (++cursor.blocked >= 5) {
            cursor.index = (cursor.index + 1) % path.Size();
            cursor.blocked = 0;
            CNpcMoveAction.invalidatePath(npc);
        }
        CNpcController.sleep(npc, 1000L);
    }
}
