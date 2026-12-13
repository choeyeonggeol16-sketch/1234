package l1j.server.server.model.character.skill;

import java.util.Collections;
import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CUserSocket.Effect;

public final class ShockStunCheck {
    public static void exercise(User target,User first,User second) {
        CSkillInfo skill=CSkillInfo.get(CSkillId.SHOCK_STUN);
        int id=IdFactory.getInstance().nextId();
        int objects=CWorld.getInstance().values().size();
        int sources=CUserSocket.sources;
        Effect stun = new Effect(target.getId(),15101);
        for(int n=1;n<=100;n++){
            var cast=new CSkillUse();
            var result=skill.activateSkillEffects(cast,target,0,Collections.emptyIterator());
            if(result!=CSkillEffectActivation.HandlerResult.HANDLED) throw new AssertionError(result);
            switch(cast.exShockStunDurationMs()){
                case 500,1000,2000,3000,4000 -> {}
                default -> throw new AssertionError("shock duration "+cast.exShockStunDurationMs());
            }
            for(User viewer:new User[]{target,first,second}){
                CUserSocket peer=viewer.getNetConnection();
                if(peer.effects.size()!=1 || !peer.effects.get(0).equals(stun))
                    throw new AssertionError("shock visual "+peer.effects);
                peer.effects.clear();
                if(peer.stuns!=(viewer==target?n:0)) throw new AssertionError("stun control "+peer.stuns);
            }
        }
        if(IdFactory.getInstance().nextId()!=id+1 || CWorld.getInstance().values().size()!=objects
                || CUserSocket.sources-sources!=100 || CUserSocket.pool.usedSharedSourceSlots()!=0
                || CUserSocket.pool.usedSendSlots()!=0) throw new AssertionError("shock resources");
        System.out.println("PASS SHOCK_STUN handler x100, gfx=15101 each self=1 known=2, S_PARALYSE(22) target only, duration in [500,1000,2000,3000,4000] ms, zero IDs, no world entries");
    }
}
