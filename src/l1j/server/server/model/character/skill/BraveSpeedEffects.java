// 용기 계열 가속 효과의 속도와 종료 처리를 관리한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillId.BLOOD_LUST;
import static l1j.server.server.model.character.skill.CSkillId.DANCING_BLADES;
import static l1j.server.server.model.character.skill.CSkillId.FOCUS_WAVE;
import static l1j.server.server.model.character.skill.CSkillId.HOLY_WALK;
import static l1j.server.server.model.character.skill.CSkillId.HURRICANE;
import static l1j.server.server.model.character.skill.CSkillId.MOB_BERSERKERS;
import static l1j.server.server.model.character.skill.CSkillId.MOVING_ACCELERATION;
import static l1j.server.server.model.character.skill.CSkillId.SAND_STORM;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_ELFBRAVE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FRUIT;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;

public final class BraveSpeedEffects {
    private static final int[] SPEED_SOURCES = {
        STATUS_FRUIT, HOLY_WALK, MOVING_ACCELERATION, STATUS_ELFBRAVE, STATUS_BRAVE, BLOOD_LUST, MOB_BERSERKERS
    };
    private static final int[] VISUAL_ONLY = {FOCUS_WAVE, HURRICANE, SAND_STORM, DANCING_BLADES};

    private BraveSpeedEffects() {}

    public static void cancelTimer(User pc, int skillId) {
        if (skillId == FOCUS_WAVE) {
            pc.removeSkillEffect(skillId);
            return;
        }
        pc.killSkillEffectTimer(skillId);
        onEnd(pc, skillId);
    }

    public static void onEnd(CCreature target, int ending) {
        final int current = target.getBraveSpeed();
        int source = 0;
        int speed = 0;
        for (int id : SPEED_SOURCES) {
            if (id == ending || !target.hasSkillEffect(id)) continue;
            final int candidate = speedFor(target, id);
            if (source == 0 || candidate == current) {
                source = id;
                speed = candidate;
            }
            if (id == STATUS_FRUIT || candidate == current) break;
        }
        target.setBraveSpeed(speed);
        if (!(target instanceof User pc) || target.getId() == 0) return;

        final int focusMode = pc.getFocusWaveBraveMode();
        if (source != STATUS_FRUIT) {
            for (int id : VISUAL_ONLY) {
                if (id != ending && (id == FOCUS_WAVE ? focusMode != 0 : pc.hasSkillEffect(id))) {
                    source = id;
                    break;
                }
            }
        }
        final int mode = switch (source) {
            case FOCUS_WAVE -> focusMode;
            case HURRICANE -> 9;
            case BLOOD_LUST -> 6;
            case STATUS_ELFBRAVE -> 3;
            case SAND_STORM, DANCING_BLADES -> 1;
            default -> speed;
        };
        final int duration = source == 0 ? 0 : Math.max(0, pc.getSkillEffectTimeSec(source));
        SC_SkillBrave.send(pc, pc.getId(), mode, duration);
        SC_SkillBrave.broadcastFast(pc, pc.getId(), mode, 0);
    }

    private static int speedFor(CCreature target, int source) {
        return switch (source) {
            case STATUS_FRUIT -> target.isPassive(PassiveID.DARK_HORSE.toInt()) ? 3 : 4;
            case HOLY_WALK, MOVING_ACCELERATION -> 4;
            case STATUS_BRAVE -> target instanceof User pc ? pc.getStatusBraveMode() : 1;
            default -> 1;
        };
    }
}
