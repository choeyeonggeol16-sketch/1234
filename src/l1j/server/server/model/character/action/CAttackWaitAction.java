// 공격 대기 시간을 처리하고 다음 동작으로 넘긴다.
package l1j.server.server.model.character.action;

import l1j.server.server.model.Instance.User;

public final class CAttackWaitAction extends CNewAction {

    CAttackWaitAction(CCreatureController controller) {
        super(controller);
    }

    @Override
    public boolean OnStart() {
        AddTimer(Math.max(1, controller.i3()));
        return true;
    }

    @Override
    public boolean OnTick(long nowMs) {
        final User actor = controller.actor();
        if (actor == null
                || actor.isDead()
                || actor.getNetConnection() == null
                || !actor.getNetConnection().isConnected()) {
            return true;
        }

        if (controller.HasPendingAction()) {
            return true;
        }

        controller.ResumeAttackFromWait();
        return false;
    }
}
