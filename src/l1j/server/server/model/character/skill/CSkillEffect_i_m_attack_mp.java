package l1j.server.server.model.character.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;

/** Instant MP damage and transfer through the affected creatures' vital updates. */
public final class CSkillEffect_i_m_attack_mp {
    private CSkillEffect_i_m_attack_mp() {}

    public static void applyManaDrain(CCreature caster, CCreature target, int amount) {
        final int drained = switch (target) {
            case User player -> player.receiveManaDamage(caster, amount);
            case CNPC npc -> npc.receiveManaDrain(caster, amount);
            default -> 0;
        };
        if (drained <= 0) return;

        if (caster instanceof User player) {
            player.ApplyItemTriggerMp(drained);
        } else if (caster instanceof CNPC npc) {
            npc.changeNpcMp(drained);
        }
    }
}
