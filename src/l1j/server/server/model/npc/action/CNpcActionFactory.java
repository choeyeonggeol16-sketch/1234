/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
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
