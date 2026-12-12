package l1j.server.server.model;

import java.util.Arrays;
import java.util.HashMap;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.CUserDb;

/** One character's committed friend relationships. Small, lazy parallel arrays. */
public class CFriends {
    private final int _charId;
    private int[] ids;
    private String[] names;
    private int count;
    private long nameRevision = -1;

    // Cache lifecycle fields: epoch and pending are guarded by CFriendsDb's
    // monitor. Only its ordered DB job publishes/invalidate the loaded state.
    private long sessionEpoch;
    private int pending;
    private volatile boolean loaded;

    public CFriends(int charId) { _charId = charId; }
    public int GetCharId() { return _charId; }

    private int IndexOf(int id) {
        for (int i = 0; i < count; i++) if (ids[i] == id) return i;
        return -1;
    }

    // Only refresh on a published identity change. No SQL or global friend-list
    // scan on rename. A concurrent change leaves a newer revision for next use.
    public synchronized void RefreshFriendNames() {
        final CUserDb users = CUserDb.getInstance();
        final long revision = users.GetNameRevision();
        if (nameRevision == revision) return;
        for (int i = 0; i < count; i++) {
            final var current = users.GetCharNameById(ids[i]);
            if (current != null && !current.getName().equals(names[i]))
                ChangeFriendName(ids[i], current.getName());
        }
        nameRevision = revision;
    }

    private void ChangeFriendName(int characterId, String name) {
        int i = IndexOf(characterId);
        if (i >= 0) names[i] = name;
    }

    private int IndexOf(String name) {
        if (name != null) {
            for (int i = 0; i < count; i++) {
                if (String.CASE_INSENSITIVE_ORDER.compare(names[i], name) == 0) return i;
            }
        }
        return -1;
    }

    public synchronized boolean AddFriend(int objId, String name) {
        if (objId <= 0 || objId == _charId || name == null
                || IndexOf(objId) >= 0 || IndexOf(name) >= 0) return false;
        if (ids == null) {
            int[] newIds = new int[4];
            String[] newNames = new String[4];
            ids = newIds;
            names = newNames;
        } else if (count == ids.length) {
            int capacity = Math.addExact(count, Math.max(1, count >>> 1));
            int[] newIds = Arrays.copyOf(ids, capacity);
            String[] newNames = Arrays.copyOf(names, capacity);
            ids = newIds;
            names = newNames;
        }
        ids[count] = objId;
        names[count++] = name;
        return true;
    }

    public synchronized boolean RemoveFriend(int objId) {
        int i = IndexOf(objId);
        if (i < 0) return false;
        int remaining = --count - i;
        if (remaining > 0) {
            System.arraycopy(ids, i + 1, ids, i, remaining);
            System.arraycopy(names, i + 1, names, i, remaining);
        }
        ids[count] = 0;
        names[count] = null;
        if (count == 0) ClearFriends();
        return true;
    }

    public synchronized boolean RemoveFriend(String name) {
        return RemoveFriend(GetFriendDbId(name));
    }

    public synchronized int GetFriendDbId(String name) {
        int i = IndexOf(name);
        return i < 0 ? 0 : ids[i];
    }

    public synchronized boolean HasFriend(int objId) { return IndexOf(objId) >= 0; }
    public synchronized boolean HasFriend(String name) { return IndexOf(name) >= 0; }
    public synchronized int GetFriendCount() { return count; }

    /** Cold compatibility accessor; the live cache uses no boxed map entries. */
    public synchronized HashMap<Integer, String> GetFriendMap() {
        HashMap<Integer, String> result = new HashMap<>();
        for (int i = 0; i < count; i++) result.put(ids[i], names[i]);
        return result;
    }

    public synchronized String GetLastFriendName() {
        return count == 0 ? "" : names[count - 1];
    }

    public synchronized void ClearFriends() {
        ids = null;
        names = null;
        count = 0;
        nameRevision = -1;
    }

    public record FriendSnapshot(int[] ids, String[] names) {
        public boolean HasFriend(String name) {
            if (name != null) {
                for (String stored : names) {
                    if (String.CASE_INSENSITIVE_ORDER.compare(stored, name) == 0) return true;
                }
            }
            return false;
        }
    }
    private static final FriendSnapshot EMPTY = new FriendSnapshot(new int[0], new String[0]);

    public synchronized FriendSnapshot Snapshot() {
        if (count == 0) return EMPTY;
        return new FriendSnapshot(Arrays.copyOf(ids, count), Arrays.copyOf(names, count));
    }

    /** Resolve by object ID, then confirm membership in the existing online index. */
    public static L1PcInstance FindOnlineFriend(int id) {
        CWorld world = CWorld.getInstance();
        if (world.findObject(id) instanceof L1PcInstance pc && world.getPlayer(pc.getName()) == pc)
            return pc;
        return null;
    }

    public String MakeOnlineFriendList() {
        FriendSnapshot friends = Snapshot();
        if (friends.ids().length == 0) return "";
        StringBuilder result = new StringBuilder();
        for (int id : friends.ids()) {
            L1PcInstance pc = FindOnlineFriend(id);
            if (pc != null) result.append(pc.getName()).append(' ');
        }
        return result.toString();
    }

    // Admission, session ownership and retirement use the CFriendsDb monitor.
    public long GetSessionEpoch() { return sessionEpoch; }
    public void SetSessionEpoch(long epoch) { sessionEpoch = epoch; }
    public void BeginMutation() { ++pending; }
    public void EndMutation() { --pending; }
    public boolean HasPendingMutation() { return pending != 0; }
    public boolean IsLoaded() { return loaded; }
    public void SetLoaded(boolean value) { loaded = value; }
}
