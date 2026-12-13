package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.world.instance.CInstantZoneEvents;

/** Floors 1–10 have the same encounter flow and different client text IDs. */
final class CDominanceFloor implements Runnable {
    private static final Logger LOG = Logger.getLogger(CDominanceFloor.class.getName());
    private static final int[] APPEAR = {27422, 27432, 27442, 27452, 27462, 27472, 27482, 27649, 27659, 27669};
    private static final int[] DEFEATED = {27430, 27440, 27450, 27460, 27470, 27480, 27490, 27657, 27667, 27677};

    private final CReservationNPCSpawnTimer.Attempt attempt;
    private final int floor;

    CDominanceFloor(CReservationNPCSpawnTimer.Attempt attempt, int floor) {
        this.attempt = attempt;
        this.floor = floor;
    }

    Future<?> Start() { return CInstantZoneEvents.schedule(this, 5_000L); }

    @Override public void run() {
        final var boss = attempt.Publish(ActionCodes.ACTION_Appear);
        if (boss == null) return;
        final CWorld world = CWorld.getInstance();
        try {
            final CMap terrain = boss.getMap();
            announce(terrain, APPEAR[floor - 1]);
            Thread.sleep(7_000L);
            for (int remaining = 3_599; remaining > 0; remaining--) {
                if (boss.isDead() || world.findObject(boss.getId()) != boss) {
                    final int defeated = DEFEATED[floor - 1];
                    announce(terrain, defeated);
                    Thread.sleep(7_000L);
                    announce(terrain, defeated + 1);
                    return;
                }
                Thread.sleep(1_000L);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            if (world.findObject(boss.getId()) == boss) boss.deleteMe();
        }
    }

    private static void announce(CMap terrain, int text) {
        try {
            CSharedBroadcast.sendWrittenRecipientsBestEffort(CWorld.getInstance().getVisiblePlayers(terrain),
                    SC_PacketBox.nativeGreenWriter("\\fY$" + text));
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Dominance floor announcement failed: " + terrain.getId(), failure);
        }
    }
}
