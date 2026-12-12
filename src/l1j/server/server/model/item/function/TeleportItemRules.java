package l1j.server.server.model.item.function;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Item and skill teleport restrictions. Original ordering/message behavior retained. */
final class TeleportItemRules {
    private static final int[] TOWER_KEYS = {
        830022, 830023, 830024, 830025, 830026, 830027, 830028, 830029, 830030, 830031
    };

    private TeleportItemRules() {}

    static boolean preCheckTeleportState(L1PcInstance pc) {
        try {

    		if (pc.hasSkillEffect(L1SkillId.쉐도우제약)) {
            pc.RejectTeleportRequest();
    			return false;
    		}
    		if (pc.hasSkillEffect(L1SkillId.버닝샷)) {
    			SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
            pc.RejectTeleportRequest();
    			return false;
    		}
        	// 스킬 상태나 어떠한 경우에 실패처리
        	
        } catch (Throwable ignore) {}
        return true;
    }

    static boolean isValidBookmark(L1PcInstance pc, int x, int y, short mapId) {
        return pc.getUserBookmark().CanUseBookmark(pc, x, y, mapId);
    }

    static boolean canRandomTeleportHere(L1PcInstance pc) {
        final int mapId = pc.getMapId();
        final int towerBase = AreaBasedRule.randomTeleportTowerBase(mapId);
        if (towerBase != 0) {
            final L1ItemInstance need = pc.getInventory().GetFirstItemByClassID(TOWER_KEYS[mapId - towerBase]);
            final L1ItemInstance alt = pc.getInventory().GetFirstItemByClassID(towerBase == 101 ? 560028 : 4100135);
            if (need != null || alt != null) return true;
            SC_ServerMessage.send(pc, 276);
            pc.RejectTeleportRequest();
            return false;
        }

        if (AreaBasedRule.isRestrictedRandomTeleportMap(mapId)
                && !AreaBasedRule.canBypassTeleportMapRestrictions(pc)) {
            pc.RejectTeleportRequest();
            SC_ServerMessage.send(pc, 276);
            return false;
        }

        L1Map map = pc.getMap();
        if (AreaBasedRule.canRandomTeleportByMap(pc, map)
                || (pc.getInventory().HaveItemByClassId(900111) && map.isRuler())) {
            return true;
        }
        pc.RejectTeleportRequest();
        SC_ServerMessage.send(pc, 276);
        return false;
    }
}
