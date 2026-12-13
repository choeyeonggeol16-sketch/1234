// 대상 객체와 수량, 강화 수치를 한데 묶어 전달한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model;

public class CObjectAmount<T> {
	private final T _obj;
	private final int _amount;
	private final int _en;

	public CObjectAmount(T obj, int amount, int en) {
		_obj = obj;
		_amount = amount;
		_en = en;
	}

	public T getObject() {	return _obj;	}

	public int getAmount() {	return _amount;	}

	public int getEnchant() {	return _en;	}
}
