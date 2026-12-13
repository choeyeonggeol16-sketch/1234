// 트루 타겟의 대상 표식을 부여하고 해제한다.
package l1j.server.server.model.character.skill;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public final class TrueTargetManager {

    private TrueTargetManager() {
    }

    public static void apply(
            final User caster,
            final CCreature newTarget,
            final int durationMs) {

        if (caster == null || newTarget == null) {
            return;
        }

        final int newTargetId = newTarget.getId();
        final int oldTargetId = caster.getTrueTargetId();

        if (oldTargetId == newTargetId) {
            newTarget.setSkillEffect(CSkillId.TRUE_TARGET, durationMs);
            return;
        }

        if (oldTargetId != 0) {

            final CWorldObject oldObj =
                    CWorld.getInstance()
                            .findObject(oldTargetId);

            if (oldObj instanceof CCreature) {

                final CCreature oldTarget =
                        (CCreature) oldObj;

                oldTarget.removeSkillEffect(CSkillId.TRUE_TARGET);

                if (oldTarget instanceof User targetPc) {
                	targetPc.setTrueTarget(0);
                }
            }
        }

        caster.setTrueTargetId(newTargetId);

        newTarget.setSkillEffect( CSkillId.TRUE_TARGET, durationMs);
    }

    public static void clear(
            final User caster) {

        if (caster == null) {
            return;
        }

        final int targetId = caster.getTrueTargetId();

        if (targetId == 0) {
            return;
        }

        caster.clearTrueTargetId();

        final CWorldObject obj =
                CWorld.getInstance()
                        .findObject(targetId);

        if (!(obj instanceof CCreature)) {
            return;
        }

        final CCreature target = (CCreature) obj;

        target.removeSkillEffect(CSkillId.TRUE_TARGET);

        if (target instanceof User targetPc) {
        	targetPc.setTrueTarget(0);
        }
    }
}
