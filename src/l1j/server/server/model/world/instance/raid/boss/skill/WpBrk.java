package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

/** weapon break. **/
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

        // [TEST] S_OnlyEffect 임시 주석 처리 - 3.8 미지원 effectId 크래시 원인 확인용
        /*if(_effectId > 0){
            S_OnlyEffect oe = new S_OnlyEffect(pc.getId(), _effectId);
            pc.sendPackets(oe);
            Broadcaster.broadcastPacket(pc, oe);
        }*/
    }
}
