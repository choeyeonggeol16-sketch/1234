// 캐릭터 상태에 따라 동작 간격을 보정하는 규칙을 정의한다.
package l1j.server.server.model.character.animation.intervaldecorator;

import l1j.server.server.model.CCreature;

public interface ActionIntervalDecorator<T extends CCreature> {
	public double decoration(T owner, double interval);
}
