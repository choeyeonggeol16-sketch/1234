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
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CNPCClassConst;

// Referenced classes of package l1j.server.server.model:
// CMobGroupSpawn

public class CMobGroupSpawn {

	private static final CMobGroupSpawn INSTANCE = new CMobGroupSpawn();

	private CMobGroupSpawn() {
	}

	public static CMobGroupSpawn getInstance() {
		return INSTANCE;
	}

	public void doSpawn(CNPC leader, int groupId,
			boolean isRespawnScreen, boolean isInitSpawn) {
		final CMobGroupInfo group = prepareGroup(leader, groupId);
		if (group == null) return;
		try {
			spawnPreparedGroup(leader, group, isRespawnScreen, isInitSpawn);
		} finally {
			group.finishSpawn();
		}
	}

	/** Attach the leader before it becomes visible to combat or timed deletion. */
	public CMobGroupInfo prepareGroup(CNPC leader, int groupId) {
		final CMobGroup definition = MobGroupTable.getInstance().getTemplate(groupId);
		return definition == null ? null : new CMobGroupInfo(definition, leader);
	}

	public void spawnPreparedGroup(CNPC leader, CMobGroupInfo group,
			boolean isRespawnScreen, boolean isInitSpawn) {
		final CMobGroup mobGroup = group.spawnDefinition();
		for (int slot = 0; slot < CMobGroup.MINION_SLOTS; slot++) {
			final int npcId = mobGroup.getMinionId(slot);
			final int count = mobGroup.getMinionCount(slot);
			if (npcId <= 0 || count <= 0) continue;
			for (int i = 0; i < count; i++) {
				if (!group.canSpawnMember()) return;
				spawn(leader, npcId, group, isRespawnScreen, isInitSpawn);
			}
		}
	}

	private void spawn(final CNPC leader, final int npcId,
			final CMobGroupInfo group, final boolean isRespawnScreen,
			final boolean isInitSpawn) {
		try {
			CNPCClassConst npcTemplate = CObjectDB.GetNPC(npcId);
			if (npcTemplate == null) {
				return;
			}
			final CNPC mob = CObjectDB.CreateNPC(npcTemplate);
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

			if (mob instanceof CMonster) {
				((CMonster) mob).initHideForMinion(leader);
			}

			if (mob instanceof CMonster) {
				if (mob.getMapId() == 666) {
					((CMonster) mob).set_storeDroped(true);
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

			if (mob instanceof CMonster) {
				if (!isInitSpawn && mob.getHiddenStatus() == 0) {
					mob.onNpcAI();
				}
			}
			mob.refreshLight();
			mob.startChat(CNPC.CHAT_TIMING_APPEARANCE);
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private boolean isDoSpawn(CNPC mob, boolean isRespawnScreen) {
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
