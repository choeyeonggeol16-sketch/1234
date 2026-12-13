// 아이템 사용에 연결된 행동 규칙을 불러오고 실행한다.
package l1j.server.server.model.character.action.listener;

import java.util.HashMap;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;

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
		try (var rs = CDefinitionScript.open("act_listener_linkage_item")) {
			while(rs.next()){
				ActionListenerLinkage linkage = ActionListenerLinkage.newInstance(rs);
				linkages.put(linkage.get_item_id(), linkage);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load action linkages", failure);
		}
		return linkages;
	}

	public boolean use_item(User pc, CItem item){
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
