package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;

public class AttackSkill extends TargetedRaidBossSkill {
    @Override
    public String toString() {
        return AttackSkill.class.getName();
    }

    @Override
    public void action(L1NpcInstance owner, ArrayList<L1PcInstance> targets) {
        super.action(owner, targets);
    }

    @Override
    public void actionNoDelay(L1NpcInstance owner, ArrayList<L1PcInstance> targets) {
        super.actionNoDelay(owner, targets);
    }

    @Override
    protected void processAction(L1NpcInstance owner, L1PcInstance target) {
        target.receiveDamageWithMotion(owner, Math.max(0, calcDamage(owner, target)));
    }
}
