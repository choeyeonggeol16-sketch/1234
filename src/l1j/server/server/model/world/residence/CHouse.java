// 아지트의 이름과 면적, 위치와 관리인 정보를 보관한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.residence;

import java.util.Calendar;

public class CHouse {
	public CHouse() {
	}

	private int _houseId;

	public int getHouseId() {
		return _houseId;
	}

	public void setHouseId(int i) {
		_houseId = i;
	}

	private String _houseName;

	public String getHouseName() {
		return _houseName;
	}

	public void setHouseName(String s) {
		_houseName = s;
	}

	private int _houseArea;

	public int getHouseArea() {
		return _houseArea;
	}

	public void setHouseArea(int i) {
		_houseArea = i;
	}

	private String _location;

	public String getLocation() {
		return _location;
	}

	public void setLocation(String s) {
		_location = s;
	}

	private int _keeperId;

	public int getKeeperId() {
		return _keeperId;
	}

	public void setKeeperId(int i) {
		_keeperId = i;
	}

	private volatile boolean _isOnSale;

	public boolean isOnSale() {
		return _isOnSale;
	}

	public void setOnSale(boolean flag) {
		_isOnSale = flag;
	}

	private boolean _isPurchaseBasement;

	public boolean isPurchaseBasement() {
		return _isPurchaseBasement;
	}

	public void setPurchaseBasement(boolean flag) {
		_isPurchaseBasement = flag;
	}

	private volatile Calendar _taxDeadline;

	public Calendar getTaxDeadline() {
		return _taxDeadline;
	}

	public void setTaxDeadline(Calendar i) {
		_taxDeadline = i;
	}

}
