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
        // [TEST] S_OnlyEffect 임시 주석 처리
        /*if(_effectId > 0){
            S_OnlyEffect oe = new S_OnlyEffect(pc.getId(), _effectId);
            pc.sendPackets(oe, false);
            Broadcaster.broadcastPacket(pc, oe);
        }*/

        if(pc.hasSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID))
            pc.removeSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID);
        pc.setSkillEffect(RaidLoadManager.MRS_BS_DEATHPOTION_ID, RaidLoadManager.MRS_BS_DEATHPOTION_TIME);
    }
}
