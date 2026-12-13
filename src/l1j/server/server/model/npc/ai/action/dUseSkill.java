// NPC의 기술 사용 요청을 평가하고 조건에 맞을 때 기술을 사용한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.effect.action.EffectModel;
import l1j.server.server.model.character.effect.action.loader.EffectModelLoader;
import l1j.server.server.model.npc.ai.CDesirePQ;

public final class dUseSkill {

    private dUseSkill() {
    }

    public static void onDesireTick(final CNPC creature) {
        if (creature == null
                || CNpcController.currentAction(creature)
                        != CNpcController.ACTION_USE_SKILL) {
            return;
        }
        if (!(creature instanceof CMonster)) {
            CNpcController.think(creature);
            return;
        }
        final CMonster monster = (CMonster) creature;
        final int skillId = CDesirePQ.activeSkillId(monster);
        final int targetId = CDesirePQ.activeSkillTargetId(monster);
        final CCreature target = CDesirePQ.activeSkillTarget(monster);
        if (skillId > 0 && target != null
                && !monster.isDead()
                && monster.getCurrentHp() > 0
                && monster.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                && !target.isDead()
                && target.getCurrentHp() > 0
                && target.getMapId() == monster.getMapId()
                && (targetId == 0 || !target.isInvisble()
                        || monster.getNpcTemplate().is_agrocoi())
                && CSkillAction2.skillUseSelected(monster, target, skillId)) {
            CNpcController.sleep(monster, CSkillAction2.getSleepTime(monster));
            CDesirePQ.UseSkillFinished(monster, targetId, skillId, true);
        } else {
            CDesirePQ.removeUseSkillDesire(monster, targetId, skillId);
        }
        if (CNpcController.currentAction(creature)
                == CNpcController.ACTION_USE_SKILL) {
            CNpcController.think(creature);
        }
    }

    public static boolean tryUse(
            final CNPC creature,
            final CCreature target) {

        if (creature == null || target == null
                || creature.isDead()
                || creature.getCurrentHp() <= 0
                || creature.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE
                || target.isDead()
                || target.getCurrentHp() <= 0
                || target.getMapId() != creature.getMapId()
                || (target.isInvisble() && !creature.getNpcTemplate().is_agrocoi())) {
            return false;
        }

        final EffectModel model =
                EffectModelLoader.getInstance()
                        .get(creature.getNpcId());

        if (model != null && model.isEffectSet()) {
            if (!model.runEffect(creature)) return false;
            CNpcController.sleep(creature, CSkillAction2.getSleepTime(creature) + 500L);
            return true;
        }

        if (CSkillAction2.skillUse(creature, target)) {
            CNpcController.sleep(
                    creature,
                    CSkillAction2.getSleepTime(creature));

            return true;
        }

        return false;
    }
}
