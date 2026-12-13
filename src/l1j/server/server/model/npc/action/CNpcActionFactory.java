// 설정에 지정된 동작 종류를 찾아 실행할 NPC 동작을 생성한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.action;

import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.w3c.dom.Element;

public class CNpcActionFactory {
	private static Logger _log = Logger.getLogger(CNpcActionFactory.class.getName());
	private static Map<String, Constructor<CNpcAction>> _actions = new HashMap<String, Constructor<CNpcAction>>();

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Constructor<CNpcAction> loadConstructor(Class c) throws NoSuchMethodException {
		return c.getConstructor(new Class[] { Element.class });
	}

	static {
		try {
			_actions.put("Action", loadConstructor(CNpcListedAction.class));
			_actions.put("MakeItem", loadConstructor(CNpcMakeItemAction.class));
			_actions.put("ShowHtml", loadConstructor(CNpcShowHtmlAction.class));
			_actions.put("SetQuest", loadConstructor(CNpcSetQuestAction.class));
			_actions.put("Teleport", loadConstructor(CNpcTeleportAction.class));
		} catch (NoSuchMethodException e) {
			_log.log(Level.SEVERE, "NpcAction의 클래스 로드에 실패", e);
		}
	}

	public static CNpcAction newAction(Element element) {
		try {
			Constructor<CNpcAction> con = _actions.get(element.getNodeName());
			return con.newInstance(element);
		} catch (NullPointerException e) {
			_log.warning(element.getNodeName() + " 미정도리의 NPC 액션입니다");
			System.out.println(element.getNodeName() + " 미정도리의 NPC 액션입니다");
		} catch (Exception e) {
			_log.log(Level.SEVERE, "NpcAction의 클래스 로드에 실패", e);
			System.out.println(element.getNodeName());
		}
		return null;
	}
}
