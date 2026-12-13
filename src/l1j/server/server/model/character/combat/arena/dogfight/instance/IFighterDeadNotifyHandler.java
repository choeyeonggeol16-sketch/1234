// 투견이 쓰러졌을 때 경기 측에 알리는 방식을 정의한다.
package l1j.server.server.model.character.combat.arena.dogfight.instance;

public interface IFighterDeadNotifyHandler {
	public void on_dead_fighter(CDogFightFighter dogfighter);
}
