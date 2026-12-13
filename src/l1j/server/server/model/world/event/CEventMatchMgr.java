// 무한대전과 투견 경기를 일정에 따라 시작하도록 등록한다.
package l1j.server.server.model.world.event;

import l1j.server.server.datatables.UBTable;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightLoader;

public final class CEventMatchMgr {
    private CEventMatchMgr() {}

    public static void Init() {
        CEventManager.getInstance().Reload(new CUltimateBattleEvent());
        DogFightLoader.getInstance().startAutomaticReservation();
    }

    private static void CreateEventMatch(long now) {
        synchronized (UBTable.class) {
            for (var arena : UBTable.getInstance().getAllUb()) {
                if (arena.checkUbTime(now)) arena.StartScheduledBattle(now);
            }
        }
    }

    private static void DeleteEventMatch(boolean returnPlayers) {
        synchronized (UBTable.class) {
            for (var arena : UBTable.getInstance().getAllUb()) arena.StopBattle(returnPlayers);
        }
    }

    private static final class CUltimateBattleEvent extends CEvent {
        private long checkedThrough = Long.MIN_VALUE;

        CUltimateBattleEvent() { super("ultimate-battle", Type.ET_MATCH, true); }

        @Override protected void Reload(CEvent previous) {
            checkedThrough = ((CUltimateBattleEvent) previous).checkedThrough;
        }

        @Override protected long DoTickAction(long now) {
            long minute = now - Math.floorMod(now, 60_000L);
            if (minute > checkedThrough) {
                CreateEventMatch(now);
                checkedThrough = minute;
            }
            return minute + 60_000L;
        }

        @Override protected void Deactivate() { DeleteEventMatch(true); }

        @Override protected void Stop() { DeleteEventMatch(false); }
    }
}
