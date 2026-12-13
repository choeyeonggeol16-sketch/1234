package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.CDoppelganger;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.CCreature;

/**
 * 공격 action.
 *
 * 객체를 생성하지 않는 stateless 구현이며,
 * target/current/pending/combat state는 L1NpcInstance가 보유한다.
 */
public final class CNpcAttackAction {

    private CNpcAttackAction() {
    }

    /**
     * action 진입.
     * current action을 ATTACK으로 바꾸고 시작 hook을 한 번 실행한다.
     */
    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_ATTACK);

        onStart(creature);
    }

    /**
     * action 시작 시 한 번만 호출된다.
     *
     * 이전 추격에서 남은 blocked 상태를 제거한다.
     */
    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcMoveToTargetAction.clearBlocked(creature);
    }

    /**
     * 한 번의 공격 tick.
     *
     * RUNNING : Effect/Skill/기본 공격을 실행했으며 ATTACK 유지
     * DONE    : 공격 사거리 이탈
     * INVALID : target/action 전제가 깨짐
     */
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

        // ATTACK key once. No BoostDown occurs merely on retarget.
        if (creature instanceof CMonster) {
            CDesirePQ.boostExecutedAttack((CMonster) creature, target);
        }

        // 기존 전투 우선순위: Effect -> Skill -> 기본 공격.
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

    /**
     * Effect -> Skill 우선순위를 유지하는 공용 전투 primitive.
     *
     * MoveToTargetAction도 같은 로직을 사용한다.
     *
     * CSkillAction2 객체를 NPC가 소유하지 않는다.
     * 이미 MobSkillTable에 로드된 CMobSkill 정의를 static executor가 사용한다.
     */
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

        // Direction and heading are virtual hooks. Either can hand control
        // to a successor during both continuous attacks and chase completion.
        final int generation = creature.npcActionGeneration();
        final int direction = creature.targetDirection(target.getX(), target.getY());
        if (!ownsAttack(creature, target, generation)) return;
        CNpcMoveToTargetAction.clearBlocked(creature);
        creature.setHeading(direction);
        if (ownsAttack(creature, target, generation)) creature.attackTarget(target);
    }

    /**
     * action 종료 처리.
     *
     * DONE    : 완료된 타겟의 공격을 종료하고 다음 욕구 선택으로 전환
     * INVALID : 아직 같은 타겟일 때에만 무효 타겟을 정리
     */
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
            // An AttackFinished completion belongs to the captured target.
            // Never interrupt an action already selected for a newer target.
            // The CIO wheel resumes desire selection on the next owner tick.
            if (creature.getTarget() == target) {
                CNpcController.think(creature);
            }
            return;

        case CNpcController.RESULT_INVALID:
            // Clearing a stale attack must not clear or reset a newer target.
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
