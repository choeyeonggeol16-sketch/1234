// 레이드 보스의 공격 대상에게 설정된 피해를 적용한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;

public class AttackSkill extends TargetedRaidBossSkill {
    @Override
    public String toString() {
        return AttackSkill.class.getName();
    }

    @Override
    public void action(CNPC owner, ArrayList<User> targets) {
        super.action(owner, targets);
    }

    @Override
    public void actionNoDelay(CNPC owner, ArrayList<User> targets) {
        super.actionNoDelay(owner, targets);
    }

    @Override
    protected void processAction(CNPC owner, User target) {
        target.receiveDamageWithMotion(owner, Math.max(0, calcDamage(owner, target)));
    }
}
