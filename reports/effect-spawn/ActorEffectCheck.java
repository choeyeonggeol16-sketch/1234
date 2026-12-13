package l1j.server.server.model;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.character.skill.ShockStunCheck;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.connection.CUserSocket.Effect;

public class ActorEffectCheck {
    static final int X=32768;
    static final int[] ids={9415,9416,81162,81168,81182,200020,551162,771162,881162,900055,50000066,460000353};
    static final CWorld world=CWorld.getInstance();
    static final LocalWorldMap grid=world.getClusterGrid();
    static int serial=70000;
    static void check(boolean ok, String desc) { if(!ok) throw new AssertionError(desc); }
    static class Player extends User {
        final CUserSocket socket=new CUserSocket(this);
        boolean hidden;
        @Override public boolean isGmInvis(){return hidden;}
        @Override public CUserSocket getNetConnection(){return socket;}
        @Override public void onPerceive(User viewer){ viewer.addKnownObject(this); }
        void expect(Effect... expected){
            check(socket.effects.equals(List.of(expected)),getId()+" expected "+List.of(expected)+" got "+socket.effects);
            socket.effects.clear();
        }
    }
    static CMap terrain(int id){
        var map=new CTileMap(id,new byte[128][128],X-64,X-64,false,true,true,true,true,true,true,true,true,true,true,false);
        CWorldMap.getInstance().addMap(map);
        return map;
    }
    static Player add(CMap map,int dx){
        Player p=new Player();
        p.setId(++serial);
        p.setName("pc"+serial);
        p.SetPos(X+dx,X,map);
        world.storeObject(p);
        grid.enterSilently(p);
        return p;
    }
    static void use(CCreature actor,int id,int duration){
        CCreatureController.ActionBroadcastSkillUse(actor,id,duration);
    }
    static void run() throws Exception {
        Logger.getLogger(CSharedBroadcast.class.getName()).setLevel(Level.OFF);
        Config.PC_RECOGNIZE_RANGE=20;
        CMap map=terrain(0), other=terrain(1);
        Player self=add(map,0), one=add(map,1), two=add(map,2), far=add(map,50),
                off=add(other,1), unknown=add(map,3), stale=add(map,4);
        var viewers=List.of(one,two,far,off,stale);
        for(var p:viewers) p.addKnownObject(self);
        stale.socket.current=false;
        int first=IdFactory.getInstance().nextId();
        for(int id:ids){
            int gfx=CObjectDB.GetNPC(id).get_gfxid();
            Effect e=new Effect(self.getId(),gfx);
            int before=CUserSocket.sources;
            use(self,id,0);
            self.expect(e); one.expect(e); two.expect(e);
            far.expect(); off.expect(); unknown.expect(); stale.expect();
            check(CUserSocket.sources==before+1,"not shared "+id);
            check(CUserSocket.pool.usedSharedSourceSlots()==0,"lease");
            check(world.values().size()==7 && world.getAllNpc().isEmpty(),"spawned actor");
        }
        check(IdFactory.getInstance().nextId()==first+1,"consumed IDs");
        System.out.println("PASS 12 effects, one shared frame each, self + 2 known recipients, no extra IDs, NPCs or world objects");
        ShockStunCheck.exercise(self,one,two);
        self.setDead(true);
        self.setDead(false);
        Effect stun=new Effect(self.getId(),15101);
        self.hidden=true;
        use(self,81162,0);
        self.expect(stun); one.expect(); two.expect();
        self.hidden=false;
        one.socket.broken=true;
        use(self,81162,0);
        self.expect(stun); one.expect(); two.expect(stun);
        one.socket.broken=false;
        check(CUserSocket.pool.usedSharedSourceSlots()==0,"exception lease");
        System.out.println("PASS far, other map, unknown actor, stale session, GM invisible, broken receiver");
        use(self,81162,350);
        self.expect(stun); one.expect(stun); two.expect(stun);
        unknown.inSight(self);
        unknown.addKnownObject(self);
        unknown.expect(stun);
        unknown.removeKnownObject(self);
        Thread.sleep(460);
        unknown.inSight(self);
        unknown.expect();
        unknown.removeKnownObject(self);
        use(self,9416,2000);
        use(self,9416,10);
        Thread.sleep(40);
        unknown.inSight(self);
        unknown.expect(new Effect(self.getId(),12760));
        unknown.removeKnownObject(self);
        self.setDead(true);
        self.setDead(false);
        unknown.inSight(self);
        unknown.expect();
        unknown.removeKnownObject(self);
        use(self,9415,2000);
        use(self,771162,2000);
        unknown.inSight(self);
        unknown.expect(new Effect(self.getId(),12531));
        unknown.removeKnownObject(self);
        self.setDead(true);
        self.setDead(false);
        System.out.println("PASS same sprite replay once");
        System.out.println("PASS delayed perception, duplicate known, expiration, long refresh, death reset");
        Config.PC_RECOGNIZE_RANGE=-1;
        Player edge=new Player();
        edge.setId(++serial); edge.setName("edge");
        edge.SetPos(X+19,X-2,map);
        world.storeObject(edge); grid.enterSilently(edge);
        check(edge.canSeeObject(self) && !self.canSeeObject(edge),"screen geometry");
        edge.addKnownObject(self);
        use(self,81162,1000);
        edge.expect(stun);
        edge.removeKnownObject(self);
        edge.inSight(self);
        edge.expect(stun);
        grid.leaveSilently(edge);
        world.removeObject(edge);
        Config.PC_RECOGNIZE_RANGE=20;
        System.out.println("PASS asymmetric viewport send and late entry");
        var actor=new CCreature();
        actor.setId(++serial); actor.SetPos(X,X,map);
        world.storeObject(actor); grid.enterSilently(actor);
        unknown.addKnownObject(actor);
        use(actor,771162,500);
        unknown.expect(new Effect(actor.getId(),12531));
        use(actor,Integer.MAX_VALUE,10);
        unknown.expect();
        grid.leaveSilently(actor); world.removeObject(actor);
        for(var p:List.of(self,one,two,far,off,unknown,stale)){
            grid.leaveSilently(p);
            world.removeObject(p);
        }
        check(world.values().isEmpty(),"cleanup");
        for(int id:new int[]{81154,81169,81170,9418,81157}){
            use(actor,id,2000);
            check(world.values().size()==1,"functional actor "+id);
            var npc=(CEffect)world.values().iterator().next();
            check(npc.getNpcId()==id,"functional ID "+id);
            npc.deleteMe();
        }
        check(world.values().isEmpty() && CUserSocket.pool.usedSharedSourceSlots()==0,"cleanup");
        System.out.println("PASS non-player target, unknown template, 5 functional fallbacks, no leaked shared source");
    }
    public static void main(String[] args) {
        try {run();} catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
