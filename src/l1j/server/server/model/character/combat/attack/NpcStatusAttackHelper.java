// NPC 공격에 따른 상태 이상 발동 여부를 판정하고 적용한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.character.effect.poison.ParalysisPoison;
import l1j.server.server.model.character.effect.poison.SilencePoison;
import l1j.server.server.shared.GameRandom;

public final class NpcStatusAttackHelper {

    private NpcStatusAttackHelper() {}

    private static final int POISON_NORMAL   = 1;
    private static final int POISON_SILENCE  = 2;
    private static final int POISON_PARALYZE = 4;

    private static final int NORMAL_TICK_MS = 3000;
    private static final int NORMAL_DMG     = 5;
    private static final int NORMAL_DUR_MS  = 30000;

    public static boolean tryApplyNpcStatusAttack(CNPC npc, CCreature attacker, CCreature target) {
        return tryApplyNpcStatusAttack(npc, attacker, target, 15);
    }

    public static boolean tryApplyNpcStatusAttack(CNPC npc, CCreature attacker, CCreature target, int chancePct) {
        if (npc == null || attacker == null || target == null) return false;

        final int poisonAtk = npc.getNpcTemplate().get_poisonatk();
        if (poisonAtk != 0) {
            if (!rollPct(chancePct)) return false;
            return applyPoisonAtk(poisonAtk, attacker, target);
        }
        return false;
    }

    private static boolean applyPoisonAtk(int poisonAtk, CCreature attacker, CCreature target) {
        switch (poisonAtk) {
            case POISON_NORMAL:
                DamagePoison.doInfection(attacker, target, NORMAL_TICK_MS, NORMAL_DMG, false, NORMAL_DUR_MS);
                return true;

            case POISON_SILENCE:
                SilencePoison.doInfection(target);
                return true;
            case POISON_PARALYZE:
                ParalysisPoison.doInfection(target, 9999);
                return true;

            default:
                return false;
        }
    }

    public static boolean rollPct(int pct) {
        if (pct <= 0) return false;
        if (pct >= 100) return true;
        return GameRandom.nextInt(100) < pct;
    }
}
