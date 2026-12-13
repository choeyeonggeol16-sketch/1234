// 마비 효과의 식별과 해제에 필요한 공통 동작을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model;

public abstract class CParalysis {
	public abstract int getEffectId();

	public abstract void cure();
}
