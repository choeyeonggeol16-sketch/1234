// 감속과 가속 효과의 적용과 종료를 처리한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillId.GREATER_HASTE;
import static l1j.server.server.model.character.skill.CSkillId.HASTE;
import static l1j.server.server.model.character.skill.CSkillId.MOB_BERSERKERS;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SLOW_1;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SLOW_18;
import static l1j.server.server.model.character.skill.CSkillId.SLOW;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HASTE;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;

public final class MovementSpeedEffects {
    private static final int NORMAL = 0;
    private static final int HASTED = 1;
    private static final int SLOWED = 2;

    private MovementSpeedEffects() {}

    public static int activeSlow(CCreature target, int except) {
        if (except != SLOW && target.hasSkillEffect(SLOW)) return SLOW;
        if (except != MOB_SLOW_1 && target.hasSkillEffect(MOB_SLOW_1)) return MOB_SLOW_1;
        if (except != MOB_SLOW_18 && target.hasSkillEffect(MOB_SLOW_18)) return MOB_SLOW_18;
        return 0;
    }

    public static int activeHaste(CCreature target, int except) {
        if (except != HASTE && target.hasSkillEffect(HASTE)) return HASTE;
        if (except != GREATER_HASTE && target.hasSkillEffect(GREATER_HASTE)) return GREATER_HASTE;
        if (except != STATUS_HASTE && target.hasSkillEffect(STATUS_HASTE)) return STATUS_HASTE;
        return 0;
    }

    public static boolean appliedOnCast(CCreature target, int skillId) {
        return switch (skillId) {
            case SLOW, MOB_SLOW_1, MOB_SLOW_18 -> target.getMoveSpeed() == SLOWED;
            case HASTE, GREATER_HASTE -> target.getMoveSpeed() == HASTED && !hasEquippedHaste(target);
            default -> true;
        };
    }

    public static void endSlow(CCreature target, int skillId) {
        if (target.getMoveSpeed() != SLOWED || activeSlow(target, skillId) != 0) return;

        final int haste = activeHaste(target, 0);
        final boolean equipped = hasEquippedHaste(target);
        final boolean npcBerserk = target instanceof CNPC
                && target.hasSkillEffect(MOB_BERSERKERS);
        if (haste != 0 || equipped || npcBerserk) {
            target.setMoveSpeed(HASTED);
            if (target.getId() != 0) {
                if (target instanceof User pc) {
                    final int duration = haste == 0 ? 0
                            : Math.max(0, pc.getSkillEffectTimeSec(haste));
                    SC_SkillHaste.send(pc, pc.getId(), HASTED, duration);
                }
                SC_SkillHaste.broadcastFast(target, target.getId(), HASTED, 0);
            }
            return;
        }
        reset(target, true);
    }

    public static void endHaste(CCreature target, int skillId) {
        if (target.getMoveSpeed() != HASTED || hasEquippedHaste(target)
                || activeHaste(target, skillId) != 0) return;
        if (target instanceof CNPC && skillId != MOB_BERSERKERS && target.hasSkillEffect(MOB_BERSERKERS))
            return;

        final int slow = activeSlow(target, 0);
        if (slow != 0) {
            target.setMoveSpeed(SLOWED);
            if (target.getId() != 0) {
                if (target instanceof User pc) {
                    SC_SkillHaste.send(pc, pc.getId(), SLOWED,
                            Math.max(0, pc.getSkillEffectTimeSec(slow)));
                }
                SC_SkillHaste.broadcastFast(target, target.getId(), SLOWED, 0);
            }
            return;
        }
        reset(target, true);
    }

    public static boolean cancelSlowWithPotion(User pc) {
        final int slow = activeSlow(pc, 0);
        if (slow == 0) return false;
        pc.killSkillEffectTimer(slow);
        endSlow(pc, slow);
        return true;
    }

    private static boolean hasEquippedHaste(CCreature target) {
        return target instanceof User pc && pc.getHasteItemEquipped() > 0;
    }

    private static void reset(CCreature target, boolean broadcastNpc) {
        target.setMoveSpeed(NORMAL);
        if (target.getId() == 0) return;
        if (target instanceof User pc) {
            SC_SkillHaste.send(pc, pc.getId(), NORMAL, 0);
            SC_SkillHaste.broadcastFast(pc, pc.getId(), NORMAL, 0);
        } else if (broadcastNpc) {
            SC_SkillHaste.broadcastFast(target, target.getId(), NORMAL, 0);
        }
    }
}
