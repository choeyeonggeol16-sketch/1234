// 발라카스 전투방의 예약과 입장, 취소를 관리한다.
package l1j.server.server.model.world.instance.dungeon.valakasroom;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.shared.GameRandom;

public class ValakasRoomSystem {
    private static final ValakasRoomSystem INSTANCE = new ValakasRoomSystem();
    private static final int FIRST_MAP = 2600;
    private static final int CAPACITY = 49;
    private final CInstantZoneManager<ValakasStart> rooms = new CInstantZoneManager<>(CAPACITY);

    public static ValakasRoomSystem getInstance() {
        return INSTANCE;
    }

    public ValakasStart reserve(User pc) {
        CInstantZone<ValakasStart> zone = rooms.tryOpen(FIRST_MAP, FIRST_MAP, FIRST_MAP + 1, FIRST_MAP + CAPACITY - 1);
        if (zone == null) return null;
        ValakasStart room = new ValakasStart(zone, pc);
        try {
            zone.setExit(33705, 32504, 4);
            zone.onClose(room::cleanup);
            zone.bind(room);
            int id = zone.mapId();
            ValakasRoomSpawn spawn = ValakasRoomSpawn.getInstance();
            room.BasicNpcList = spawn.fillRequiredSpawnTable(id, 2);
            room.BossList = spawn.fillRequiredSpawnTable(id, 1000 + GameRandom.nextInt(3));
            room.NpcList = spawn.fillRequiredSpawnTable(id, 1);
            return room;
        } catch (RuntimeException failure) {
            room.endRaid();
            throw failure;
        }
    }

    public void enter(ValakasStart room, User pc) {
        room.enter(pc);
    }

    public void cancel(ValakasStart room) {
        if (CInstantZoneWork.schedule(room::endRaid, 1L) == null) room.endRaid();
    }

    public int countStartRaid() {
        return rooms.size();
    }
}
