// 레이드 보스가 대상을 자신의 위치로 불러들이는 효과를 시작한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;

public class ReCall extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return ReCall.class.getName();
    }

    @Override
    protected void processAction(CNPC own, User pc){

        pc.StartRaidRecall(own);
    }
}
