// 키와 해당 값을 한 쌍으로 보관한다.
package l1j.server.server.shared;

public class KeyValuePair<T, K> {
	public T key;
	public K value;
	public KeyValuePair(){}
	public KeyValuePair(T key, K value){
		this.key = key;
		this.value = value;
	}
}
