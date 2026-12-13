// 레이드 보스가 대상의 장착 무기를 손상시키고 결과를 알린다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public class WpBrk extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return WpBrk.class.getName();
    }

    @Override
    protected void processAction(CNPC own, User pc){
        CItem weapon = pc.getWeapon();
        if(weapon != null && pc.getInventory().receiveDamage(weapon, 5) != null){
            SC_ServerMessage.send(pc, 268, weapon.getLogName());
        }

    }
}
