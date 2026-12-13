// 레이드 보스의 공격 대상에게 치유량 감소 효과를 적용한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class ReduceHeal extends TargetedRaidBossSkill{

    @Override
    public String toString(){
        return ReduceHeal.class.getName();
    }

    @Override
    public void processAction(CNPC own, User pc){

        if(pc.hasSkillEffect(RaidLoadManager.MRS_BS_REDUCEHEAL_ID))
            pc.removeSkillEffect(RaidLoadManager.MRS_BS_REDUCEHEAL_ID);
        pc.setSkillEffect(RaidLoadManager.MRS_BS_REDUCEHEAL_ID, RaidLoadManager.MRS_BS_REDUCEHEAL_TIME);
    }

}
