// 지배의 탑에서 귀환 주문서의 조건과 이동을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public class DominationTowerReturnHandler {

    private static final DominationTowerReturnHandler instance = new DominationTowerReturnHandler();
    public static DominationTowerReturnHandler getInstance() { return instance; }

    private DominationTowerReturnHandler() {}

    public boolean handleReturn(User pc, CItem item) {
        if (pc == null || item == null) return false;

        if (TowerTeleportRestriction.rejectIfBlocked(pc)) return false;

        if (pc.getMapId() == 13005) {
            SC_SystemMessage.send(pc, "이곳에서 사용할 수 없습니다.");
            return false;
        }

        final int destX, destY, destMap;
        final int currentMap = pc.getMapId();
        switch (currentMap) {
            case 12852 -> { destX = 32728; destY = 32800; destMap = 12852; }
            case 12853 -> { destX = 32721; destY = 32803; destMap = 12853; }
            case 12854 -> { destX = 32724; destY = 32802; destMap = 12854; }
            case 12855 -> { destX = 32597; destY = 32863; destMap = 12855; }
            case 12856 -> { destX = 32592; destY = 32866; destMap = 12856; }
            case 12857 -> { destX = 32602; destY = 32865; destMap = 12857; }
            case 12858 -> { destX = 32604; destY = 32866; destMap = 12858; }
            case 12859 -> { destX = 32593; destY = 32866; destMap = 12859; }
            case 12860 -> { destX = 32602; destY = 32866; destMap = 12860; }
            case 12861 -> { destX = 32732; destY = 32802; destMap = 12861; }
            case 12862 -> { destX = 32639; destY = 32797; destMap = 12862; }
            default -> {
                if (!AreaBasedRule.canEscapeOrGm(pc)) {
                    SC_ServerMessage.send(pc, 647);
                    return false;
                }
                final CSetting settings = CSetting.getInstance();
                final long point = settings.GetEscapePoint(pc);
                destX = settings.GetRestartX(point);
                destY = settings.GetRestartY(point);
                destMap = settings.GetRestartMap(point);
            }
        }

        TeleportItemPayment.use(pc, item, destX, destY, destMap, pc.getAutoHunt(),
                () -> pc.cancelAbsoluteBarrier(), true);
        return true;
    }
}
