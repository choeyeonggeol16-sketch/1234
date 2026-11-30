package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class DeathHeal extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return DeathHeal.class.getName();
    }

    @Override
    public void processAction(L1NpcInstance own, L1PcInstance pc){
        // [TEST] S_OnlyEffect 임시 주석 처리 - 3.8 미지원 effectId 크래시 원인 확인용
        /*if(_effectId > 0){
            S_OnlyEffect oe = new S_OnlyEffect(pc.getId(), _effectId);
            pc.sendPackets(oe, false);
            Broadcaster.broadcastPacket(pc, oe);
        }*/
        if(pc.hasSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID)){
            pc.removeSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID);
            SC_InventoryIcon.icoReset(pc, RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME / 1000, false);
        }else
            SC_InventoryIcon.icoNew(pc, RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME / 1000, false);
        pc.setSkillEffect(RaidLoadManager.MRS_BS_DEATHHEAL_ID, RaidLoadManager.MRS_BS_DEATHHEAL_TIME);
    }
}
