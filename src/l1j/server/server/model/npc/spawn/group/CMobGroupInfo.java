/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model.npc.spawn.group;

import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import java.util.Arrays;

import l1j.server.server.model.Instance.CNPC;

// Referenced classes of package l1j.server.server.model:
// CMobGroupInfo

public class CMobGroupInfo {

	private static final CNPC[] EMPTY_MEMBERS = new CNPC[0];
	private volatile CNPC[] _members = EMPTY_MEMBERS;

	/** Read-only snapshot; never change its elements. Membership updates replace the array. */
	public CNPC[] getMembersSnapshot() {
		return _members;
	}

	// The NPC owner observes leader changes from respawn/delete threads.
	private volatile CNPC _leader;
	private int _nextFormationIndex;
	private final CMobGroup _definition;
	private int _spawnSlot;
	private long _spawnEpoch;
	private boolean _building;
	private boolean _closed;
	private boolean _decayDeferred;
	private CNPC _publishingMember;
	private boolean _discardPublishingMember;

	public CMobGroupInfo() {
		_definition = null;
	}

	CMobGroupInfo(CMobGroup definition, CNPC leader) {
		_definition = definition;
		_building = true;
		_isRemoveGroup = definition.isRemoveGroupIfLeaderDie();
		addMember(leader);
	}

	CMobGroup spawnDefinition() {
		return _definition;
	}

	synchronized boolean canSpawnMember() {
		return _building && !_closed && (_spawn == null || !_spawn.isRetired());
	}

	synchronized boolean beginMemberSpawn(CNPC member, boolean respawn) {
		if (!canSpawnMember()) return false;
		member.assignSpawn(_spawn, _spawnSlot, _spawnEpoch);
		member.setRespawn(respawn);
		addMember(member);
		_publishingMember = member;
		_discardPublishingMember = false;
		return true;
	}

	synchronized boolean finishMemberSpawn(CNPC member, boolean registered) {
		final boolean keep = _publishingMember == member && !_discardPublishingMember;
		_publishingMember = null;
		_discardPublishingMember = false;
		if (!registered || !keep) removeMember(member);
		return keep;
	}

	/** Deletion may empty a partially built group before its remaining NPCs enter the world. */
	public void finishSpawn() {
		final CNpcMaker maker;
		final int slot;
		final long epoch;
		synchronized (this) {
			if (!_building) return;
			_building = false;
			if (_members.length != 0) {
				_decayDeferred = false;
				return;
			}
			_closed = true;
			if (!_decayDeferred) return;
			_decayDeferred = false;
			maker = _spawn;
			slot = _spawnSlot;
			epoch = _spawnEpoch;
		}
		if (maker != null && epoch != 0L) maker.executeSpawnTask(slot, epoch, 0);
	}

	/** One shared leader publication; no per-member identity rewrite. */
	public synchronized void setLeader(final CNPC npc) {
		_leader = npc;
	}

	public int getGroupId() {
		final CNPC leader = _leader;
		return leader == null ? 0 : leader.getId();
	}

	public static void onDelete(final CNPC npc) {
		final CMobGroupInfo group = npc.getMobGroupInfo();
		if (group == null) {
			if (npc.isReSpawn()) npc.onDecay(true);
		} else if (group.removeDeletedMember(npc)) {
			npc.onDecay(false);
		}
	}

	private synchronized boolean removeDeletedMember(CNPC npc) {
		final int remaining = removeMemberLocked(npc);
		if (remaining < 0) return false;
		if (_building) {
			_decayDeferred = npc.isReSpawn();
			return false;
		}
		if (remaining != 0) return false;
		_closed = true;
		return npc.isReSpawn();
	}

	public static boolean isFollower(final CNPC npc) {
		final CMobGroupInfo group = npc.getMobGroupInfo();
		return group != null && group.getActiveLeader() != npc;
	}

	public CNPC getLeader() {
		return _leader;
	}

	/**
	 * On an ordinary L1 group, a dead leader is replaced as soon as a
	 * follower needs to move, not minutes later when the corpse is deleted.
	 * Existing remove-group-on-leader-death policy is not overridden.
	 *
	 * Live leader: one volatile read, no monitor or allocation on hot path.
	 * Dead leader: one synchronized O(members) election per transition.
	 */
	public CNPC getActiveLeader() {
		CNPC leader = _leader;
		if (leader == null || _isRemoveGroup || active(leader)) {
			return leader;
		}
		synchronized (this) {
			leader = _leader;
			if (leader == null || _isRemoveGroup || active(leader)) {
				return leader;
			}
			for (CNPC candidate : _members) {
				if (candidate != leader && active(candidate)) {
					setLeader(candidate);
					return candidate;
				}
			}
			return leader;
		}
	}

	private static boolean active(final CNPC npc) {
		return npc != null
				&& !npc.isDead()
				&& !npc.isDestroyed()
				&& npc.getCurrentHp() > 0;
	}

	public boolean isLeader(final CNPC npc) {
		return npc != null && npc == _leader;
	}

	private CNpcMaker _spawn;

	public synchronized void setSpawn(CNpcMaker spawn) {
		_spawn = spawn;
	}

	public synchronized CNpcMaker getSpawn() {
		return _spawn;
	}

	public synchronized void addMember(final CNPC npc) {
		if (npc == null) {
			throw new NullPointerException();
		}

		if (_closed) return;
		final CNPC[] members = _members;
		for (CNPC member : members) {
			if (npc == member) return;
		}

		if (members.length == 0) {
			setLeader(npc);
			if ((_nextFormationIndex == 0 || !_building) && npc.isReSpawn()) {
				_spawn = npc.getSpawn();
				_spawnSlot = npc.getSpawnNumber();
				_spawnEpoch = npc.getSpawnEpoch();
			}
		}

		final CNPC[] next = Arrays.copyOf(members, members.length + 1);
		next[members.length] = npc;
		npc.setFormationIndex(_nextFormationIndex++);
		npc.setMobGroupId(0);
		npc.setMobGroupInfo(this);
		_members = next;
	}

	public synchronized int removeMember(final CNPC npc) {
		if (npc == null) {
			throw new NullPointerException();
		}
		final int remaining = removeMemberLocked(npc);
		return remaining >= 0 ? remaining : _members.length;
	}

	private int removeMemberLocked(CNPC npc) {
		// A late duplicate delete must not detach a newly rejoined NPC or
		// disturb a different leader's group.
		final CNPC[] members = _members;
		int index = -1;
		for (int i = 0; i < members.length; i++) {
			if (npc == members[i]) { index = i; break; }
		}
		if (index < 0) return -1;
		final int count = members.length - 1;
		final CNPC[] next = count == 0 ? EMPTY_MEMBERS : new CNPC[count];
		System.arraycopy(members, 0, next, 0, index);
		System.arraycopy(members, index + 1, next, index, count - index);

		npc.setMobGroupInfo(null);
		npc.setMobGroupId(0);

		if (npc != _leader) {
			_members = next;
			return count;
		}

		if (_isRemoveGroup) {
			_closed = true;
			// A member which has already entered the registry keeps the old
			// detached-minion policy. An unpublished reservation is discarded.
			final CNPC publishing = _publishingMember;
			if (publishing != null && publishing != npc
					&& CWorld.getInstance().findObject(publishing.getId()) != publishing) {
				_discardPublishingMember = true;
			}
			// The original L1 remove-group policy disables minion respawn.
			// Release member IDs and the retained list as well, otherwise a
			// group object can retain removed NPCs until its own GC.
			for (CNPC minion : next) {
				minion.setRespawn(false);
				minion.setMobGroupInfo(null);
				minion.setMobGroupId(0);
			}
			_members = EMPTY_MEMBERS;
			_leader = null;
			return 0;
		}

		_members = next;
		setLeader(count == 0 ? null : next[0]);
		return count;
	}

	public int getNumOfMembers() {
		return _members.length;
	}


	private volatile boolean _isRemoveGroup;

	public boolean isRemoveGroup() {	return _isRemoveGroup;	}

	public void setRemoveGroup(boolean flag) {	_isRemoveGroup = flag;	}
}
