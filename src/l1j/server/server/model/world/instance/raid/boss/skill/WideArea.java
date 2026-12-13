// 레이드 보스의 광역 효과를 바깥에서 안쪽으로 좁혀 가며 실행한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.world.instance.CInstantZoneEvents;
import l1j.server.server.model.world.instance.raid.RaidSpace;

public class WideArea extends RaidBossSkill{

    @Override
    public String toString(){
        return WideArea.class.getName();
    }

    @Override
    public void action(CNPC own, ArrayList<User> pcs) {
        if(own == null || pcs == null || pcs.size() <= 0 || own.isParalyzed())
            return;

        if(!own.tryBeginCast())
            return;

        try{
            own.setParalyzed(true);
            if(_actid >= 0)
                SC_DoActionGFX.broadcast(own, getSafeActId());

            RaidSpace.startEffect(own, new tightenEffectThread(own, pcs, _range, _effectId));
            sleepAction(own, _actid);
        }catch(Exception e){
            e.printStackTrace();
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

        try{
            if(_actid >= 0)
                SC_DoActionGFX.broadcast(own, getSafeActId());
            RaidSpace.startEffect(own, new tightenEffectThread(own, pcs, _range, _effectId));
            sleepAction(own, _actid);
        }catch(Exception e){
            e.printStackTrace();
        }finally{
            own.endCast();
        }
    }

    public class tightenEffectThread implements Runnable{
        private CNPC 			_own;
        private ArrayList<User> _pcs;
        private int						_range;
        private int						_effect;
        public tightenEffectThread(CNPC own, ArrayList<User> pcs, int range, int effect){
            _own 	= own;
            _pcs	= pcs;
            _range	= range;
            _effect	= effect;
        }

        @Override
        public void run(){
            double radX = Math.max(1, _range / 2);
            double radY = radX;
            double cx	= _own.getX();
            double cy	= _own.getY();
            int rx		= 0;
            int ry		= 0;
            long eff = 0L;
            for(int z=_range; z>=1 && !CInstantZoneEvents.isStopping(); z-=3){
                for(int i=1; i<=360; i += radX){
                    rx		= (int)(cx+Math.cos(i) * radX);
                    ry		= (int)(cy+Math.sin(i) * radY);
                    for(User pc : _pcs){
                        if(pc == null || pc.getMapId() != _own.getMapId())
                            continue;
                        if(!pc.isDead() && pc.getX() == rx && pc.getY() == ry){
                            if(isSkillSet(_own, pc))
                                pc.receiveDamage(_own, 500);
                        }
                    }
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException stopping) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

}
