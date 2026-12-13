// 투견 경기 자료를 불러오고 예약한 경기를 시작한다.
package l1j.server.server.model.character.combat.arena.dogfight;

import java.util.ArrayList;
import java.util.concurrent.RejectedExecutionException;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMessenger;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameInfo;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameManager;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager;
import l1j.server.server.model.character.combat.arena.dogfight.skills.DogFightSkill;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.event.CEventTimer;
import l1j.server.server.model.world.instance.CInstantZoneWork;

public class DogFightLoader {
	private static DogFightLoader m_instance;
	public static DogFightLoader getInstance(){
		if(m_instance == null)
			m_instance = new DogFightLoader();
		return m_instance;
	}

	private volatile DogFightGameManager m_current_manager;
    private static final String RESERVATION = "dogfight-auto-reservation";
    private volatile boolean autoStart;
	private DogFightLoader(){
		DogFightSettings.do_load();
		DogFightGameInfo.do_load();
		DogFightSkill.do_load();
		DogFightHistory.getInstance();
		DogFightTicketIdManager.getInstance();
		CNPC messenger = CWorld.getInstance().findNpc(DogFightSettings.MESSENGER_NPC_ID);
		if(messenger != null && messenger instanceof CMessenger)
			((CMessenger)messenger).set_current_message(DogFightSettings.MESSENGER_SELL_CLOSING_MESSAGE);
	}

    public void startAutomaticReservation() {
        if (!DogFightSettings.IS_ON_RUN || autoStart) return;
        autoStart = true;
        if (!CEventManager.getInstance().Reload(new CEventTimer(RESERVATION, CEvent.Type.ET_MATCH, 30_000L, 0L, () -> {
            if (!CInstantZoneWork.tryExecute(this::startReservedMatches))
                throw new RejectedExecutionException("Dogfight reservation admission unavailable");
        }))) autoStart = false;
    }

    private synchronized void startReservedMatches() {
        if (autoStart && !is_reservation_game()) {
            do_reservation_game(DogFightSettings.IS_ON_GAMES, -1);
        }
    }

    public synchronized void stopTimers() {
        autoStart = false;
        if (m_current_manager != null) m_current_manager.stopTimers();
    }

	public synchronized void close_current_game(){
		if(m_current_manager != null){
			m_current_manager.do_cancel_game();
			m_current_manager = null;
		}
	}

	public synchronized void do_reservation_game(ArrayList<Integer> games_id, int match_count){
		m_current_manager = DogFightGameManager.newInstance(games_id, match_count == -1 ? Integer.MAX_VALUE : match_count);
		m_current_manager.execute();
	}

	public boolean is_reservation_game(){
		return m_current_manager != null;
	}
}
