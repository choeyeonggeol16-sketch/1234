package l1j.server.server.model.monsterbook;


import l1j.server.DatabaseFactory;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;

public class WeeklyMonsterBookRewardDB {
	private static WeeklyMonsterBookRewardDB _instance;
	public static WeeklyMonsterBookRewardDB getInstance(){
		if(_instance == null)
			_instance = new WeeklyMonsterBookRewardDB();
		return _instance;
	}
	
	public static void reload(){
		WeeklyMonsterBookRewardDB old = _instance;
		_instance = new WeeklyMonsterBookRewardDB();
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
	
	private MonsterBookV2Info.SystemT _rewards;
	private WeeklyMonsterBookRewardDB(){
		_rewards = loadRewardInfo();
	}
	
	private MonsterBookV2Info.SystemT loadRewardInfo(){
		MonsterBookV2Info.SystemT sysT = MonsterBookV2Info.SystemT.newInstance();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_wq_reward_info");
				var rs = statement.executeQuery()) {
			while(rs.next())
				sysT.add_rewards(MonsterBookV2Info.SystemT.RewardT.newInstance(rs));
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookRewardDB.class, "loadRewardInfo", failure);
		}
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_wq_reward_items");
				var rs = statement.executeQuery()) {
			while(rs.next()){
				MonsterBookV2Info.SystemT.RewardT rewardT = sysT.get_rewards(rs.getInt("reward_grade"));
				rewardT.add_item_rewards(MonsterBookV2Info.SystemT.RewardT.ItemRewardT.newInstance(rs));
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookRewardDB.class, "loadRewardInfo", failure);
		}
		sysT.set_min_level(MonsterBookManager.BQS_WQ_MINLEVEL);
		return sysT;
	}
	
	public MonsterBookV2Info.SystemT get(){
		return _rewards;
	}
	
	public void dispose(){
		if(_rewards != null){
			_rewards.dispose();
			_rewards = null;
		}
	}
}
