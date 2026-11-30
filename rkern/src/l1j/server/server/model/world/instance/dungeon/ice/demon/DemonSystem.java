package l1j.server.server.model.world.instance.dungeon.ice.demon;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.instance.dungeon.ice.CIceCaveDungeon;

public final class DemonSystem {
    private static final DemonSystem INSTANCE = new DemonSystem();

    private DemonSystem() {}

    public static DemonSystem getInstance() {
        return INSTANCE;
    }

    public void startDemon(L1PcInstance pc) {
        CIceCaveDungeon.Type.DEMON.start(pc);
    }
}
