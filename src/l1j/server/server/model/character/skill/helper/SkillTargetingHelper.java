package l1j.server.server.model.character.skill.helper;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.templates.CSkillData;

public final class SkillTargetingHelper {

    private SkillTargetingHelper() {
    }

    // =========================================================
    // Attack Skill
    // =========================================================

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

    // =========================================================
    // Base Target Rule
    // =========================================================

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

        /*
         * NPC -> PC 타입일 경우
         * PC / PET / SUMMON / COMPANION 허용.
         */
        if (calcType == su.tfCalcTypeNpcPc()) {

            if (cha instanceof User
                    || cha instanceof CSummon
                    || cha instanceof CCompanion) {

                return true;
            }
        }

        boolean ok = false;

        // =====================================================
        // TARGET_TO_PC
        // =====================================================

        if ((targetTo & CSkillData.TARGET_TO_PC)
                == CSkillData.TARGET_TO_PC) {

            if (cha instanceof User) {
                ok = true;
            }
        }

        // =====================================================
        // TARGET_TO_NPC
        // =====================================================

        if ((targetTo & CSkillData.TARGET_TO_NPC)
                == CSkillData.TARGET_TO_NPC) {

            if (cha instanceof CMonster
                    || cha instanceof CNPC
                    || cha instanceof CSummon
                    || cha instanceof CCompanion) {

                ok = true;
            }
        }

        // =====================================================
        // TARGET_TO_PET
        // =====================================================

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

            /*
             * RETURN_TO_NATURE:
             * 자기 펫이 아닌 소환체.
             */
            if (su.tfSkillId()
                    == CSkillId.RETURN_TO_NATURE) {

                return masterId != myId;
            }

            return masterId == myId;
        }

        return ok;
    }

    // =========================================================
    // Controllable
    // =========================================================

    public static boolean isControllable(
            final CWorldObject obj) {

        return obj instanceof CSummon
                || obj instanceof CCompanion;
    }

    public static boolean isPcOrControllable(
            final CWorldObject obj) {

        return obj instanceof User
                || isControllable(obj);
    }

    // =========================================================
    // Master ID
    // =========================================================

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

            if (obj instanceof CCompanion) {

                return ((CCompanion) obj)
                        .get_master_id();
            }

        } catch (Throwable ignore) {
        }

        return 0;
    }
}