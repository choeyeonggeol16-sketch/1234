package l1j.server.server.model.world.instance.shared;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.shared.listener.DamageListener;
import l1j.server.server.templates.CNPCClassConst;

@SuppressWarnings("serial")
public class CBattleTower extends CControlTower {
    protected static final int[] CRACK_STATUS = {
        ActionCodes.ACTION_TowerCrack1, ActionCodes.ACTION_TowerCrack2, ActionCodes.ACTION_TowerCrack3
    };

    // The usual single listener owns the match. Never keep it on a retired tower.
    private volatile List<DamageListener<CBattleTower>> _damage_listeners = List.of();

    public CBattleTower(CNPCClassConst template) {
        super(template);
    }

    public synchronized void add_damage_listeners(DamageListener<CBattleTower> listener) {
        if (isDestroyed() || isDead()) return;
        if (_damage_listeners.isEmpty()) {
            _damage_listeners = List.of(listener);
        } else {
            var next = new ArrayList<>(_damage_listeners);
            next.add(listener);
            _damage_listeners = List.copyOf(next);
        }
    }

    @Override
    public void deleteMe() {
        try {
            super.deleteMe();
        } finally {
            synchronized (this) {
                _damage_listeners = List.of();
            }
        }
    }

    protected void do_crack_status(int status) {
        int act = CRACK_STATUS[status - 1];
        SC_DoActionGFX.broadcast(this, act);
        setStatus(act);
        _crackStatus = status;
    }

    protected void do_death(User pc) {
        _crackStatus = 0;
        set_death(pc);
    }

    protected void set_death(User pc) {
        final List<DamageListener<CBattleTower>> listeners;
        synchronized (this) {
            if (isDead() || isDestroyed()) return;
            listeners = _damage_listeners;
            _damage_listeners = List.of();
            setDead(true);
            setStatus(ActionCodes.ACTION_TowerDie);
        }
        // The notification can end the match and remove this tower synchronously.
        SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_TowerDie);
        for (var listener : listeners) listener.on_daed(pc, this);
    }

    @Override
    public void receiveDamage(CCreature attacker, int damage) {
        if (!(attacker instanceof User pc) || !pc.instanceOf(CObjectType.PC) || isDestroyed() || isDead()) return;
        final var listeners = _damage_listeners;
        for (var listener : listeners) {
            if (!listener.is_filter(attacker, this, damage)) return;
        }

        int currentHp = getCurrentHp();
        if (isDestroyed() || isDead()) return;
        if (currentHp <= 0) {
            do_death(pc);
            return;
        }
        int newHp = currentHp - damage;
        setCurrentHp(newHp);
        if (newHp <= 0) {
            if (!isDead()) do_death(pc);
            return;
        }
        int p = (int) (((double) newHp / (double) getMaxHp()) * 100D);
        int crack = p <= 25 ? 3 : p <= 50 ? 2 : p <= 75 ? 1 : 0;
        if (crack != 0 && _crackStatus != crack) do_crack_status(crack);
        if (isDestroyed() || isDead()) return;
        for (var listener : listeners) listener.on_damage(attacker, this, damage);
    }
}
