// 레이드 보스의 다음 행동까지 대기할 시간을 설정 범위 안에서 무작위로 정한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.shared.GameRandom;

public class SpaceOut extends RaidBossSkill{
    @Override
    public String toString(){
        return SpaceOut.class.getName();
    }

    @Override
    public void action(CNPC own, ArrayList<User> pcs) {
        if(own == null || pcs == null || pcs.size() <= 0 || own.isParalyzed())
            return;

        if(!own.tryBeginCast())
            return;

        try{
            own.setParalyzed(true);
            Thread.sleep(GameRandom.nextIntOrFixed(_dmgMin, _dmgMax));
        }catch(Exception e){

        }finally{
            own.setParalyzed(false);
            own.endCast();
        }

    }

    @Override
    public void actionNoDelay(CNPC own, ArrayList<User> pcs) {
        if(own == null || pcs == null || pcs.size() <= 0)
            return;

        if(!own.tryBeginCast())
            return;

        try {
            Thread.sleep(GameRandom.nextIntOrFixed(_dmgMin, _dmgMax));
        } catch (InterruptedException e) {
            e.printStackTrace();
        } finally {
            own.endCast();
        }
    }
}
