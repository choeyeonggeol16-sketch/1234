// 레이드 보상을 지급하는 공통 호출 방식을 정의한다.
package l1j.server.server.model.world.instance.raid.compensator;

public interface CompensatorElement {
	public void compensate(Object obj);
}
