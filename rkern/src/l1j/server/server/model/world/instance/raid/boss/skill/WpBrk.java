package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

/** weapon break. **/
public class WpBrk extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return WpBrk.class.getName();
    }

    @Override
    protected void processAction(L1NpcInstance own, L1PcInstance pc){
        L1ItemInstance weapon = pc.getWeapon();
        if(weapon != null){
            SC_ServerMessage.send(pc, 268, weapon.getLogName());
            pc.getInventory().receiveDamage(weapon, 5);
        }

        // [TEST] S_OnlyEffect 임시 주석 처리 - 3.8 미지원 effectId 크래시 원인 확인용
        /*if(_effectId > 0){
            S_OnlyEffect oe = new S_OnlyEffect(pc.getId(), _effectId);
            pc.sendPackets(oe);
            Broadcaster.broadcastPacket(pc, oe);
        }*/
    }
}
