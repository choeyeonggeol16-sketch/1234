package l1j.server.server.model.character.combat.arena.loader;

import java.util.HashMap;
import java.util.LinkedList;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.combat.arena.CombatEGameType;
import l1j.server.server.model.item.reward.AbstractReward;

public class CombatRewardLoader{
	private static final String[] REWARD_KIND = new String[]{
		"WINNER_KEEP", "WINNER_DEAD", "LOSER_KEEP", "LOSER_DEAD"
	};
	
	private static CombatRewardLoader _instance;
	public static CombatRewardLoader getInstance(){
		if(_instance == null)
			_instance = new CombatRewardLoader();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static void reload(){
		CombatRewardLoader old = _instance;
		_instance = new CombatRewardLoader();
		if(old != null){
			old.dispose();
			old = null;
		}
	}

	private HashMap<Integer, AbstractReward[][]> _rewards;
	private CombatRewardLoader(){
		_rewards = load();
	}
	
	private HashMap<Integer, AbstractReward[][]> load(){
		CombatEGameType[] g_types = CombatEGameType.values();
		int types_size = g_types.length;
		HashMap<Integer, AbstractReward[][]> rewards = new HashMap<Integer, AbstractReward[][]>(types_size);

		for(int i = types_size - 1; i>=0; --i){
			if(g_types[i].equals(CombatEGameType.NONE))
				continue;
			
			final int type_index = i;
			AbstractReward[][] reward_2d = new AbstractReward[REWARD_KIND.length][];
			rewards.put(g_types[type_index].to_int(), reward_2d);
			
			for(int k=REWARD_KIND.length - 1; k>=0; --k){
				final int kind_index = k;
				try (var connection = DatabaseFactory.getInstance().getConnection();
						var pstm = connection.prepareStatement("select * from tb_combat_rewards where combat_type=? and kind=?")) {
					pstm.setString(1, g_types[type_index].to_kr_desc());
					pstm.setString(2, REWARD_KIND[kind_index]);
					try (var rs = pstm.executeQuery()) {
						LinkedList<AbstractReward> list = new LinkedList<AbstractReward>();
						while(rs.next())
							list.add(AbstractReward.newInstance(rs));

						int size = list.size();
						reward_2d[kind_index] = size > 0 ? list.toArray(new AbstractReward[size]) : null;
					}
				} catch (Exception failure) {
					DatabaseFactory.logOperationFailure(CombatRewardLoader.class, "load", failure);
				}
				
			}
		}
		return rewards;
	}

	public AbstractReward[][] get(CombatEGameType g_type){
		return _rewards.get(g_type.to_int());
	}
	
	public void dispose(){
		if(_rewards != null){
			_rewards.clear();
			_rewards = null;
		}
	}
}
