// 공격 대상을 확인하고 전투 기술이나 기본 공격을 실행한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.npc.CDoppelganger;
import l1j.server.server.model.npc.ai.CDesirePQ;

public final class CNpcAttackAction {

    private CNpcAttackAction() {
    }

    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_ATTACK);

        onStart(creature);
    }

    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcMoveToTargetAction.clearBlocked(creature);
    }

    public static byte onTick(
            final CNPC creature,
            final CCreature target) {

        if (creature == null || target == null) {
            return CNpcController.RESULT_INVALID;
        }

        final int generation = creature.npcActionGeneration();
        if (creature.isDead()
                || creature.getCurrentHp() <= 0
                || creature.getHiddenStatus()
                        != CNPC.HIDDEN_STATUS_NONE) {
            return CNpcController.RESULT_STOP;
        }

        if (target.isDead()
                || target.getCurrentHp() <= 0
                || target.getMapId() != creature.getMapId()
                || !creature.canSeeCombatTarget(target)) {
            return CNpcController.RESULT_INVALID;
        }

        if (!ownsAttack(creature, target, generation)) return CNpcController.RESULT_RUNNING;

        if (creature instanceof CMonster) {
            CDesirePQ.boostExecutedAttack((CMonster) creature, target);
        }

        if (tryCombatAbility(creature, target) || !ownsAttack(creature, target, generation)) {
            return CNpcController.RESULT_RUNNING;
        }

        if (!creature.isAttackPosition(
                target,
                creature.getAttackRange())) {

            return CNpcController.RESULT_DONE;
        }

        if (ownsAttack(creature, target, generation)) basicAttack(creature, target);
        return CNpcController.RESULT_RUNNING;
    }

    private static boolean ownsAttack(CNPC creature, CCreature target, int generation) {
        return CNpcController.ownsTargetAction(creature, target, generation, CNpcController.ACTION_ATTACK);
    }

    public static boolean tryCombatAbility(
            final CNPC creature,
            final CCreature target) {

        return creature instanceof CDoppelganger doppelganger && doppelganger.tryImitatedSkill(target)
                || dUseSkill.tryUse(creature, target);
    }

    public static void basicAttack(
            final CNPC creature,
            final CCreature target) {

        if (creature == null || target == null) {
            return;
        }

        final int generation = creature.npcActionGeneration();
        final int direction = creature.targetDirection(target.getX(), target.getY());
        if (!ownsAttack(creature, target, generation)) return;
        CNpcMoveToTargetAction.clearBlocked(creature);
        creature.setHeading(direction);
        if (ownsAttack(creature, target, generation)) creature.attackTarget(target);
    }

    public static void onEnd(
            final CNPC creature,
            final CCreature target,
            final byte result) {

        if (creature == null
                || CNpcController.currentAction(creature)
                        != CNpcController.ACTION_ATTACK) {
            return;
        }

        switch (result) {
        case CNpcController.RESULT_DONE:
            if (creature.getTarget() == target) {
                CNpcController.think(creature);
            }
            return;

        case CNpcController.RESULT_INVALID:
            if (creature.getTarget() == target) {
                creature.tagertClear();
            }
            return;

        case CNpcController.RESULT_RUNNING:
        case CNpcController.RESULT_BLOCKED:
        case CNpcController.RESULT_STOP:
        default:
            return;
        }
    }
}
