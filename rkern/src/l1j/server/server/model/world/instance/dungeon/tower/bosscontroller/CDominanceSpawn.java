package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import java.util.stream.IntStream;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.world.instance.dungeon.tower.DominanceDataLoader;

/** Serializes boss-in-map publication across the normal boss maker and the Dominance encounter. */
public final class CDominanceSpawn {
    private static final Logger LOG = Logger.getLogger(CDominanceSpawn.class.getName());
    private static final Object[] LOCKS = IntStream.range(0, 32).mapToObj(index -> new Object()).toArray();

    private CDominanceSpawn() {}

    static boolean HasLiveBoss(int npcId, L1Map map) {
        synchronized (lock(npcId)) {
            for (L1NpcInstance known : CWorld.getInstance().getNpcsByTemplateId(npcId)) {
                if (known.getMap() == map && !known.isDead() && !known.isDestroyed()) return true;
            }
            return false;
        }
    }

    public static boolean IsConfiguredBoss(L1NpcInstance npc) {
        return DominanceDataLoader.IsScheduledBoss(npc.getNpcId(), npc.getMapId());
    }

    public static boolean EnterConfiguredOrRegular(L1NpcInstance npc) {
        if (IsConfiguredBoss(npc)) return EnterBoss(npc);
        CWorld.getInstance().storeAndEnterWorld(npc);
        return true;
    }

    public static void Resurrect(L1NpcInstance npc, Runnable revive) {
        synchronized (lock(npc.getNpcId())) {
            if (!HasLiveBoss(npc.getNpcId(), npc.getMap())) revive.run();
        }
    }

    private static Object lock(int id) { return LOCKS[id & (LOCKS.length - 1)]; }

    static boolean EnterBoss(L1NpcInstance npc) {
        final int id = npc.getNpcId();
        synchronized (lock(id)) {
            if (HasLiveBoss(id, npc.getMap())) return false;
            final CWorld world = CWorld.getInstance();
            world.storeAndEnterWorld(npc);
            if (world.findObject(npc.getId()) != npc)
                throw new IllegalStateException("Dominance boss identity was not published: " + id);
            return true;
        }
    }

    static L1NpcInstance Publish(int npcId, int x, int y, L1Map map, int heading, int action, boolean boss) {
        final var npc = CObjectDB.CreateNPC(npcId);
        if (npc == null) throw new IllegalStateException("Missing Dominance NPC: " + npcId);
        final CWorld world = CWorld.getInstance();
        try {
            npc.setId(IdFactory.getInstance().nextId());
            npc.setMap(map);
            npc.setX(x);
            npc.setY(y);
            if (!map.isInMap(npc.getX(), npc.getY()) || !map.isPassable(npc.getX(), npc.getY())) {
                npc.forwardPosition(heading);
                if (!map.isInMap(npc.getX(), npc.getY()))
                    throw new IllegalStateException("Invalid position for Dominance NPC " + npcId);
            }
            npc.setHomeX(npc.getX());
            npc.setHomeY(npc.getY());
            npc.setHeading(heading);
            if (npcId == 8500301 || npcId >= 8500132 && npcId <= 8500135) npc.setPassObject(false);
            if (boss) {
                if (!EnterBoss(npc)) {
                    npc.dispose();
                    return null;
                }
            } else {
                world.storeAndEnterWorld(npc);
            }
        } catch (RuntimeException failure) {
            try {
                if (world.findObject(npc.getId()) == npc) world.leaveAndRemoveObject(npc);
                npc.dispose();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        try (var visual = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_DoActionGFX.nativeWriter(npc.getId(), action), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (var pc : world.getVisiblePlayer(npc)) {
                npc.onPerceive(pc);
                CSharedBroadcast.sendRecipientBestEffort(visual, pc);
            }
            npc.refreshLight();
            npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Dominance NPC appearance failed: " + npcId, failure);
        }
        return npc;
    }
}
