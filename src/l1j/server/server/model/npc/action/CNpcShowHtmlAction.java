// NPC 대화에서 지정된 안내 화면을 플레이어에게 보여 준다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.action;

import java.util.ArrayList;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.npc.dialog.CNpcHtml;
import l1j.server.server.utils.IterableElementList;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public class CNpcShowHtmlAction extends CNpcXmlAction {
	private final String _htmlId;
	private final String[] _args;

	public CNpcShowHtmlAction(Element element) {
		super(element);

		_htmlId = element.getAttribute("HtmlId");
		NodeList list = element.getChildNodes();
		ArrayList<String> dataList = new ArrayList<String>();
		for (Element elem : new IterableElementList(list)) {
			if (elem.getNodeName().equalsIgnoreCase("Data")) {
				dataList.add(elem.getAttribute("Value"));
			}
		}
		_args = dataList.toArray(new String[dataList.size()]);
	}

	@Override
	public CNpcHtml execute(String actionName, User pc, CWorldObject obj, byte[] args) {
		return new CNpcHtml(_htmlId, _args);
	}

}
