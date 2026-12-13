// 몬스터 도감 보상으로 지급할 경험치 정보를 담는다.
package l1j.server.server.model.monsterbook;

import java.sql.ResultSet;
import java.sql.SQLException;

public class MonsterBookExpReward extends MonsterBookReward{
	public static MonsterBookExpReward newInstance(ResultSet rs) throws SQLException{
		return newInstance(rs.getInt("reward_grade"), rs.getInt("reward_exp"));
	}

	public static MonsterBookExpReward newInstance(int grade, int exp){
		MonsterBookExpReward reward = new MonsterBookExpReward();
		reward.setGrade(grade);
		reward.setExp(exp);
		return reward;
	}

	private int _exp;
	private MonsterBookExpReward(){}

	public void setExp(int exp){
		_exp = exp;
	}

	public int getExp(){
		return _exp;
	}

}
