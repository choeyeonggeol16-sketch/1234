package l1j.server.server.model.item.function;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.shared.GameRandom;

public final class TeleportUseService {

    private TeleportUseService() {}

    /** Ordinary GM teleport; keeps the original client/PSS checks. */
    public static boolean canBypassMapRestrictions(User pc) {
        return AreaBasedRule.canBypassTeleportMapRestrictions(pc);
    }

    // --- allocations 제거용 상수 ---
    private static final int EQUIP_PRECISE_TELEPORT[] = { 20288, 900111 };

    // =========================================================
    // Public API (아이템용)
    // =========================================================
    public static void clickItem(User pc, int itemId,
                                 int bookmarkX, int bookmarkY, short bookmarkMapId,
                                 CItem consumeItem) {
        if (pc == null) return;

        try {
            if (!TeleportItemRules.preCheckTeleportState(pc)) return;

            final boolean hasBookmark = (bookmarkX != 0);

            if (hasBookmark) {
                if (!TeleportItemRules.isValidBookmark(pc, bookmarkX, bookmarkY, bookmarkMapId)) {
                    if (itemId == 40100) {
                        if (!TeleportItemRules.canRandomTeleportHere(pc)) {
                            return;
                        }
                        TeleportRandomTravel.doRandomTeleport(pc, 0, consumeItem);
                    } else {
                        SC_ServerMessage.send(pc, 79);
                        pc.RejectTeleportRequest();
                    }
                    return;
                }

                if (!AreaBasedRule.canEscapeWithTeleportRules(pc)) {
                    SC_ServerMessage.send(pc, 79);
                    pc.RejectTeleportRequest();
                    return;
                }
                if (consumeItem != null) {
                    TeleportItemPayment.use(pc, consumeItem, bookmarkX, bookmarkY, bookmarkMapId, false, () -> {
                        try {
                            pc.cancelAbsoluteBarrier();
                        } finally {
                            pc.cancelMoebius();
                        }
                    }, true);
                } else {
                    pc.TeleportToLocation(bookmarkX, bookmarkY, bookmarkMapId, pc.getHeading(), 169, true, false);
                }
                return;
            }

            if (!TeleportItemRules.canRandomTeleportHere(pc)) {
                            return;
                        }
            TeleportRandomTravel.doRandomTeleport(pc, 0, consumeItem);

        } finally {
            if (consumeItem == null) {
                pc.cancelAbsoluteBarrier();
                pc.cancelMoebius();
            }
        }
    }

    // =========================================================
    // Public API (스킬 TELEPORT/MASS_TELEPORT용)
    // =========================================================
    public static void handleSkillTeleport(User pc,
                                           int skillId,
                                           int bookmarkX, int bookmarkY, short bookmarkMapId) {
        if (pc == null) return;

        try {
            if (!TeleportItemRules.preCheckTeleportState(pc)) 
            	return;

            final boolean hasBookmark = (bookmarkX != 0);

            if (hasBookmark) {
                if (!TeleportItemRules.isValidBookmark(pc, bookmarkX, bookmarkY, bookmarkMapId)
                        || !AreaBasedRule.canEscapeWithTeleportRules(pc)) {
                    SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
                    SC_ServerMessage.send(pc, 79);
                    pc.RejectTeleportRequest();
                    return;
                }

                final CMap map = CWorldMap.getInstance().getMap(bookmarkMapId);

                if (skillId == CSkillId.MASS_TELEPORT) {
                    TeleportClanBookmarkTravel.teleportClanMembersAroundBookmarkMass(pc, bookmarkX, bookmarkY, bookmarkMapId, map);
                }
                final boolean precise = pc.getInventory().checkEquippedAtOnce(EQUIP_PRECISE_TELEPORT);
                if (precise) {
                    pc.TeleportToLocation(bookmarkX, bookmarkY, bookmarkMapId, pc.getHeading(), 169, true, true);
                } else {
                    int nx = bookmarkX + GameRandom.nextInt(15);
                    int ny = bookmarkY + GameRandom.nextInt(15);
                    if (map.isInMap(nx, ny) && map.isPassable(nx, ny)) {
                        pc.TeleportToLocation(nx, ny, bookmarkMapId, pc.getHeading(), 169, true, true);
                    } else {
                        pc.TeleportToLocation(bookmarkX, bookmarkY, bookmarkMapId, pc.getHeading(), 169, true, true);
                    }
                }
                return;
            }

            if (!TeleportItemRules.canRandomTeleportHere(pc)) {
                            return;
                        }
            TeleportRandomTravel.doRandomTeleport(pc, skillId, null);

        } finally {
        	pc.cancelAbsoluteBarrier();
        	pc.cancelMoebius();
        }
    }

    // =========================================================
    // pre-check
    // =========================================================


    // =========================================================
    // Bookmark validate
    // =========================================================


    // =========================================================
    // Map restrictions for RANDOM teleport
    // =========================================================


    // =========================================================
    // Random teleport execution
    // =========================================================




  
    // =========================================================
    // 스킬 북마크 MASS: 주변 분산
    // =========================================================


    // =========================================================
    // Packets / consume
    // =========================================================


}
