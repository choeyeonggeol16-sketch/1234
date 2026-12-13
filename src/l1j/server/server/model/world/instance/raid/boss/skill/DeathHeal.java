// 레이드 보스의 치유 저주를 대상에게 적용하고 상태 아이콘을 갱신한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class DeathHeal extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return DeathHeal.class.getName();
    }

    @Override
    public void processAction(CNPC own, User pc){
        if(pc.hasSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID)){
            pc.removeSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID);
            SC_InventoryIcon.icoReset(pc, RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME / 1000, false);
        }else
            SC_InventoryIcon.icoNew(pc, RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME / 1000, false);
        pc.setSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME);
    }
}
