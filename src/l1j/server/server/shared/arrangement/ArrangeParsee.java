// 입력 문자열을 항목별로 변환해 배열로 반환하는 절차를 정의한다.
package l1j.server.server.shared.arrangement;

public interface ArrangeParsee<T>{
	public ArrangeParsee<T> init(Class<T> cls);
	public void ready(int size);
	public void parse(int idx, String data);
	public T[] result();
}
