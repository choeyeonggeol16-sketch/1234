package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.HashMap;



public class CraftProbability {
	private static volatile CraftProbability _instance;
	public static CraftProbability getInstance(){
		if(_instance == null)
			_instance = new CraftProbability();
		return _instance;
	}
	
	public static synchronized void reload(){
		_instance = new CraftProbability();
	}
	
	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}
	
	private HashMap<Integer, Integer> _craft_probabilities;
	private CraftProbability(){
		_craft_probabilities = load_probabilities();
	}
	
	private HashMap<Integer, Integer> load_probabilities(){
		HashMap<Integer, Integer> probs = new HashMap<Integer, Integer>(256);
		try (var rs = CDefinitionScript.open("craft_probability")) {
			while(rs.next())
				probs.put(rs.getInt("craft_id"), rs.getInt("prob_by_million"));
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load CraftProbability definition", failure);
		}
		return probs;
	}
	
	public Integer get(Integer craft_id){
		return _craft_probabilities.get(craft_id);
	}
	
	public void dispose(){
		if(_craft_probabilities != null){
			_craft_probabilities.clear();
			_craft_probabilities = null;
		}
	}
}
