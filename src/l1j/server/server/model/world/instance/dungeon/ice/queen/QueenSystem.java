// 얼음 여왕을 상대하는 동굴 던전을 시작한다.
package l1j.server.server.model.world.instance.dungeon.ice.queen;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.dungeon.ice.CIceCaveDungeon;

public final class QueenSystem {
    private static final QueenSystem INSTANCE = new QueenSystem();

    private QueenSystem() {}

    public static QueenSystem getInstance() {
        return INSTANCE;
    }

    public void startQueen(User pc) {
        CIceCaveDungeon.Type.QUEEN.start(pc);
    }
}
