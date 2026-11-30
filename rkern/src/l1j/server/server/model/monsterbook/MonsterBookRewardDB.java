package l1j.server.server.model.monsterbook;

import java.util.ArrayList;
import java.util.HashMap;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.MonsterBookReward;
import l1j.server.server.model.monsterbook.MonsterBookExpReward;
import l1j.server.server.model.monsterbook.MonsterBookItemReward;
import l1j.server.server.model.Instance.L1PcInstance;

public class MonsterBookRewardDB {
	private static MonsterBookRewardDB _instance;
	public static MonsterBookRewardDB getInstance(){
		if(_instance == null)
			_instance = new MonsterBookRewardDB();
		return _instance;
	}
	
	public static void reload(){
		MonsterBookRewardDB old = _instance;
		_instance = new MonsterBookRewardDB();
		if(old != null){
			old.dispose();
			old = null;
		}
	}
	
	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}
	
	private HashMap<Integer, ArrayList<MonsterBookReward>> _rewards;
	private MonsterBookRewardDB(){
		loadRewards();
	}
	
	private HashMap<Integer, ArrayList<MonsterBookReward>> createEmptyReward(){
		HashMap<Integer, ArrayList<MonsterBookReward>> rewards = new HashMap<Integer, ArrayList<MonsterBookReward>>(3);
		for(int i=3; i>=1; --i)
			rewards.put(i, new ArrayList<MonsterBookReward>(4));
		return rewards;
	}
	
	private void loadRewards(){
		_rewards = createEmptyReward();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_reward_info");
				var rs = statement.executeQuery()) {
			while(rs.next()){
				MonsterBookExpReward reward = MonsterBookExpReward.newInstance(rs);
				_rewards.get(reward.getGrade()).add(reward);
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(MonsterBookRewardDB.class, "loadRewards", failure);
		}
		
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_reward_items");
				var rs = statement.executeQuery()) {
			while(rs.next()){
				MonsterBookItemReward reward = MonsterBookItemReward.newInstance(rs);
				_rewards.get(reward.getGrade()).add(reward);
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(MonsterBookRewardDB.class, "loadRewards", failure);
		}
	}
	
	public void doReward(L1PcInstance pc, int grade){
		for(MonsterBookReward reward : _rewards.get(grade))
			reward.doReward(pc);
	}
	
	
	public void dispose(){
		if(_rewards != null){
			for(ArrayList<MonsterBookReward> list : _rewards.values())
				list.clear();
			_rewards.clear();
			_rewards = null;
		}
	}
}
