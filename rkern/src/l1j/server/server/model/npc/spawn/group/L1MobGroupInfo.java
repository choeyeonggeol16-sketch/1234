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
import java.util.Arrays;

import l1j.server.server.model.Instance.L1NpcInstance;

// Referenced classes of package l1j.server.server.model:
// L1MobGroupInfo

public class L1MobGroupInfo {

	private static final L1NpcInstance[] EMPTY_MEMBERS = new L1NpcInstance[0];
	private volatile L1NpcInstance[] _members = EMPTY_MEMBERS;

	/** Read-only snapshot; never change its elements. Membership updates replace the array. */
	public L1NpcInstance[] getMembersSnapshot() {
		return _members;
	}

	// The NPC owner observes leader changes from respawn/delete threads.
	private volatile L1NpcInstance _leader;
	private int _nextFormationIndex;

	public L1MobGroupInfo() {
	}

	/** One shared leader publication; no per-member identity rewrite. */
	public synchronized void setLeader(final L1NpcInstance npc) {
		_leader = npc;
	}

	public int getGroupId() {
		final L1NpcInstance leader = _leader;
		return leader == null ? 0 : leader.getId();
	}

	public static void onDelete(final L1NpcInstance npc) {
		final L1MobGroupInfo group = npc.getMobGroupInfo();
		if (group == null) {
			if (npc.isReSpawn()) npc.onDecay(true);
		} else if (group.removeMember(npc) == 0) {
			npc.setMobGroupInfo(null);
			if (npc.isReSpawn()) npc.onDecay(false);
		}
	}

	public static boolean isFollower(final L1NpcInstance npc) {
		final L1MobGroupInfo group = npc.getMobGroupInfo();
		return group != null && group.getActiveLeader() != npc;
	}

	public L1NpcInstance getLeader() {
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
	public L1NpcInstance getActiveLeader() {
		L1NpcInstance leader = _leader;
		if (leader == null || _isRemoveGroup || active(leader)) {
			return leader;
		}
		synchronized (this) {
			leader = _leader;
			if (leader == null || _isRemoveGroup || active(leader)) {
				return leader;
			}
			for (L1NpcInstance candidate : _members) {
				if (candidate != leader && active(candidate)) {
					setLeader(candidate);
					return candidate;
				}
			}
			return leader;
		}
	}

	private static boolean active(final L1NpcInstance npc) {
		return npc != null
				&& !npc.isDead()
				&& !npc.isDestroyed()
				&& npc.getCurrentHp() > 0;
	}

	public boolean isLeader(final L1NpcInstance npc) {
		return npc != null && npc == _leader;
	}

	private CNpcMaker _spawn;

	public synchronized void setSpawn(CNpcMaker spawn) {
		_spawn = spawn;
	}

	public synchronized CNpcMaker getSpawn() {
		return _spawn;
	}

	public synchronized void addMember(final L1NpcInstance npc) {
		if (npc == null) {
			throw new NullPointerException();
		}

		final L1NpcInstance[] members = _members;
		for (L1NpcInstance member : members) {
			if (npc.equals(member)) return;
		}

		if (members.length == 0) {
			setLeader(npc);
			if (npc.isReSpawn()) {
				setSpawn(npc.getSpawn());
			}
		}

		final L1NpcInstance[] next = Arrays.copyOf(members, members.length + 1);
		next[members.length] = npc;
		npc.setFormationIndex(_nextFormationIndex++);
		npc.setMobGroupId(0);
		npc.setMobGroupInfo(this);
		_members = next;
	}

	public synchronized int removeMember(final L1NpcInstance npc) {
		if (npc == null) {
			throw new NullPointerException();
		}

		// A late duplicate delete must not detach a newly rejoined NPC or
		// disturb a different leader's group.
		final L1NpcInstance[] members = _members;
		int index = -1;
		for (int i = 0; i < members.length; i++) {
			if (npc.equals(members[i])) { index = i; break; }
		}
		if (index < 0) return members.length;
		final int count = members.length - 1;
		final L1NpcInstance[] next = count == 0 ? EMPTY_MEMBERS : new L1NpcInstance[count];
		System.arraycopy(members, 0, next, 0, index);
		System.arraycopy(members, index + 1, next, index, count - index);

		npc.setMobGroupInfo(null);
		npc.setMobGroupId(0);

		if (npc != _leader) {
			_members = next;
			return count;
		}

		if (_isRemoveGroup && count != 0) {
			// The original L1 remove-group policy disables minion respawn.
			// Release member IDs and the retained list as well, otherwise a
			// group object can retain removed NPCs until its own GC.
			for (L1NpcInstance minion : next) {
				minion.setMobGroupInfo(null);
				minion.setMobGroupId(0);
				minion.setSpawn(null);
				minion.setRespawn(false);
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
