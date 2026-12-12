package l1j.server.server.model.character.skill;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;

public final class TrueTargetManager {

    private TrueTargetManager() {
    }

    /**
     * 캐스터의 트루타겟 지정.
     * 같은 타겟:
     * - 기존 효과 제거 안 함
     * - 지속시간만 갱신
     * 
     * 다른 타겟:
     * - 이전 타겟 효과 제거
     * - 새 타겟 적용
     *
     * 자기 자신도 정상 처리.
     */
    public static void apply(
            final User caster,
            final CCreature newTarget,
            final int durationMs) {

        if (caster == null || newTarget == null) {
            return;
        }

        final int newTargetId = newTarget.getId();
        final int oldTargetId = caster.getTrueTargetId();

        // =====================================================
        // 같은 타겟 재지정
        // =====================================================
        if (oldTargetId == newTargetId) {
            newTarget.setSkillEffect(CSkillId.TRUE_TARGET, durationMs);
            return;
        }

        // =====================================================
        // 기존 타겟이 있을 경우
        // =====================================================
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

        // =====================================================
        // 새 타겟 저장
        // =====================================================
        caster.setTrueTargetId(newTargetId);

        // 새 효과 적용
        newTarget.setSkillEffect( CSkillId.TRUE_TARGET, durationMs);
    }

    /**
     * 캐스터의 현재 트루타겟 완전 해제.
     */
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