package l1j.server.server.model.world.transport;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;

/** Dispatches the dock and arrival phases at their existing game-time boundaries. */
public final class CShipController extends CEvent {
    private static final String ID = "pirate-ship";
    private static final CShipAction[] DOCK = {
            CShipAction.of(24030, 24200), CShipAction.of(29418, 29600), CShipAction.of(34824, 35000), CShipAction.of(40224, 40400),
            CShipAction.of(45624, 45800), CShipAction.of(51024, 51200), CShipAction.of(56424, 56600), CShipAction.of(61824, 62000),
            CShipAction.of(67224, 67400), CShipAction.of(72624, 72800), CShipAction.of(78024, 78200), CShipAction.of(83424, 83600),
            CShipAction.of(2430, 2600), CShipAction.of(7830, 8000), CShipAction.of(13230, 13400), CShipAction.of(18630, 18800)
    };
    private static final CShipAction[] ARRIVAL = {
            CShipAction.of(26030, 26300), CShipAction.of(31418, 32300), CShipAction.of(36824, 37300), CShipAction.of(42224, 43300),
            CShipAction.of(47624, 48300), CShipAction.of(53024, 53800), CShipAction.of(58424, 59300), CShipAction.of(63824, 64300),
            CShipAction.of(69224, 69800), CShipAction.of(74624, 75300), CShipAction.of(80024, 80300), CShipAction.of(85424, 86400),
            CShipAction.of(4430, 4800), CShipAction.of(10730, 11300), CShipAction.of(16130, 16800), CShipAction.of(20630, 21300)
    };

    private CShipController() { super(ID, Type.ET_TRANSPORT, false); }

    public static void Start() { CEventManager.getInstance().Reload(new CShipController()); }

    @Override protected long DoTickAction(long now) {
        final int second = CGameTime.getSecondOfDay();
        int next = 86_400;
        for (CShipAction phase : DOCK) {
            if (Config.배알림 == 0 && phase.contains(second)) announceDock();
            next = Math.min(next, phase.secondsToBoundary(second));
        }
        boolean arrival = false;
        for (CShipAction phase : ARRIVAL) {
            arrival |= phase.contains(second);
            next = Math.min(next, phase.secondsToBoundary(second));
        }
        if (arrival) {
            returnPassengers();
            // Passengers can still board while the historical arrival window is active.
            next = Math.min(next, 30);
        }
        return now + Math.max(1L, CGameTime.millisForGameSeconds(next));
    }

    private static void announceDock() {
        Config.배알림 = 1;
        try (var docked = new CAsyncSendConstBuffer(
                    SC_PacketBox.nativeGreenWriter("해적섬 행 배가 선착장에 정박했습니다."),
                    Integer.MIN_VALUE, Integer.MAX_VALUE);
                var boarding = new CAsyncSendConstBuffer(
                    SC_PacketBox.nativeGreenWriter("서둘러 배에 승선해주십시오."),
                    Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(445)) {
                SC_SkillSound.send(pc, pc.getId(), 631);
                CSharedBroadcast.sendRecipient(docked, pc);
                CSharedBroadcast.sendRecipient(boarding, pc);
            }
        }
    }

    private static void returnPassengers() {
        for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(447)) {
            final var source = pc.getMap();
            final var session = pc.getNetConnection();
            if (session == null) continue;
            CIOThreadCallback.getInstance().completeSession(session, () -> {
                if (pc.getMap() != source || source.getId() != 447) return;
                if (pc.TeleportImmediately(32297, 33086, 440, false))
                    pc.getInventory().DeleteItemInInventory(40303, 1);
            });
        }
    }
}
