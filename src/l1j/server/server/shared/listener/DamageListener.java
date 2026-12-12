package l1j.server.server.shared.listener;

import l1j.server.server.model.CCreature;

public interface DamageListener<T extends CCreature>{
	public boolean is_filter(CCreature attacker, T receiver, int damage);
	public Object on_damage(CCreature attacker, T receiver, int damage);
	public Object on_daed(CCreature attacker, T deather);
}
