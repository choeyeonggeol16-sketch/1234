// 경주에 사용되는 표의 정보를 담는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

import l1j.server.server.model.Instance.User;

public class CRaceTicket extends CItemConstInfo {
	private static final long serialVersionUID = 1L;
	public CRaceTicket() {
	}

	private boolean _stackable;
	public boolean isStackable() {
		return _stackable;
	}

	public void set_stackable(boolean stackable) {
		_stackable = stackable;
	}

	@Override
	public void equipmentItem(User pc, boolean isEquipped) {
	}

	@Override
	public int getMagicHitup(){
		return 0;
	}

	@Override
	public void setMagicHitup(int i){
	}
}
