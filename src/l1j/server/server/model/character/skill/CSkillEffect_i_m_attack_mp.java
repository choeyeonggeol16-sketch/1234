package l1j.server.server.model.character.skill;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;

/** Instant MP damage and transfer through the affected creatures' vital updates. */
public final class CSkillEffect_i_m_attack_mp {
    private CSkillEffect_i_m_attack_mp() {}

    public static void applyManaDrain(L1Character caster, L1Character target, int amount) {
        final int drained = switch (target) {
            case L1PcInstance player -> player.receiveManaDamage(caster, amount);
            case L1NpcInstance npc -> npc.receiveManaDrain(caster, amount);
            default -> 0;
        };
        if (drained <= 0) return;

        if (caster instanceof L1PcInstance player) {
            player.ApplyItemTriggerMp(drained);
        } else if (caster instanceof L1NpcInstance npc) {
            npc.changeNpcMp(drained);
        }
    }
}
