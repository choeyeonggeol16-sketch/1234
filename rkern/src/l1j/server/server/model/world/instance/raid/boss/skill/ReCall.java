package l1j.server.server.model.world.instance.raid.boss.skill;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.shared.GameRandom;

/** 유저를 소환한다. **/
public class ReCall extends TargetedRaidBossSkill{
    @Override
    public String toString(){
        return ReCall.class.getName();
    }

    @Override
    protected void processAction(L1NpcInstance own, L1PcInstance pc){
        // [TEST] S_OnlyEffect 임시 주석 처리 - 3.8 미지원 effectId 크래시 원인 확인용
        /*if(_effectId > 0){
            S_OnlyEffect oe = new S_OnlyEffect(pc.getId(), _effectId);
            pc.sendPackets(oe, false);
            Broadcaster.broadcastPacket(pc, oe);
        }*/

        pc.TeleportToLocation(own.getX() + GameRandom.nextInt(2) + 1, own.getY() + GameRandom.nextInt(2) + 1, pc.getMapId(), pc.getHeading(), 169, true, false);
    }
}
