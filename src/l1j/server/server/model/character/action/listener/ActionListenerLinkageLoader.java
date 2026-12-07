package l1j.server.server.model.character.action.listener;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.HashMap;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

public class ActionListenerLinkageLoader{
	private static ActionListenerLinkageLoader _instance;
	public static ActionListenerLinkageLoader getInstance(){
		if(_instance == null)
			_instance = new ActionListenerLinkageLoader();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static synchronized void reload() { _instance = new ActionListenerLinkageLoader(); }

	private HashMap<Integer, ActionListenerLinkage> _linkages;
	private ActionListenerLinkageLoader(){
		_linkages = load();
	}
	
	private HashMap<Integer, ActionListenerLinkage> load(){
		HashMap<Integer, ActionListenerLinkage> linkages = new HashMap<Integer, ActionListenerLinkage>(8);
		try (var rs = CDefinitionScript.open("tb_act_listener_linkage_item")) {
			while(rs.next()){
				ActionListenerLinkage linkage = ActionListenerLinkage.newInstance(rs);
				linkages.put(linkage.get_item_id(), linkage);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load action linkages", failure);
		}
		return linkages;
	}

	public boolean use_item(L1PcInstance pc, L1ItemInstance item){
		ActionListenerLinkage linkage = _linkages.get(item.getItemId());
		if(linkage == null)
			return false;
		
		linkage.use_item(pc, item);
		return true;
	}

	public void dispose(){
		if(_linkages != null){
			_linkages.clear();
			_linkages = null;
		}
	}
}
