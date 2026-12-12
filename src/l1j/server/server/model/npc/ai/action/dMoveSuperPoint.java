package l1j.server.server.model.npc.ai.action;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CSuperPoint;
import l1j.server.server.model.npc.ai.CSuperPointManager;
import l1j.server.server.utils.GameUtils;

/** One step per existing CIO action deadline. Patrol never teleports or overrides a hate target. */
final class dMoveSuperPoint {
    private dMoveSuperPoint() {}

    static boolean waiting(L1NpcInstance npc) {
        return npc._moveSuperPointContext != null && npc._moveSuperPointContext.resumeAt != 0;
    }

    static void onTick(L1NpcInstance npc, long now) {
        final CSuperPoint path = CSuperPointManager.Find(npc);
        if (path == null || !CDesirePQ.canMoveSuperPoint(npc)
                || !CWorld.getInstance().hasRecognizePlayerFast(npc)
                || (npc instanceof L1MonsterInstance monster
                    && (CGetItemAction.prepareMonsterItem(monster, now)
                        || !CDesirePQ.isMoveAroundTop(monster, now)))) {
            CCreatureController.think(npc);
            return;
        }
        if (!CCreatureSkillMod.CanMoveNpc(npc)) {
            CCreatureController.sleep(npc, 300L);
            return;
        }
        var cursor = npc._moveSuperPointContext;
        if (cursor == null) npc._moveSuperPointContext = cursor = new CSuperPoint.MoveSuperPointContext();
        if (cursor.generation != path.Generation()) {
            cursor.generation = path.Generation();
            cursor.index = cursor.blocked = 0;
            cursor.resumeAt = 0;
            CMoveAction.invalidatePath(npc);
        }
        if (now < cursor.resumeAt) {
            CCreatureController.sleep(npc, Math.min(1000L, cursor.resumeAt - now));
            return;
        }
        cursor.resumeAt = 0;
        final var point = path.GetPath(cursor.index);
        if (npc.getX() == point.x() && npc.getY() == point.y()) {
            // Consume arrival before notifications. A wake during a pause cannot replay it.
            cursor.index = (cursor.index + 1) % path.Size();
            cursor.blocked = 0;
            cursor.resumeAt = now + point.delay();
            CCreatureController.sleep(npc, Math.min(1000, Math.max(100, point.delay())));
            if (point.socialNumber() >= 0) SC_DoActionGFX.broadcast(npc, point.socialNumber());
            if (!point.message().isEmpty()) SC_NpcChatPacket.broadcastNpcFast(npc, npc, point.message(), 0);
            return;
        }

        int radius = npc.getMovementDistance();
        if (radius <= 0 && npc instanceof L1MonsterInstance)
            radius = npc.getMaxHp() >= 100000 ? Config.Boss_Location : Config.Npc_Location;
        final int generation = npc.npcActionGeneration();
        // Apply ordinary pathing, occupancy and movement speed. Enforce the original leash
        // against the actual spawn home (randomized spawns can differ from the TSV origin).
        if (radius <= 0 || Math.hypot(point.x() - npc.getHomeX(), point.y() - npc.getHomeY()) <= radius) {
            int dir = CMoveAction.direction(npc, point.x(), point.y());
            if (dir >= 0 && dir < 8 && (radius <= 0 || Math.hypot(
                    npc.getX() + GameUtils.HEADING_TABLE_X[dir] - npc.getHomeX(),
                    npc.getY() + GameUtils.HEADING_TABLE_Y[dir] - npc.getHomeY()) <= radius)
                    && CMoveAction.moveOneStep(npc, dir)) {
                cursor.blocked = 0;
                return;
            }
        }
        if (generation != npc.npcActionGeneration()) return;
        if (++cursor.blocked >= 5) {
            cursor.index = (cursor.index + 1) % path.Size();
            cursor.blocked = 0;
            CMoveAction.invalidatePath(npc);
        }
        CCreatureController.sleep(npc, 1000L);
    }
}
