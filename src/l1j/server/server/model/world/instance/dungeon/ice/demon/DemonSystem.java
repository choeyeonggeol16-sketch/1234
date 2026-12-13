// 얼음 데몬을 상대하는 동굴 던전을 시작한다.
package l1j.server.server.model.world.instance.dungeon.ice.demon;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.dungeon.ice.CIceCaveDungeon;

public final class DemonSystem {
    private static final DemonSystem INSTANCE = new DemonSystem();

    private DemonSystem() {}

    public static DemonSystem getInstance() {
        return INSTANCE;
    }

    public void startDemon(User pc) {
        CIceCaveDungeon.Type.DEMON.start(pc);
    }
}
