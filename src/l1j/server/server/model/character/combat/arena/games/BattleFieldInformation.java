// 배틀필드 경기에 사용할 기본 정보를 구성한다.
package l1j.server.server.model.character.combat.arena.games;

import l1j.server.server.model.character.combat.arena.CombatInformation;

public class BattleFieldInformation extends CombatInformation{
	public static BattleFieldInformation newInstance(){
		return new BattleFieldInformation();
	}

	private BattleFieldInformation(){}
}
