// 이벤트를 전달받는 공통 규약을 정의한다.
package l1j.server.server.shared.listener;

public interface IGenericListener<T>{
	public T on(T t);
}
