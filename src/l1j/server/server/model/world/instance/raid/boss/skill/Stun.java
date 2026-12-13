// 레이드 보스의 공격 대상에게 기절 효과를 적용하고 지속 시간을 계산한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.shared.GameRandom;

public class Stun extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return Stun.class.getName();
    }

    @Override
    protected void processAction(CNPC own, User pc){

        int time = calcStunTime();
        pc.setSkillEffect(CSkillId.SHOCK_STUN, time);
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_STUN, true);
        pc.receiveDamage(own, calcDamage(own, pc));
        SC_DoActionGFX.send(pc.getNetConnection(), pc.getId(), ActionCodes.ACTION_Damage);
        SC_DoActionGFX.broadcast(pc, ActionCodes.ACTION_Damage);
    }

    private int calcStunTime(){
        return GameRandom.nextInt(Math.max(1, RaidLoadManager.MRS_BS_STUN_MAX - RaidLoadManager.MRS_BS_STUN_MIN)) + RaidLoadManager.MRS_BS_STUN_MIN;
    }
}
