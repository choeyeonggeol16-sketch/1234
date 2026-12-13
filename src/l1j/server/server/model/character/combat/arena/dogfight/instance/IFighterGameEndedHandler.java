// 투견 경기 종료 시 선수별 후속 처리 방식을 정의한다.
package l1j.server.server.model.character.combat.arena.dogfight.instance;

import java.util.ArrayList;

public interface IFighterGameEndedHandler {
	public void on_ended(int winner_id, ArrayList<CDogFightFighter> winners);
}
