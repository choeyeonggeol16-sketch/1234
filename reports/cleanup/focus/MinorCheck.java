package l1j.server.server.model.world.trap;

import java.io.IOException;
import java.util.*;
import l1j.server.Config;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.function.ImmuneBladeSkillItems;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.utils.BytesInputStream;

public final class MinorCheck {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
    private static final class Stream extends BytesInputStream {
        boolean ready;
        int resets;
        Stream() { ready=true; }
        @Override public void reset() {
            check(ready,"virtual reset during constructor");
            resets++;
            super.reset();
        }
    }
    private static void stream() throws Exception {
        byte[] bytes={12,1,2,3,4,9};
        var in=new Stream();
        check(in.resets==0 && in.markSupported(),"constructor");
        for(int i=0;i<500;i++) {
            try {in.read();throw new AssertionError("closed read");} catch(IOException expected){}
            in.setBuff(bytes,1,4);
            check(in.readH()==513 && in.available()==2,"readH");
            in.mark();
            check(in.skip(3)==2 && in.read()==-1,"eof");
            in.resetIdx();
            check(in.readH()==1027,"reset mark");
            in.close();
            in.setBuff(bytes,1,4);
            check(in.readD()==0x04030201,"readD");
            in.reset();
        }
        check(in.resets==500,"override count");
        var all=new BytesInputStream(bytes);
        check(all.read()==12 && all.available()==5,"whole array");
        var range=new BytesInputStream(bytes,1,2);
        check(range.readH()==513 && range.read()==-1,"ranged constructor");
        System.out.println("PASS default constructor has no virtual reset, 500 reset/close/rebind cycles, both data constructors");
    }
    private static final class ReachedCast extends RuntimeException {}
    private static final ReachedCast STOP=new ReachedCast();
    private static class Player extends User {
        int hp, level, type, costWrites, category;
        final CItem item=new CItem();
        final CUserInventory inventory=new CUserInventory(this) {
            @Override public int getTypeEquipped(int group,int slot) {
                check(group==1,"equipment family");
                return slot==category ? 1 : 0;
            }
        };
        boolean equipped=true, waiting;
        String message;
        boolean effect;
        int dealt, recovered;
        @Override public void receiveDamage(CCreature source,int damage) {
            check(effect && source==this,"damage ordering/attacker");
            dealt=damage;
            effect=false;
        }
        @Override public void healHp(int amount) {
            check(effect,"healing order");
            recovered=amount;
            effect=false;
        }
        @Override public int getType() {return type;}
        @Override public int getLevel() {return level;}
        @Override public int getCurrentHp() {return hp;}
        @Override public void setCurrentHp(int value) {hp=value;costWrites++;}
        @Override public CItem getWeapon() {return equipped?item:null;}
        @Override public CUserInventory getInventory() {return inventory;}
        @Override public boolean hasSkillEffect(int id) {
            if(id==CSkillId.이뮨투함블레이드대기) return waiting;
            if(id==CSkillId.이뮨투함블레이드) throw STOP;
            return false;
        }
        @Override public int getSkillEffectTimeSec(int id) {return 34;}
        @Override public void sendPackets(String text) {message=text;}
        boolean apply(int hp) {
            message=null; this.hp=hp; costWrites=0;
            try {ImmuneBladeSkillItems.UseImmuneBlade(this);return false;}
            catch(ReachedCast expected) {return true;}
        }
    }
    private static volatile Object escaped;
    private static void sizes() {
        var info=new CWorldTrapInfo(341,"probe",0,true,-2,1,3,null,0,0,0,0,0,0,0,0,0,0);
        var mx=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        check(mx.isThreadAllocatedMemorySupported(),"thread allocations");
        for(int i=0;i<20_000;i++) {
            escaped=new CHealingTrap(info);escaped=new CDamageTrap(info);escaped=new BytesInputStream();
        }
        long a=mx.getCurrentThreadAllocatedBytes();
        for(int i=0;i<100_000;i++) escaped=new CDamageTrap(info);
        long b=mx.getCurrentThreadAllocatedBytes();
        for(int i=0;i<100_000;i++) escaped=new CHealingTrap(info);
        long c=mx.getCurrentThreadAllocatedBytes();
        for(int i=0;i<100_000;i++) escaped=new BytesInputStream();
        long d=mx.getCurrentThreadAllocatedBytes();
        System.out.printf("MEASURE allocation bytes/instance including Dice, damage=%d heal=%d stream=%d%n",
            Math.round((b-a)/100000d),Math.round((c-b)/100000d),Math.round((d-c)/100000d));
    }
    private static void traps(Player p) {
        for(int diceCount:new int[]{-1,0,1,3,7}) {
            var info=new CWorldTrapInfo(341,"probe",0,true,-2,1,diceCount,null,0,0,0,0,0,0,0,0,0,0);
            CTrap damage=new CDamageTrap(info) {
                @Override protected void sendEffect(CWorldObject source) {check(!p.effect,"double effect");p.effect=true;}
            };
            CTrap heal=new CHealingTrap(info) {
                @Override protected void sendEffect(CWorldObject source) {check(!p.effect,"double effect");p.effect=true;}
            };
            for(CTrap t:new CTrap[]{damage,heal}) {
                check(t.getId()==341 && t.isDetectionable() && t.getGfxId()==0,"trap metadata");
                t.Activate(p,p);
            }
            check(!p.effect && p.dealt==Math.max(0,diceCount)-2 && p.dealt==p.recovered,"roll count/base");
        }
        System.out.println("PASS both trap types, trigger ordering, same source, base and counts -1,0,1,3,7");
    }
    private static void blade(Player p) {
        Config.이뮨투함블레이드레벨=25;
        Config.이뮨투함블레이드군주피=11;
        Config.이뮨투함블레이드기사피=12;
        Config.이뮨투함블레이드요정피=13;
        Config.이뮨투함블레이드법사피=14;
        Config.이뮨투함블레이드다엘피=15;
        Config.이뮨투함블레이드용기사피=16;
        Config.이뮨투함블레이드환술피=17;
        Config.이뮨투함블레이드전사피=18;
        p.level=24;
        check(!p.apply(100) && p.message!=null && p.costWrites==0,"low level");
        p.level=25;p.equipped=false;
        check(!p.apply(100) && p.message!=null && p.costWrites==0,"unequipped");
        p.equipped=true;
        int[][] pass={{1,3,9},{1,3,9},{1,3,4,9,13},{1,3,7,9,16},{9,11,12},{1,3,9,18},{9,17},{6,9,15,17}};
        int accepted=0;
        for(int type=0;type<8;type++) {
            p.type=type;
            int cost=11+type;
            p.category=0;
            check(!p.apply(cost-1) && "HP가 부족합니다.".equals(p.message) && p.costWrites==0,"low HP "+type);
            p.waiting=true;
            check(!p.apply(cost) && p.costWrites==0,"cooldown "+type);
            p.waiting=false;
            check(p.apply(cost) && p.hp==0 && p.costWrites==1,"equal HP "+type);
            for(int slot=0;slot<=19;slot++) {
                boolean allowed=slot==0 || slot==19;
                for(int value:pass[type]) if(slot==value) allowed=true;
                p.category=slot;
                check(p.apply(100)==allowed,"equipment "+type+"/"+slot);
                check(p.hp==(allowed?100-cost:100) && p.costWrites==(allowed?1:0),"HP "+type+"/"+slot);
                if(allowed) accepted++;
            }
        }
        p.category=1;
        for(int type:new int[]{-1,8,9}) {
            p.type=type;
            check(p.apply(100) && p.costWrites==0,"other type "+type);
        }
        System.out.println("PASS 160 class/equipment pairs ("+accepted+" accepted), class costs, HP thresholds, cooldown, unknown types");
    }
    public static void main(String[] args) {
        try {
            stream(); sizes(); var p=new Player(); traps(p); blade(p);
        } catch(Throwable t) {t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
