package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1PcInstance;

/**
 * Legacy combat effects grouped by responsibility. 
 */
final class CombatSupportItems {
    
    private CombatSupportItems() {
    }
    
    public static int targetDirection(L1PcInstance pc, int tx, int ty) {
        float dis_x = Math.abs(pc.getX() - tx);
        float dis_y = Math.abs(pc.getY() - ty);
        float dis = Math.max(dis_x, dis_y);
        if (dis == 0) return pc.getHeading();
        int avg_x = (int)Math.floor((dis_x / dis) + 0.59F);
        int avg_y = (int)Math.floor((dis_y / dis) + 0.59F);
        int dir_x = 0;
        int dir_y = 0;
        if (pc.getX() < tx) dir_x = 1;
        if (pc.getX() > tx) dir_x = -1;
        if (pc.getY() < ty) dir_y = 1;
        if (pc.getY() > ty) dir_y = -1;
        if (avg_x == 0) dir_x = 0;
        if (avg_y == 0) dir_y = 0;
        if (dir_x == 1 && dir_y == -1) return 1;
        if (dir_x == 1 && dir_y == 0) return 2;
        if (dir_x == 1 && dir_y == 1) return 3;
        if (dir_x == 0 && dir_y == 1) return 4;
        if (dir_x == -1 && dir_y == 1) return 5;
        if (dir_x == -1 && dir_y == 0) return 6;
        if (dir_x == -1 && dir_y == -1) return 7;
        if (dir_x == 0 && dir_y == -1) return 0;
        return pc.getHeading();
    }
    
}
