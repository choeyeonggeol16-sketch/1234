import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.MessengerInstance;
import l1j.server.server.model.character.combat.arena.dogfight.instance.DogFightInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.world.instance.shared.EffectTriggerInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.templates.CNPCClassConst;

public final class ActorPacketCheck {
    static final List<String> hashes = new ArrayList<>();
    static int total;
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static <T> T detached(Class<T> type) throws Exception {
        var ctor=type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
    static void frame(String label,SC_WORLD_PUT_OBJECT_NOTI packet) throws Exception {
        byte[] bytes=packet.encode();
        check(bytes.length>30 && Arrays.equals(bytes,packet.encode()));
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        check(!hashes.contains(hash));
        hashes.add(hash);
        total+=bytes.length;
        System.out.println("PASS "+label+" bytes="+bytes.length+" SHA256="+hash);
    }

    // Exercise the actual death path, replacing only the world broadcast.
    static final class Fighter extends DogFightInstance {
        final AtomicInteger broadcasts=new AtomicInteger();
        Fighter(CNPCClassConst template) { CopyFrom(template); }
        @Override public void send_action(int action) {
            check(action==ActionCodes.ACTION_Die);
            broadcasts.incrementAndGet();
        }
    }
    public static void main(String[] args) {
        try { compare(); }
        catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        // An isolated JVM owns the server's helper threads.
        System.exit(0);
    }
    static void compare() throws Exception {
        var template=new CNPCClassConst();
        template.set_name("경기장");
        template.set_nameid("$100");
        template.set_hp(100);
        template.set_level(14);
        template.set_gfxid(1387);
        template.setLightSize(3);
        template.setImpl("CNPC");
        var fighter=new Fighter(template);
        fighter.setId(801);
        fighter.setX(32775);fighter.setY(32781);
        fighter.setHeading(4);
        fighter.setName("경주");
        fighter.setCurrentHp(73);
        frame("fighter",SC_WORLD_PUT_OBJECT_NOTI.newInstance(fighter));
        fighter.set_explosion_time_millis(1250);
        frame("fighter-timer",SC_WORLD_PUT_OBJECT_NOTI.newInstance(fighter));
        var deaths=new AtomicInteger();
        fighter.set_dead_notify(actor->{
            check(actor==fighter && actor.isDead() && actor.getCurrentHp()==0);
            deaths.incrementAndGet();
        });
        var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(8)) {
            var futures=new ArrayList<Future<?>>();
            for(int i=0;i<32;i++) futures.add(pool.submit(()->{start.await(); fighter.death(null); return null;}));
            start.countDown();
            for(var f:futures) f.get();
        }
        fighter.death(null);
        check(deaths.get()==1 && fighter.broadcasts.get()==1 && fighter.getStatus()==ActionCodes.ACTION_Die);
        System.out.println("PASS fighter 33 death calls, 1 death callback, 1 action");
        frame("fighter-dead",SC_WORLD_PUT_OBJECT_NOTI.newInstance(fighter));
        var messenger=new MessengerInstance(template);
        messenger.setId(802);messenger.setX(32776);messenger.setY(32783);
        messenger.setHeading(7);
        messenger.set_current_message("모집중");
        for (boolean ghost:new boolean[]{false,true}) {
            messenger.set_is_ghost(ghost);
            frame("messenger-"+ghost,SC_WORLD_PUT_OBJECT_NOTI.new_namechat_isntance(
                    messenger,messenger.get_current_message(),messenger.is_ghost()));
        }
        var trigger=detached(EffectTriggerInstance.class);
        trigger.setId(803);trigger.setX(32777);trigger.setY(32785);
        trigger.set_sprite(3740);trigger.set_action(5);
        frame("trigger",SC_WORLD_PUT_OBJECT_NOTI.newInstance(trigger));
        l1j.server.server.model.character.companion.basic.buff.CompanionBuffInfo.do_load();
        var info=detached(CompanionClassInfo.class).set_class_id(93).set_npc_id(1);
        var pet=detached(CCompanion.class);
        pet.set_class_info(info);
        pet.setId(804);pet.setX(32778);pet.setY(32787);
        pet.setName("달빛");pet.set_master_name("주인");
        pet.set_pvp_dmg_ratio(17);
        frame("pet",SC_WORLD_PUT_OBJECT_NOTI.newInstance(pet));
        pet.set_pvp_dmg_ratio(29);
        frame("pet-ratio",SC_WORLD_PUT_OBJECT_NOTI.newInstance(pet));
        System.out.println("PASS actor frames="+hashes.size()+" bytes="+total);
    }
}
