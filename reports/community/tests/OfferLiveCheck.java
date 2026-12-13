import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.npc.spawn.boss.BossTeleportInvites;
import l1j.server.server.model.npc.spawn.boss.BossTeleportInvites.Invitation;

/** Put synthetic deadlines in the real slot, then run the character heartbeat directly. */
public final class OfferLiveCheck {
    static final boolean updated = Boolean.getBoolean("rkern.community");
    static final Class<BossTeleportInvites> api = BossTeleportInvites.class;
    static void check(boolean value) { if (!value) throw new AssertionError(); }

    static class Player extends User {
        CUserSocket socket;
        Invitation race;
        boolean notifyBoss = true;
        @Override public boolean is_world() { return true; }
        @Override public boolean isBossNotify() { return notifyBoss; }
        @Override public CUserSocket getNetConnection() { return socket; }
        @Override public boolean replaceBossTeleportInvitation(Invitation old, Invitation next) {
            if (old != null && next == null && race != null) {
                Invitation newer = race;
                race = null;
                check(super.replaceBossTeleportInvitation(old, newer));
            }
            return super.replaceBossTeleportInvitation(old, next);
        }
    }

    static Invitation offer(Player pc, boolean expired) throws Exception {
        var make = Class.forName(api.getName()+"$Spawn").getDeclaredConstructors()[0];
        make.setAccessible(true);
        long due = System.nanoTime()+TimeUnit.SECONDS.toNanos(expired?-1:60);
        Object spawn = make.newInstance(CWorld.getInstance(),73L,null,null,1,1,pc.getMap(),due);
        var constructor = Invitation.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (Invitation)constructor.newInstance(spawn,pc.socket,pc.getSessionStamp());
    }

    static void run() throws Exception {
        Config.AUTOSAVE_INTERVAL = Config.AUTOSAVE_INTERVAL_INVENTORY = 0;
        Config.깃털지급 = false;
        Player pc = new Player();
        pc.setId(17013);
        pc.setName("notice");
        pc.setMap((short)0);
        String prefix = "l1j.server.server.model.network.thread.CIOThreadCallback$";
        var handle = Class.forName(prefix+"TaskHandle").getDeclaredConstructor();
        handle.setAccessible(true);
        var time = Class.forName(prefix+"UserTimerTask").getDeclaredConstructors()[0];
        time.setAccessible(true);
        Object timer = time.newInstance(pc,handle.newInstance(),null);
        Method tick = timer.getClass().getDeclaredMethod("TimerExpired",User.class);
        tick.setAccessible(true);
        tick.invoke(timer,pc);
        check(pc.bossTeleportInvitation()==null);
        Invitation old = offer(pc,true), live = offer(pc,false);
        check(pc.replaceBossTeleportInvitation(null,live));
        tick.invoke(timer,pc);
        check(pc.bossTeleportInvitation()==live);
        check(pc.replaceBossTeleportInvitation(live,old));
        tick.invoke(timer,pc);
        int retained = pc.bossTeleportInvitation()==old ? 1 : 0;
        check(pc.bossTeleportInvitation()==(updated?null:old));
        if (updated) check(pc.replaceBossTeleportInvitation(null,old));
        pc.race = live;
        tick.invoke(timer,pc);
        if (!updated) check(!pc.replaceBossTeleportInvitation(old,null));
        check(pc.race==null && pc.bossTeleportInvitation()==live);
        pc.nextSessionStamp();
        check(pc.bossTeleportInvitation()==null);
        System.out.printf("OBSERVATION unansweredExpiredOfferRetained=%d%n",retained);
        System.out.println("PASS empty, live and expired offers, replacement during cleanup, session change");
        if (updated) {
            // The normal offer path serializes senders on this test socket.
            pc.socket = CUserSocket.class.getDeclaredConstructor().newInstance();
            CUserSocket.class.getField("active").set(pc.socket,pc);
            var install = api.getDeclaredMethod("install",User.class,Invitation.class,Invitation.class);
            install.setAccessible(true);
            synchronized (pc.socket) {
                old = offer(pc,true);
                live = offer(pc,false);
                Invitation newer = offer(pc,false);
                check(pc.replaceBossTeleportInvitation(null,old));
                api.getMethod("expirePending",User.class).invoke(null,pc);
                check(pc.bossTeleportInvitation()==null);
                check((boolean)install.invoke(null,pc,old,live));
                check(!(boolean)install.invoke(null,pc,old,newer));
                check(pc.bossTeleportInvitation()==live);
                check(pc.replaceBossTeleportInvitation(live,null));
                pc.notifyBoss=false;
                check(!(boolean)install.invoke(null,pc,old,newer));
                check(pc.bossTeleportInvitation()==null);
            }
            System.out.println("OBSERVATION registrationAfterExpiry=ok newerPreserved=true optOutPreserved=true");
        }
    }
    public static void main(String[] args) {
        try { run(); } catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
