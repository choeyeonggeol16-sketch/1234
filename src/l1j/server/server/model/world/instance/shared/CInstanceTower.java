package l1j.server.server.model.world.instance.shared;

import java.util.LinkedList;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CTower;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.shared.listener.DamageListener;
import l1j.server.server.templates.CNPCClassConst;
@SuppressWarnings("serial")
public class CInstanceTower extends CTower{
	protected static final int[] CRACK_STATUS = new int[]{ActionCodes.ACTION_TowerCrack1, ActionCodes.ACTION_TowerCrack2, ActionCodes.ACTION_TowerCrack3};

	private LinkedList<DamageListener<CInstanceTower>> _damage_listeners;
	public CInstanceTower(CNPCClassConst template) {
		super(template);
		_damage_listeners = new LinkedList<DamageListener<CInstanceTower>>();
	}

	public void add_damage_listeners(DamageListener<CInstanceTower> listener){
		if(_damage_listeners == null)
			_damage_listeners = new LinkedList<DamageListener<CInstanceTower>>();
		_damage_listeners.add(listener);
	}

	private void on_death(){
		if(_damage_listeners != null){
			for(DamageListener<CInstanceTower> listener : _damage_listeners)
				listener.on_daed(_lastattacker, this);
			_damage_listeners.clear();
			_damage_listeners = null;
		}
	}

	protected void do_crack_status(int status){
		int act = CRACK_STATUS[status - 1];
		SC_DoActionGFX.broadcast(this, act);
		setStatus(act);
		_crackStatus = status;
	}

	protected void do_death(User pc){
		_crackStatus = 0;
		set_death(pc);
	}

	protected void set_death(User pc){
		setDead(true);
		setStatus(ActionCodes.ACTION_TowerDie);
		_lastattacker = pc;
		SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_TowerDie);
		on_death();
	}

	@Override
	public void receiveDamage(CCreature attacker, int damage){
		if(!attacker.instanceOf(CObjectType.PC) || attacker == null)
			return;

		if(_damage_listeners != null){
			for(DamageListener<CInstanceTower> listener : _damage_listeners){
				if(!listener.is_filter(attacker, this, damage))
					return;
			}
		}

		User pc = (User)attacker;
		int currentHp = getCurrentHp();
		if(currentHp > 0 && !isDead()){
			int newHp = currentHp - damage;
			setCurrentHp(newHp);
			if(newHp <= 0){
				if(!isDead()){
					do_death(pc);
				}
				return;
			}
			int p = (int) (((double) newHp / (double) getMaxHp()) * 100D);
			if(p <= 25){
				if(_crackStatus != 3){
					do_crack_status(3);
				}
			}else if(p <= 50){
				if(_crackStatus != 2){
					do_crack_status(2);
				}
			}else if(p <= 75){
				if(_crackStatus != 1){
					do_crack_status(1);
				}				
			}
			if(_damage_listeners != null){
				for(DamageListener<CInstanceTower> listener : _damage_listeners){
					listener.on_damage(attacker, this, damage);
				}
			}
		}else if(!isDead()){
			do_death(pc);
		}
	}

}
