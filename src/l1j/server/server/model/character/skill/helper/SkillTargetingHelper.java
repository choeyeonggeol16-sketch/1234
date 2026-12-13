// 스킬의 공격 유형과 기본 대상, 소환물 조종 가능 여부를 판별한다.
package l1j.server.server.model.character.skill.helper;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.templates.CSkillData;

public final class SkillTargetingHelper {

    private SkillTargetingHelper() {
    }

    public static boolean isAttackSkill(final CSkillUse su) {
        if (su == null) {
            return false;
        }

        final CSkillData skill = su.tfSkill();

        if (skill == null) {
            return false;
        }

        return "attack".equals(skill.getTarget())
                || skill.getType() == CSkillData.TYPE_ATTACK;
    }

    public static boolean baseTargetByTargetTo(
            final CSkillUse su,
            final CCreature cha) {

        if (su == null || cha == null) {
            return false;
        }

        final CSkillData skill =
                su.tfSkill();

        if (skill == null) {
            return false;
        }

        final int calcType =
                su.tfCalcType();

        final int targetTo =
                skill.getTargetTo();

        if (calcType == su.tfCalcTypeNpcPc()) {

            if (cha instanceof User
                    || cha instanceof CSummon
                    || cha instanceof CPet) {

                return true;
            }
        }

        boolean ok = false;

        if ((targetTo & CSkillData.TARGET_TO_PC)
                == CSkillData.TARGET_TO_PC) {

            if (cha instanceof User) {
                ok = true;
            }
        }

        if ((targetTo & CSkillData.TARGET_TO_NPC)
                == CSkillData.TARGET_TO_NPC) {

            if (cha instanceof CMonster
                    || cha instanceof CNPC
                    || cha instanceof CSummon
                    || cha instanceof CPet) {

                ok = true;
            }
        }

        if (!ok
                && (targetTo & CSkillData.TARGET_TO_PET)
                        == CSkillData.TARGET_TO_PET
                && su.tfUser() instanceof User) {

            final User player =
                    su.tfPlayer();

            final int myId =
                    player != null
                    ? player.getId()
                    : 0;

            final int masterId =
                    getMasterIdOrZero(cha);

            if (masterId == 0 || myId == 0) {
                return false;
            }

            if (su.tfSkillId()
                    == CSkillId.RETURN_TO_NATURE) {

                return masterId != myId;
            }

            return masterId == myId;
        }

        return ok;
    }

    public static boolean isControllable(
            final CWorldObject obj) {

        return obj instanceof CSummon
                || obj instanceof CPet;
    }

    public static boolean isPcOrControllable(
            final CWorldObject obj) {

        return obj instanceof User
                || isControllable(obj);
    }

    public static int getMasterIdOrZero(
            final CWorldObject obj) {

        if (obj == null) {
            return 0;
        }

        try {

            if (obj instanceof CSummon) {

                final CSummon summon =
                        (CSummon) obj;

                return summon.getMaster() != null
                        ? summon.getMaster().getId()
                        : 0;
            }

            if (obj instanceof CSupport) {

                final CSupport support =
                        (CSupport) obj;

                return support.getMaster() != null
                        ? support.getMaster().getId()
                        : 0;
            }

            if (obj instanceof CPet) {

                return ((CPet) obj)
                        .get_master_id();
            }

        } catch (Throwable ignore) {
        }

        return 0;
    }
}
