package l1j.server.server.model.Instance;

import java.util.ArrayList;

import l1j.server.Config;
import l1j.server.server.model.character.teleport.CCharacterTeleport;
import l1j.server.server.model.item.doll.CDoll;
import l1j.server.server.model.item.function.ItemBonusHooks;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_DOLL_ON_OFF;
import l1j.server.server.templates.L1Npc;

/** Single summon/despawn path for a lightweight L1 world projection. */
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

    /** Executed on the player's existing serialized controller. */
    public static long followOnOwner(L1DollInstance doll) {
        if (!doll.isActive()) return 500L;
        final L1PcInstance pc = doll.getMaster();
        if (!doll.hasCurrentOwner(pc) || pc.isDead() || pc.isInvisble()
                || doll.activation.expiresAtNanos - System.nanoTime() <= 0L
                || pc.getMapId() == 30000 || pc.getMapId() == 30001) {
            despawn(doll);
            return 500L;
        }
        // Dolls move on the PC owner and have no pending NPC transfer to wait for.
        if (pc.get_teleport()) return 40L;
        final var map = pc.getMap();
        if (map != doll.getMap()) {
            if (map == null) return 300L;
            if (!CCharacterTeleport.canTakePets(pc, map)) {
                despawn(doll);
                return 500L;
            }
            CCharacterTeleport.moveDoll(pc, doll, map, pc.getX(), pc.getY());
            return 300L;
        }
        return doll.followStep();
    }

    /** Rare wheel admission failure repairs on the existing PC heartbeat. */
    public static void repairTimers(L1PcInstance pc) {
        final var dolls = pc.getDollList();
        if (dolls.isEmpty()) return;
        ArrayList<L1DollInstance> stale = null;
        for (L1DollInstance doll : dolls.values()) {
            if (doll == null || !doll.isActive()) continue;
            if (doll.hasCurrentOwner(pc)) {
                doll.repairTimer();
            } else {
                // A discarded owner callback cannot release the old doll's timer state.
                if (stale == null) stale = new ArrayList<>(2);
                stale.add(doll);
            }
        }
        if (stale != null) {
            for (L1DollInstance doll : stale) {
                if (!doll.hasCurrentOwner(pc)) despawn(doll);
            }
        }
    }
}
