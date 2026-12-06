package l1j.server.server.model.world.instance.dungeon.ice.queen;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.instance.dungeon.ice.CIceCaveDungeon;

public final class QueenSystem {
    private static final QueenSystem INSTANCE = new QueenSystem();

    private QueenSystem() {}

    public static QueenSystem getInstance() {
        return INSTANCE;
    }

    public void startQueen(L1PcInstance pc) {
        CIceCaveDungeon.Type.QUEEN.start(pc);
    }
}
