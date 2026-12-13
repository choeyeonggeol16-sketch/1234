// 캐릭터 이름과 관련된 식별 정보를 담는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

public final class CCharName {
	private final int id;
	private final String name;
	private final String accountName;

	public CCharName(int id, String name) {
		this(id, name, null);
	}

	public CCharName(int id, String name, String accountName) {
		this.id = id;
		this.name = name;
		this.accountName = accountName;
	}

	public int getId() { return id; }

	public String getName() { return name; }
	public String getAccountName() { return accountName; }
}
