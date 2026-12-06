package l1j.server.server.model.world.instance.dungeon.ice;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.CInstanceEvents;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.shared.GameRandom;

/** Shared room sequence for the ice demon and ice queen encounters. */
public final class CIceCaveDungeon {
    public enum Type {
        DEMON(-1, 2152, 2200, 6, 81201, "Ice demon",
                "l1j.server.server.model.world.instance.dungeon.ice.demon.DemonSystem"),
        QUEEN(2101, 2101, 2150, 0, 45609, "Ice queen",
                "l1j.server.server.model.world.instance.dungeon.ice.queen.QueenSystem");

        private final int borrowedMapId, firstMapId, lastMapId, monsterHeading, bossTemplateId;
        private final String encounter;
        private final Logger log;
        private final CInstantZoneManager<CIceCaveDungeon> zones = new CInstantZoneManager<>(49);

        Type(int borrowedMapId, int firstMapId, int lastMapId, int monsterHeading,
                int bossTemplateId, String encounter, String loggerName) {
            this.borrowedMapId = borrowedMapId;
            this.firstMapId = firstMapId;
            this.lastMapId = lastMapId;
            this.monsterHeading = monsterHeading;
            this.bossTemplateId = bossTemplateId;
            this.encounter = encounter;
            this.log = Logger.getLogger(loggerName);
        }

        public void start(L1PcInstance player) {
            CInstantZone<CIceCaveDungeon> zone = null;
            try {
                zone = zones.tryOpen(2151, borrowedMapId, firstMapId, lastMapId);
                if (zone != null) {
                    final var dungeon = new CIceCaveDungeon(zone, this);
                    final var session = player.getNetConnection();
                    final int stamp = player.getSessionStamp();
                    zone.bind(dungeon);
                    zone.start(() -> {
                        if (session == null || !player.isItemTransferSession(session, stamp)
                                || !session.ownsReadyGameSession()) return;
                        player.TeleportToLocation(32728, 32819, dungeon.mapId, 5, 169, true, false);
                        if (CIceCaveSpawn.pause(2000L)) dungeon.play();
                    }, dungeon::finish);
                    return;
                }
            } catch (RuntimeException failure) {
                if (zone != null) zone.close(() -> {});
                log.log(Level.WARNING, encounter + " admission failed", failure);
            }
            SC_ChatPacket.sendDirect(player, player, "인스턴스 던전에 진입한 인원이 너무 많습니다");
        }
    }

    private static final int EXIT_X = 34068;
    private static final int EXIT_Y = 32311;
    private static final int LAST_ROOM = 5;
    private static final int[] MONSTERS = {5080, 5081, 5082, 5083, 5084, 5085};

    private final CInstantZone<CIceCaveDungeon> zone;
    private final Type type;
    private final int mapId;
    private final List<ArrayList<L1NpcInstance>> rooms = List.of(
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    private int room = 1;
    private int remainingSeconds = 3600;

    private CIceCaveDungeon(CInstantZone<CIceCaveDungeon> zone, Type type) {
        this.zone = zone;
        this.type = type;
        mapId = zone.mapId();
        zone.setExit(EXIT_X, EXIT_Y, 4);
    }

    private void play() {
        if (CInstanceEvents.isStopping() || Thread.currentThread().isInterrupted()) return;
        spawnMonsters();
        while (!CInstanceEvents.isStopping() && !Thread.currentThread().isInterrupted()) {
            remainingSeconds--;
            final boolean finished = remainingSeconds == 0
                    || (remainingSeconds <= 3590 && CWorld.getInstance().getVisiblePlayers(mapId).isEmpty());
            if (remainingSeconds % 60 == 0) {
                broadcast(remainingSeconds / 60 + "분 후에 마을로 강제 이동 됩니다.");
            }
            if (finished) break;
            if (room <= LAST_ROOM) advanceRoom();
            if (!CIceCaveSpawn.pause(1000L)) break;
        }
    }

    private void advanceRoom() {
        final var active = rooms.get(room);
        if (!active.isEmpty()) {
            for (int index = active.size() - 1; index >= 0; index--) {
                if (active.get(index).getCurrentHp() <= 0) active.remove(index);
            }
            return;
        }
        if (room == LAST_ROOM) broadcast("벽 뒤에 있는 스빈을 만나십시오.");
        openDoor(5146 + room);
        room++;
    }

    private void broadcast(String message) {
        CSharedBroadcast.sendWrittenObjectPlayersBestEffort(
                CWorld.getInstance().getMapObjects(mapId), SC_PacketBox.nativeGreenWriter(message));
    }

    private void openDoor(int doorId) {
        for (L1NpcInstance npc : rooms.getFirst()) {
            if (npc instanceof CDoor door && npc.getNpcId() == doorId
                    && door.getOpenStatus() == ActionCodes.ACTION_Close) {
                door.Open();
                return;
            }
        }
    }

    private void finish() {
        try {
            CIceCaveSpawn.finish(zone.map(), EXIT_X, EXIT_Y);
        } finally {
            for (var npcs : rooms) npcs.clear();
        }
    }

    private static int randomMonster() {
        return MONSTERS[GameRandom.nextInt(MONSTERS.length)];
    }

    private void spawnMonsters() {
        // NPC스폰
        spawn(32734, 32802, 4, 5086, 1, 0); // 상아탑 첩보원
        spawn(32860, 32920, 6, 5087, 1, 0); // 스빈

        // 문짝 스폰
        spawn(32784, 32818, 0, 5147, 1, 0);
        spawn(32852, 32806, 0, 5148, 1, 0);
        spawn(32822, 32855, 0, 5149, 1, 0);
        spawn(32762, 32916, 0, 5150, 1, 0);
        spawn(32852, 32920, 0, 5151, 1, 0);

        // 1번방 뿌리기
        for (int i = 0; i < 15; i++) {
            spawn(32765, 32818, type.monsterHeading, randomMonster(), 12, 1);
        }
        spawn(32749, 32800, type.monsterHeading, randomMonster(), 0, 1);
        spawn(32749, 32817, type.monsterHeading, randomMonster(), 0, 1);
        spawn(32766, 32833, type.monsterHeading, randomMonster(), 0, 1);
        spawn(32772, 32802, type.monsterHeading, randomMonster(), 0, 1);

        // 2번 방 뿌리기
        spawn(32813, 32805, type.monsterHeading, randomMonster(), 0, 2);
        spawn(32819, 32807, type.monsterHeading, randomMonster(), 0, 2);
        spawn(32819, 32805, type.monsterHeading, randomMonster(), 0, 2);
        for (int i = 0; i < 15; i++) {
            spawn(32833, 32806, type.monsterHeading, randomMonster(), 13, 2);
        }

        // 3번 방 뿌리기
        spawn(32859, 32832, type.monsterHeading, randomMonster(), 0, 3);
        spawn(32857, 32831, type.monsterHeading, randomMonster(), 0, 3);
        spawn(32855, 32834, type.monsterHeading, randomMonster(), 0, 3);
        for (int i = 0; i < 15; i++) {
            spawn(32850, 32853, type.monsterHeading, randomMonster(), 10, 3);
        }

        // 4번 방 뿌리기
        for (int i = 0; i < 15; i++) {
            spawn(32767, 32892, type.monsterHeading, randomMonster(), 12, 4);
        }

        // 5번 방 뿌리기 ( 보스 몬스터 추가 : 아이스 데몬 )
        for (int i = 0; i < 15; i++) {
            spawn(32767, 32892, 6, randomMonster(), 12, 5);
        }
        spawn(32845, 32920, 6, type.bossTemplateId, 0, 5);
    }

    private void spawn(int x, int y, int heading, int npcId, int radius, int room) {
        rooms.get(room).add(CIceCaveSpawn.spawn(x, y, (short) mapId, heading, npcId, radius));
    }
}
