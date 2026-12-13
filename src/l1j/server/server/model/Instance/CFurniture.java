// 월드에 배치된 가구를 원본 아이템과 연결하고 철거를 처리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.model.CWorld;
import l1j.server.server.templates.CNPCClassConst;

public class CFurniture extends CNPC {

	private static final long serialVersionUID = 1L;

	private volatile int _itemObjId;

	public CFurniture(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User player) {}

	@Override
	public void deleteMe() {
		deleteFieldOrFurnitureObject();
	}

	public int getItemObjId() {
		return _itemObjId;
	}

	public void setItemObjId(int itemId) {
		_itemObjId = itemId;
		CWorld.furnitureItemChanged(this);
	}

}
