package l1j.server.server.model.Instance;

import l1j.server.Config;
import l1j.server.server.model.item.doll.CDoll;
import l1j.server.server.model.item.function.ItemBonusHooks;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.npc.ai.action.CCreatureController;
import l1j.server.server.model.npc.ai.action.CNpcAI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_DOLL_ON_OFF;
import l1j.server.server.templates.L1Npc;

/** Single summon/despawn execution path. NPC projection remains L1-protocol-specific. */
public final class CDollHandler {
    private CDollHandler() {}

    public static L1DollInstance findActive(L1PcInstance pc, int itemObjectId) {
        for (L1DollInstance doll : pc.getDollList().values()) {
            if (doll != null && !doll.isDeleted() && doll.getItemObjId() == itemObjectId) return doll;
        }
        return null;
    }

    /** Called on the existing PC owner after the material receipt commits. */
    public static void summon(L1PcInstance pc, L1ItemInstance item, CDoll def,
            L1Npc npc, int maxCount, int sessionStamp) {
        if (pc.isLogoutStarted() || pc.getSessionStamp() != sessionStamp
                || pc.isDead() || pc.isInvisble()
                || pc.getInventory().GetByServerID(item.getId()) != item
                || findActive(pc, item.getId()) != null) return;
        final int mapId = pc.getMapId();
        if (mapId == 30000 || mapId == 30001 || mapId == 5490) return;
        if (def.getMaxLevelExclusive() > 0 && pc.getLevel() >= def.getMaxLevelExclusive()) return;
        if (pc.getDollList().size() >= maxCount) {
            if (!Config.인형소환유무) return;
            final Object[] snapshot = pc.getDollList().values().toArray();
            for (Object value : snapshot) {
                if (value instanceof L1DollInstance doll) despawn(doll);
            }
        }
        final L1DollInstance doll = new L1DollInstance(npc, pc, item.get_item_level(), def,
                item.getId(), L1DollInstance.DOLL_TIME / 1000);
        boolean activated = false;
        try {
            doll.activateDoll();
            activated = true;
            // A concurrent release cannot remove options or send OFF until
            // this owner has finished publishing the summon and its packets.
            if (!doll.isDeleted()) {
                final long sound = SC_SkillSound.pack(doll.getId(), 5935);
                SC_SkillSound.sendPacked(pc, sound);
                SC_SkillSound.broadcastFastPacked(pc, sound);
                SC_DOLL_ON_OFF.sendCreate(pc, doll, item, L1DollInstance.DOLL_TIME / 1000, true);
            }
        } finally {
            if (!activated) doll.activation.retire();
            if (doll.activation.finishActivation()) doll.startDollFollow();
            else cleanupRetired(doll);
        }
    }

    /** All expiry, manual release and world-removal callers share one retire gate. */
    public static void despawn(L1DollInstance doll) {
        if (doll == null || !doll.activation.retire()) return;
        cleanupRetired(doll);
    }

    private static void cleanupRetired(L1DollInstance doll) {
        final L1PcInstance pc = (L1PcInstance) doll.getMaster();
        try {
            if (pc != null) {
                try {
                    ItemBonusHooks.onDollRemoved(pc, doll);
                } finally {
                    try {
                        doll.handleDollOption(-1);
                    } finally {
                        pc.removeDoll(doll);
                    }
                }
                SC_DOLL_ON_OFF.sendCreate(pc, null, null, 0, false);
                final long sound = SC_SkillSound.pack(doll.getId(), 5936);
                SC_SkillSound.sendPacked(pc, sound);
                SC_SkillSound.broadcastFastPacked(pc, sound);
            }
        } finally {
            doll.removeWorldProjection();
        }
    }

    /** Normal follow on the existing NPC owner, after the unchanged AI preflight.
     * No companion action ticket or second action deadline is installed. */
    public static long followOnOwner(L1DollInstance doll, long nowMs) {
        if (!doll.isActive() || !doll.aiEngineIsRunning()) return -1L;
        if (doll.waitingForOwnerTeleport()) return nowMs + 40L;
        if (doll._castingSkill.get()) return nextFollow(doll, nowMs, 200L);
        final int paralysisTime = doll.getParalysisTime();
        if (paralysisTime > 0) {
            doll.setParalysisTime(0);
            doll.setParalyzed(false);
            return nextFollow(doll, nowMs, paralysisTime);
        }
        if (doll.isParalyzed() || doll.isSleeped()
                || doll.hasSkillEffect(L1SkillId.STATUS_FREEZE)) {
            return nextFollow(doll, nowMs, 200L);
        }
        final int generation = doll.npcActionGeneration();
        final boolean stop = doll.noTarget();
        // A synchronous movement callback may have installed a new action.
        if (generation != doll.npcActionGeneration()
                || !doll.isActive() || !doll.aiEngineIsRunning()) return -1L;
        if (stop) {
            CCreatureController.set(doll, CCreatureController.ACTION_NOTHING);
            CNpcAI.stopFromController(doll);
            return -1L;
        }
        return nextFollow(doll, nowMs, doll.getSleepTime());
    }

    private static long nextFollow(L1DollInstance doll, long nowMs, long delay) {
        doll.setSleepTime(delay);
        final long due = nowMs + Math.max(100L, delay);
        doll._nextAllowedTickMs = due;
        return due;
    }
}
