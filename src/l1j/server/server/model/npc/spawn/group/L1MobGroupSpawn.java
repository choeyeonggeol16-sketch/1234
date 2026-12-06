/*
 * This program is free software; you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation; either version 2, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more
 * details.
 * 
 * You should have received a copy of the GNU General Public License along with
 * this program; if not, write to the Free Software Foundation, Inc., 59 Temple
 * Place - Suite 330, Boston, MA 02111-1307, USA.
 * 
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model.npc.spawn.group;

import l1j.server.server.model.CWorld;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Npc;

// Referenced classes of package l1j.server.server.model:
// L1MobGroupSpawn

public class L1MobGroupSpawn {

	private static final L1MobGroupSpawn INSTANCE = new L1MobGroupSpawn();

	private L1MobGroupSpawn() {
	}

	public static L1MobGroupSpawn getInstance() {
		return INSTANCE;
	}

	public void doSpawn(L1NpcInstance leader, int groupId,
			boolean isRespawnScreen, boolean isInitSpawn) {
		final L1MobGroupInfo group = prepareGroup(leader, groupId);
		if (group == null) return;
		try {
			spawnPreparedGroup(leader, group, isRespawnScreen, isInitSpawn);
		} finally {
			group.finishSpawn();
		}
	}

	/** Attach the leader before it becomes visible to combat or timed deletion. */
	public L1MobGroupInfo prepareGroup(L1NpcInstance leader, int groupId) {
		final L1MobGroup definition = MobGroupTable.getInstance().getTemplate(groupId);
		return definition == null ? null : new L1MobGroupInfo(definition, leader);
	}

	public void spawnPreparedGroup(L1NpcInstance leader, L1MobGroupInfo group,
			boolean isRespawnScreen, boolean isInitSpawn) {
		final L1MobGroup mobGroup = group.spawnDefinition();
		for (int slot = 0; slot < L1MobGroup.MINION_SLOTS; slot++) {
			final int npcId = mobGroup.getMinionId(slot);
			final int count = mobGroup.getMinionCount(slot);
			if (npcId <= 0 || count <= 0) continue;
			for (int i = 0; i < count; i++) {
				if (!group.canSpawnMember()) return;
				spawn(leader, npcId, group, isRespawnScreen, isInitSpawn);
			}
		}
	}

	private void spawn(final L1NpcInstance leader, final int npcId,
			final L1MobGroupInfo group, final boolean isRespawnScreen,
			final boolean isInitSpawn) {
		try {
			L1Npc l1npc = CObjectDB.GetNPC(npcId);
			if (l1npc == null) {
				return;
			}
			final L1NpcInstance mob = CObjectDB.CreateNPC(l1npc);
			if (mob == null) return;
			mob.setId(IdFactory.getInstance().nextId());
			mob.setHeading(leader.getHeading());
			mob.setMap(leader.getMapId());
			mob.setMovementDistance(leader.getMovementDistance());
			mob.setRest(leader.isRest());

			mob.setX(leader.getX() + GameRandom.nextInt(5) - 2);
			mob.setY(leader.getY() + GameRandom.nextInt(5) - 2);
			if (!isDoSpawn(mob, isRespawnScreen)) {
				mob.setX(leader.getX());
				mob.setY(leader.getY());
			}
			mob.setHomeX(mob.getX());
			mob.setHomeY(mob.getY());

			if (mob instanceof L1MonsterInstance) {
				((L1MonsterInstance) mob).initHideForMinion(leader);
			}

			if (mob instanceof L1MonsterInstance) {
				if (mob.getMapId() == 666) {
					((L1MonsterInstance) mob).set_storeDroped(true);
				}
			}

			// Publish membership before perception and the first AI tick.
			if (!group.beginMemberSpawn(mob, leader.isReSpawn())) return;
			final CWorld world = CWorld.getInstance();
			boolean registered = false;
			boolean kept;
			try {
				registered = world.storeAndEnterWorldIfAbsent(mob);
				if (!registered && group.canSpawnMember()) {
					mob.setId(IdFactory.getInstance().nextId());
					registered = world.storeAndEnterWorldIfAbsent(mob);
				}
			} finally {
				final boolean current = world.findObject(mob.getId()) == mob;
				kept = group.finishMemberSpawn(mob, registered || current);
				if (!kept && current) mob.deleteMe();
			}
			if (!registered || !kept || mob.isDestroyed()) return;
			final var maker = mob.getSpawn();
			if (maker != null && maker.isRetired()) {
				mob.retireSpawnActor();
				return;
			}

			if (mob instanceof L1MonsterInstance) {
				if (!isInitSpawn && mob.getHiddenStatus() == 0) {
					mob.onNpcAI();
				}
			}
			mob.refreshLight();
			mob.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE);
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private boolean isDoSpawn(L1NpcInstance mob, boolean isRespawnScreen) {
		final var map = mob.getMap();
		final int x = mob.getX();
		final int y = mob.getY();
		if (map.isInMap(x, y) && map.isPassable(x, y)) {
			if (isRespawnScreen) {
				return true;
			}
			if (CWorld.getInstance().getVisiblePlayer(mob).size() == 0) {
				return true;
			}
		}
		return false;
	}

}
