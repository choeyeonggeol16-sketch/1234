// NPC 대화에 사용할 화면 이름과 문구에 넣을 값을 담는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.dialog;

public class CNpcHtml {
	private final String _name;
	private final String _args[];

	public static final CNpcHtml HTML_CLOSE = new CNpcHtml("");

	public CNpcHtml(String name) {
		this(name, new String[] {});
	}

	public CNpcHtml(String name, String... args) {
		if (name == null || args == null) {
			throw new NullPointerException();
		}
		_name = name;
		_args = args;
	}

	public String getName() {
		return _name;
	}

	public String[] getArgs() {
		return _args;
	}
}
