package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.shared.GameRandom;
/** shock stun. **/
public class Stun extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return Stun.class.getName();
    }

    @Override
    protected void processAction(L1NpcInstance own, L1PcInstance pc){
    	
        int time = calcStunTime();
        pc.setSkillEffect(L1SkillId.SHOCK_STUN, time);
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, true);
        pc.receiveDamage(own, calcDamage(own, pc));
        SC_DoActionGFX.send(pc.getNetConnection(), pc.getId(), ActionCodes.ACTION_Damage);
        SC_DoActionGFX.broadcast(pc, ActionCodes.ACTION_Damage);
    }

    private int calcStunTime(){
        return GameRandom.nextInt(Math.max(1, RaidLoadManager.MRS_BS_STUN_MAX - RaidLoadManager.MRS_BS_STUN_MIN)) + RaidLoadManager.MRS_BS_STUN_MIN;
    }
}
