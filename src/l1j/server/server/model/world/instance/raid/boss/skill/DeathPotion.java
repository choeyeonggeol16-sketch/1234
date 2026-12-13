// 레이드 보스가 대상에게 거는 물약 저주의 지속 시간을 갱신한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class DeathPotion extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return DeathPotion.class.toString();
    }

    @Override
    protected void processAction(CNPC own, User pc){

        if(pc.hasSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID))
            pc.removeSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID);
        pc.setSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID, RaidLoadManager.MRS_BS_DEATHPOTION_TIME);
    }
}
