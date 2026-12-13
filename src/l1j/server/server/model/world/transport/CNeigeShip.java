// 승선권과 탑승 가능 시각을 확인하고 승하선 위치로 이동시킨다.
package l1j.server.server.model.world.transport;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.gametime.CGameTime;

public final class CNeigeShip {
    private static final int BOARDING_DURATION = 1500;
    private static final int[] BOARDING_STARTS = {
        -83970, -78570, -73170, -67770, -62370, -56982, -51576, -46176,
        -40776, -35376, -29976, -24576, -19176, -13776, -8376, -2976
    };

    private CNeigeShip() {}

    public static void join(User pc) {
        if (pc.getInventory().HaveItemByClassId(40303, 1) && isBoardingTime())
            pc.TeleportToLocation(32731, 32797, 447, 4, 169, false, false);
    }

    public static void out(User pc) {
        if (isBoardingTime())
            pc.TeleportToLocation(32751, 32873, 445, 7, 169, false, false);
    }

    private static boolean isBoardingTime() {
        int time = CGameTime.getSecondOfDay() - 86_400;
        for (int start : BOARDING_STARTS) {
            if (time >= start && time < start + BOARDING_DURATION) return true;
        }
        return false;
    }
}
