package l1j.server.server.model.Instance;

import l1j.server.Config;
import l1j.server.server.model.item.doll.CDoll;
import l1j.server.server.model.item.function.ItemBonusHooks;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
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
            // Snapshot only on configured replacement, as before.
            final Object[] snapshot = pc.getDollList().values().toArray();
            for (Object value : snapshot) {
                if (value instanceof L1DollInstance doll) despawn(doll);
            }
        }
        final L1DollInstance doll = new L1DollInstance(npc, pc, item.get_item_level(), def,
                item.getId(), L1DollInstance.DOLL_TIME / 1000);
        doll.activateDoll();
        final long sound = SC_SkillSound.pack(doll.getId(), 5935);
        SC_SkillSound.sendPacked(pc, sound);
        SC_SkillSound.broadcastFastPacked(pc, sound);
        SC_DOLL_ON_OFF.sendCreate(pc, doll, item, L1DollInstance.DOLL_TIME / 1000, true);
    }

    /** All expiry, manual release and world-removal callers share one retire gate. */
    public static void despawn(L1DollInstance doll) {
        if (doll == null || !doll.activation.retire()) return;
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
}
