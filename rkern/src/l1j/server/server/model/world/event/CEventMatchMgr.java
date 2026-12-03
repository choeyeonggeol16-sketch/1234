package l1j.server.server.model.world.event;

import l1j.server.server.datatables.UBTable;
import l1j.server.server.model.L1UltimateBattle;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightLoader;

/** Server lifecycle for events whose rounds and rewards stay with the match owner. */
public final class CEventMatchMgr {
    private CEventMatchMgr() {}

    public static void Init() {
        CEventManager.getInstance().Reload(new CEvent("ultimate-battle", CEvent.Type.ET_MATCH, false) {
            @Override protected long DoTickAction(long now) {
                UBTable.getInstance().getUb(1).start();
                return DONE;
            }

            @Override protected void Stop() {
                UBTable.getInstance().getAllUb().forEach(L1UltimateBattle::stop);
            }
        });
        DogFightLoader.getInstance().startAutomaticReservation();
    }
}
