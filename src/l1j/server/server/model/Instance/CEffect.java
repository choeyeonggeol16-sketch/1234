// 지속 효과의 피해를 주기적으로 적용하고 종료 시 효과를 제거한다.
package l1j.server.server.model.Instance;

import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.templates.CNPCClassConst;

public class CEffect extends CNPC {

    private static final long serialVersionUID = 1L;
    private static final long FW_DAMAGE_INTERVAL = 1000L;
    private static final int TIMER_FIRE_WALL = 81157;
    private static final int TIMER_FIRE_WALL_GENERATION = 1;

    public CEffect(CNPCClassConst template) {
        super(template);
    }

    public void startDamageTimer() {
        if (!_destroyed && getNpcId() == 81157) {
            CIOThreadCallback.getInstance().scheduleNpcTimer(
                    this, TIMER_FIRE_WALL, TIMER_FIRE_WALL_GENERATION, 1L);
        }
    }

    @Override
    public void TimerExpired(int timerId, int generation) {
        if (timerId != TIMER_FIRE_WALL) {
            super.TimerExpired(timerId, generation);
            return;
        }
        if (generation != TIMER_FIRE_WALL_GENERATION || _destroyed) {
            return;
        }

        try {
            applyFireWallDamage();
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (!_destroyed) {
                CIOThreadCallback.getInstance().scheduleNpcTimer(
                        this, TIMER_FIRE_WALL, TIMER_FIRE_WALL_GENERATION,
                        FW_DAMAGE_INTERVAL);
            }
        }
    }

    private void applyFireWallDamage() {
        final var grid = CWorld.getInstance().getClusterGrid();
        final var nearby = grid.borrowNearby(this, 0);
        try {
            for (int index = 0; index < nearby.size(); index++) {
                final CWorldObject obj = nearby.get(index);
                if (_destroyed) {
                    return;
                }
                if (obj == null
                        || obj.getMapId() != getMapId()
                        || obj.getX() != getX()
                        || obj.getY() != getY()) {
                    continue;
                }

                if (obj instanceof User) {
                    User pc = (User) obj;
                    if (pc.isDead()) {
                        continue;
                    }

                    if (pc.getZoneType() == 1) {
                        int castleId = CCastleLocation.getCastleIdByArea(pc);
                        if (castleId <= 0 || !CCastleSiegeManager.getInstance().isNowWar(castleId)) {
                            continue;
                        }
                    }

                    final int damage = CSkillEffect_i_m_attack.calcFireWallDamage(CSkillDB.getInstance(), pc);
                    if (damage > 0) pc.receiveDamageWithMotion(this, damage, true);

                } else if (obj instanceof CMonster) {
                    CMonster mob = (CMonster) obj;
                    if (mob.isDead() || mob.getHiddenStatus() != HIDDEN_STATUS_NONE) {
                        continue;
                    }

                    final int damage = CSkillEffect_i_m_attack.calcFireWallDamage(CSkillDB.getInstance(), mob);
                    if (damage > 0) mob.receiveDamageWithMotion(this, damage);
                }
            }
        } finally {
            grid.releaseNearby(nearby);
        }
    }

    @Override
    public void onAction(User pc) {
    }

    @Override
    public void deleteMe() {
        if (!BeginDirectDelete()) return;
        try {
            final var inventory = getInventoryIfPresent();
            if (inventory != null) inventory.clearItems();
            allTargetClear();
            CWorld.getInstance().removeVisibleObject(this);
            CWorld.getInstance().removeObject(this);
            try (var shared = new CAsyncSendConstBuffer(
                    SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                try (var neighbors = CWorld.getInstance().GetNeighborUsers(this, -1)) {
                    for (int index = 0; index < neighbors.size(); index++) {
                        final User pc = neighbors.get(index);
                        if (pc == null) continue;
                        pc.removeKnownObject(this);
                        final var client = pc.getNetConnection();
                        if (client != null && client.isConnected() && client.isClientConnected()) {
                            shared.send(client, pc.getId());
                        }
                    }
                }
            }
        } finally {
            _master = null;
            removeAllKnownObjects();
        }
    }
}
