// 상점이 매입할 아이템의 고유 번호와 감정 가격을 보관한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.shop;

public class CAssessedItem {
	private final int _targetId;
	private final int _assessedPrice;

	CAssessedItem(int targetId, int assessedPrice) {
		_targetId = targetId;
		_assessedPrice = assessedPrice;
	}

	public int getTargetId() {
		return _targetId;
	}

	public int getAssessedPrice() {
		return _assessedPrice;
	}
}
