package l1j.server.server.model.character.effect.poison;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;

/** Periodic poison damage, driven by the target's existing owner and CIO wheel. */
public final class DamagePoison extends PoisonEffect {
    private final CCreature attacker;
    private final int damageSpan;
    private final int damage;
    private final boolean tomahawk;
    private final int time;
    private boolean firstTick = true;

    private DamagePoison(CCreature attacker, CCreature target,
                         int damageSpan, int damage, boolean tomahawk, int time) {
        super(target);
        this.attacker = attacker;
        this.damageSpan = Math.max(1, damageSpan);
        this.damage = damage;
        this.tomahawk = tomahawk;
        this.time = time;
    }

    public static boolean canApply(CCreature target) {
        return isValidTarget(target);
    }

    public static boolean doInfection(CCreature attacker, CCreature target,
                                      int damageSpan, int damage, boolean tomahawk, int time) {
        return isValidTarget(target)
                && new DamagePoison(attacker, target, damageSpan, damage, tomahawk, time).install();
    }

    @Override
    protected long onApply() {
        if (tomahawk) {
            target.setSkillEffect(CSkillId.STATUS_TOMAHAWK, time);
        } else {
            if (target instanceof User pc)
                SC_PacketBox.send(pc, SC_PacketBox.POSION_ICON, pc, 1, 30);
            target.setSkillEffect(CSkillId.STATUS_POISON, time);
            target.setPoisonEffect(1);
        }
        // Preserve the original first damage tick without an interval wait.
        return tickDamage();
    }

    @Override
    protected long onTick() {
        return tickDamage();
    }

    private long tickDamage() {
        // Check only the status belonging to this poison instance.
        final int status = tomahawk ? CSkillId.STATUS_TOMAHAWK : CSkillId.STATUS_POISON;
        if (!firstTick && !target.hasSkillEffect(status)) return STOP;
        firstTick = false;
        if (target.hasSkillEffect(CSkillId.ICE_LANCE)
                || target.hasSkillEffect(CSkillId.MOB_COCA)
                || target.hasSkillEffect(CSkillId.MOB_BASILL)
                || target.hasSkillEffect(CSkillId.EARTH_BIND)) return STOP;

        if (target instanceof User pc) {
            pc.receivePeriodicDamage(attacker, damage, false);
            if (pc.isDead()) return STOP;
        } else if (target instanceof CMonster monster) {
            monster.receiveDamage(attacker, damage);
            if (monster.isDead()) return STOP;
        } else {
            // Preserve the base-character case: status remains until manually cured.
            return KEEP;
        }
        return damageSpan;
    }

    @Override
    protected void onCure() {
        if (tomahawk) {
            target.killSkillEffectTimer(CSkillId.STATUS_TOMAHAWK);
        } else {
            if (target instanceof User pc)
                SC_PacketBox.send(pc, SC_PacketBox.POSION_ICON, pc, 0, 0);
            target.setPoisonEffect(0);
            target.killSkillEffectTimer(CSkillId.STATUS_POISON);
        }
    }

    @Override
    public int getEffectId() {
        return 1;
    }
}
