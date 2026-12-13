// 대화 설정에 지정된 NPC와 직업, 동작 이름의 일치 여부를 확인한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.action;

import java.util.Arrays;
import java.util.StringTokenizer;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.npc.dialog.CNpcHtml;
import org.w3c.dom.Element;

public abstract class CNpcXmlAction implements CNpcAction {
	private static final int[] ANY_NPC = new int[0];
	private static final String CLASSES = "PKEWDTB";
	private final String _name;
	private final int[] _npcIds;
	private final int _minLevel;
	private final int _maxLevel;
	private final int _questId;
	private final int _questStep;
	private final int _classMask;

	public CNpcXmlAction(Element element) {
		String name = element.getAttribute("Name");
		_name = name.isEmpty() ? null : name;
		_npcIds = parseNpcIds(element.getAttribute("NpcId"));
		int level = CNpcXmlParser.getIntAttribute(element, "Level", 0);
		_minLevel = level == 0 ? CNpcXmlParser.getIntAttribute(element, "LevelMin", 1) : level;
		_maxLevel = level == 0 ? CNpcXmlParser.getIntAttribute(element, "LevelMax", 99) : level;
		_questId = CNpcXmlParser.parseQuestId(element.getAttribute("QuestId"));
		_questStep = CNpcXmlParser.parseQuestStep(element.getAttribute("QuestStep"));

		_classMask = parseClasses(element.getAttribute("Class"));
	}

	private static int parseClasses(String classes) {
		int mask = 0;
		for (int i = 0; i < classes.length(); i++) {
			int type = CLASSES.indexOf(Character.toUpperCase(classes.charAt(i)));
			if (type < 0) throw new IllegalArgumentException("Unknown NPC action class: " + classes.charAt(i));
			mask |= 1 << type;
		}
		return mask;
	}

	private static int[] parseNpcIds(String npcIds) {
		if (npcIds.isEmpty()) return ANY_NPC;
		StringTokenizer tok = new StringTokenizer(npcIds.replace(" ", ""), ",");
		int count = tok.countTokens();
		if (count == 0) return ANY_NPC;
		int[] result = new int[count];
		for (int i = 0; i < result.length; i++) {
			result[i] = Integer.parseInt(tok.nextToken());
		}
		Arrays.sort(result);
		return result;
	}

	private boolean acceptsNpcId(CWorldObject obj) {
		if (0 < _npcIds.length) {
			if (!(obj instanceof CNPC)) {
				return false;
			}
			int npcId = ((CNPC) obj).getNpcTemplate().get_npcId();

			if (Arrays.binarySearch(_npcIds, npcId) < 0) {
				return false;
			}
		}
		return true;
	}

	private boolean acceptsCharType(int type) {
		return _classMask == 0 || (type >= 0 && type < CLASSES.length() && (_classMask & (1 << type)) != 0);
	}

	private boolean acceptsActionName(String name) {
		if (_name == null) {
			return true;
		}
		return _name.equals(name);
	}

	final String indexedName() {
		return _name;
	}

	final int indexedNpcCount() {
		return _npcIds.length;
	}

	final int indexedNpcId(int index) {
		return _npcIds[index];
	}

    final boolean hasDefaultConditions() {
        return _name == null && _npcIds.length == 0 && _classMask == 0
                && _questId == -1 && _questStep == -1
                && _minLevel == 1 && _maxLevel == 99;
    }

    static String sourceDescription(Element element) {
        String source = element.getOwnerDocument().getDocumentURI();
        return (source == null ? "NPC action XML" : source) + " <" + element.getTagName()
                + "> Name=" + element.getAttribute("Name") + " NpcId=" + element.getAttribute("NpcId");
    }

    static CNpcHtml rejectUnsafeQuestReward(User pc) {
        SC_SystemMessage.send(pc, "이 NPC의 퀘스트 보상 설정을 확인해 주세요.");
        return ABORTED;
    }

	private boolean acceptsQuest(User pc) {
		if (_questId == -1) {
			return true;
		}
		if (_questStep == -1) {
			return 0 < pc.getQuest().get_step(_questId);
		}
		return pc.getQuest().get_step(_questId) == _questStep;
	}

	public boolean acceptsRequest(String actionName, User pc, CWorldObject obj) {
		if (!acceptsActionName(actionName) || !acceptsNpcId(obj)) {
			return false;
		}
		int level = pc.getLevel();
		if (level < _minLevel) {
			SC_SystemMessage.send(pc, "레벨 " + _minLevel + "부터 입장 가능합니다!");
			return false;
		}
		if (level > _maxLevel) {
			SC_SystemMessage.send(pc, "레벨 " + _maxLevel + "까지 이용 가능합니다!");
			return false;
		}
		return acceptsQuest(pc) && acceptsCharType(pc.getType());
	}

	public abstract CNpcHtml execute(String actionName, User pc, CWorldObject obj, byte args[]);

	public CNpcHtml executeWithAmount(String actionName, User pc, CWorldObject obj, int amount) {
		return null;
	}
}
