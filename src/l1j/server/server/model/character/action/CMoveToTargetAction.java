package l1j.server.server.model.character.action;

import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PlaySupport2019;

public final class CMoveToTargetAction extends CNewAction {

    CMoveToTargetAction(CCreatureController controller) {
        super(controller);
    }

    @Override
    public boolean OnStart() {
        SetDistance();
        AddTimer(1);
        return true;
    }

    @Override
    public boolean OnTick(long nowMs) {
        final L1PcInstance actor = controller.actor();
        if (actor == null || actor.isDead()) {
            return true;
        }

        final int targetId = controller.i0();
        final CWorldObject obj = CWorld.getInstance().findObject(targetId);
        if (controller.isForceAttack() && PlaySupport2019.rejectHuntTarget(actor, targetId, obj)) return true;
        if (!(obj instanceof L1Character)) {
            return true;
        }

        final L1Character target = (L1Character) obj;
        if (target.isDead()
                || target.getMapId() != actor.getMapId()
                || target.isInvisble()) {
            return true;
        }

        if (actor.getTileLineDistance(target)
                <= actor.getAttackRang()) {
            if (controller.isForceAttack()) {
                controller.Attack(
                        target.getId(),
                        target.getX(),
                        target.getY(),
                        true);
            }
            return true;
        }

        final int heading = actor.targetDirection(target.getX(), target.getY());
        final long step = controller.MoveStepDirect(
                actor.getX(), actor.getY(), heading, nowMs);

        if (step == CMoveAction.BLOCKED) {
            controller.EnterMoveToTargetWait(1);
        } else if (step == CMoveAction.MOVED) {
            AddTimer(1);
        } else {
            final long waitMillis = (step - 1L) / 1_000_000L + 1L;
            AddTimer(controller.millisToTicks(waitMillis));
        }
        return false;
    }

    @Override
    public void OnEnd(boolean bFinishedWell) {
    }

    public boolean OnLostTarget(int id, boolean byUser) {
        return id == controller.i0();
    }

    public boolean OnTargetOutOfSight(int id) {
        return id == controller.i0();
    }

    public void SetDistance() {
        // L1은 actor.getAttackRang()을 실시간 사용한다.
    }

    public void SetValidPendingAction() {
        // pending validation은 CCreatureController가 owner thread에서 직렬화한다.
    }

    public void SetMoving() {
    }
}
