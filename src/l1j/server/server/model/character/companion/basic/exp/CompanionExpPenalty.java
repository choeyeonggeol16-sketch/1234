// 펫의 경험치 획득에 적용할 감점률을 조회한다.
package l1j.server.server.model.character.companion.basic.exp;

import l1j.server.server.model.item.CDefinitionScript;

public class CompanionExpPenalty {
	private static volatile int[] m_companion_penalties;
	public static void do_load(){
		int[] companion_penalties = new int[128];
		try (var rs = CDefinitionScript.open("companion_penalty")) {
			while(rs.next())
				companion_penalties[rs.getInt("level")] = rs.getInt("penalty");
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load companion_penalty definition", failure);
		}
		m_companion_penalties = companion_penalties;
	}

	public static int get_companion_penalty(int level){
		return m_companion_penalties[level];
	}

	public static double get_companion_penalty_rate(int level) {
		return 1.0 / m_companion_penalties[level];
	}
}
