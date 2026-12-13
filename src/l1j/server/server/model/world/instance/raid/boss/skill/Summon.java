// 레이드 보스의 소환 기술에 따라 지원 몬스터를 등장시킨다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CSpawnUtil;

public class Summon extends RaidBossSkill{
    @Override
    public String toString(){
        return Summon.class.getName();
    }

    @Override
    public void action(CNPC own, ArrayList<User> pcs) {
        if(own == null || own.isParalyzed())
            return;

        if(!own.tryBeginCast())
            return;

        try{
            own.setParalyzed(true);

            executeEffect(own);
        }catch(Exception e){
            e.printStackTrace();
        }finally{
            own.setParalyzed(false);
            own.endCast();
        }
    }

    @Override
    public void actionNoDelay(CNPC own, ArrayList<User> pcs) {
        if(own == null)
            return;

        if(!own.tryBeginCast())
            return;

        try{
            executeEffect(own);
        }catch(Exception e){
            e.printStackTrace();
        }finally{
            own.endCast();
        }
    }

    private void executeEffect(CNPC own) throws Exception {
        if(_actid >= 0)
            SC_DoActionGFX.broadcast(own, getSafeActId());

        int num = 0;
        if(_dmgMin == _dmgMax)
            num = _dmgMin;
        else
            num = GameRandom.nextIntOrFixed(_dmgMin, _dmgMax);

        for(int i=0; i<num; i++)
            CSpawnUtil.spawn2(own.getX(), own.getY(), own.getMapId(), _effectId, _range, 0, 0);
        sleepAction(own, _actid);
    }
}
