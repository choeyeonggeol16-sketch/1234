// 레이드 보스의 공격 대상에게 마비 독을 적용한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.poison.ParalysisPoison;

public class ParalPoison extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return ParalPoison.class.getName();
    }

    @Override
    protected void processAction(CNPC own, User pc){

        ParalysisPoison.doInfection(pc, 9998);
    }
}
