// 지정 이동 설정을 불러오고 아이템 사용에 따라 이동을 처리한다.
package l1j.server.server.model.item.teleport.designated;

import java.util.HashMap;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public class DesignatedTeleportLoader{
	private static DesignatedTeleportLoader _instance;
	public static DesignatedTeleportLoader getInstance(){
		if(_instance == null)
			_instance = new DesignatedTeleportLoader();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static synchronized void reload() { _instance = new DesignatedTeleportLoader(); }

	private HashMap<Integer, DesignatedTeleportElement> _elements;
	private DesignatedTeleportLoader(){
		_elements = load();
	}

	private HashMap<Integer, DesignatedTeleportElement> load(){
		HashMap<Integer, DesignatedTeleportElement> elements = new HashMap<Integer, DesignatedTeleportElement>(256);
		try (var rs = CDefinitionScript.open("designate_teleport_scroll")) {
			while(rs.next()){
				DesignatedTeleportElement element = DesignatedTeleportElement.newInstance(rs);
				elements.put(element.get_item_id(), element);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load designated teleport definitions", failure);
		}

		return elements;
	}

	public boolean use_item(User pc, CItem item){
		DesignatedTeleportElement element = _elements.get(item.getItemId());
		if(element == null)
			return false;

		if (pc.hasSkillEffect(CSkillId.버닝샷)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
			return false;
		}
		if (pc.hasSkillEffect(CSkillId.쉐도우제약)) {
			SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
			return false;
		}

		element.use(pc, item);
		return true;
	}

	public void dispose(){
		if(_elements != null){
			_elements.clear();
			_elements = null;
		}
	}
}
