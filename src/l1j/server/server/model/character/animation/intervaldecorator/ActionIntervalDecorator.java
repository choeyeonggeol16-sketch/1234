package l1j.server.server.model.character.animation.intervaldecorator;

import l1j.server.server.model.CCreature;

public interface ActionIntervalDecorator<T extends CCreature> {
	public double decoration(T owner, double interval);
}
