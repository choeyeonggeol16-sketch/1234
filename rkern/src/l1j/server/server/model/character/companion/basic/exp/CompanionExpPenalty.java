package l1j.server.server.model.character.companion.basic.exp;


import l1j.server.DatabaseFactory;


public class CompanionExpPenalty {
	private static int[] m_companion_penalties;
	public static void do_load(){
		int[] companion_penalties = new int[128];
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from companion_penalty");
				var rs = statement.executeQuery()) {
			while(rs.next())
				companion_penalties[rs.getInt("level")] = rs.getInt("penalty");
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(CompanionExpPenalty.class, "do_load", failure);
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
