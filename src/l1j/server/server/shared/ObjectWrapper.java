// 여러 곳에서 같은 값을 읽고 변경할 수 있도록 하나의 객체에 담는다.
package l1j.server.server.shared;

public class ObjectWrapper<T> {
	public T value;
	public ObjectWrapper(){

	}
}
