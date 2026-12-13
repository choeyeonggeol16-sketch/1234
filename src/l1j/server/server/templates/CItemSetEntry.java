// 아이템 세트의 구성 항목을 나타낸다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

public class CItemSetEntry {
	private final int id;
	private final int amount;
	private final int enchant;

	public CItemSetEntry(int id, int amount, int enchant) {
		super();
		this.id = id;
		this.amount = amount;
		this.enchant = enchant;
	}

	public int getId() {
		return id;
	}

	public int getAmount() {
		return amount;
	}

	public int getEnchant() {
		return enchant;
	}
}
