// 몬스터 도감 보상으로 지급할 아이템 종류와 수량을 담는다.
package l1j.server.server.model.monsterbook;

import java.sql.ResultSet;
import java.sql.SQLException;

public class MonsterBookItemReward extends MonsterBookReward{
	public static MonsterBookItemReward newInstance(ResultSet rs) throws SQLException{
		return newInstance(rs.getInt("reward_grade"), rs.getInt("reward_item_id"), rs.getInt("reward_amount"));
	}

	public static MonsterBookItemReward newInstance(int grade, int itemId, int amount){
		MonsterBookItemReward reward = new MonsterBookItemReward();
		reward.setGrade(grade);
		reward.setItemId(itemId);
		reward.setAmount(amount);
		return reward;
	}

	private int _itemId;
	private int _amount;
	private MonsterBookItemReward(){
	}

	public int getItemId(){
		return _itemId;
	}

	public void setItemId(int itemId){
		_itemId = itemId;
	}

	public int getAmount(){
		return _amount;
	}

	public void setAmount(int amount){
		_amount = amount;
	}

}
