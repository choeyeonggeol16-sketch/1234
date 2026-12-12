package l1j.server.server.datatables;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CFriends;
import l1j.server.server.model.CFriends.FriendSnapshot;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;

/** Lazy, session-owned friend cache. SQL runs only in the existing owner FIFO. */
public class CFriendsDb {
    private static final Logger _log = Logger.getLogger(CFriendsDb.class.getName());
    private static class Holder { static final CFriendsDb INSTANCE = new CFriendsDb(); }
    private final TIntObjectMap<CFriends> _buddys = new TIntObjectHashMap<>(16);

    public static CFriendsDb getInstance() { return Holder.INSTANCE; }
    private CFriendsDb() {}

    /** Called under the cache monitor, never executes SQL. */
    private CFriends acquire(L1PcInstance pc) {
        if (pc == null || pc.isLogoutStarted()) return null;
        final int id = pc.getId();
        final long epoch = pc.getCacheDSessionEpoch();
        if (id <= 0 || epoch == 0L) return null;
        CFriends buddy = _buddys.get(id);
        if (buddy != null && buddy.GetSessionEpoch() != epoch) {
            // CacheD epochs are process-wide increasing session identities.
            // A late older session must not replace the new session's cache.
            if (buddy.GetSessionEpoch() != 0L
                    && Long.compareUnsigned(buddy.GetSessionEpoch(), epoch) > 0) return null;
            // Accepted work drains in the same owner FIFO even across logout.
            // Retain its cache until completion, so a reconnect cannot race it.
            if (!buddy.HasPendingMutation()) buddy = null;
        }
        if (buddy == null) {
            buddy = new CFriends(id);
            _buddys.put(id, buddy);
        }
        buddy.SetSessionEpoch(epoch);
        return buddy;
    }

    /** Only the exact logged-out session retires its cache. Pending work owns it until done. */
    public synchronized void ReleaseFriends(int charId, long epoch) {
        if (epoch == 0L) return;
        CFriends buddy = _buddys.get(charId);
        if (buddy == null || buddy.GetSessionEpoch() != epoch) return;
        buddy.SetSessionEpoch(0L);
        if (!buddy.HasPendingMutation()) _buddys.remove(charId);
    }

    /** Runs in CacheD's character FIFO. Failed/partial loads never become visible. */
    private boolean LoadFriends(CFriends buddy) {
        if (buddy.IsLoaded()) {
            buddy.RefreshFriendNames();
            return true;
        }
        // Resolve by ID before de-duplicating names. A reused old name can
        // legitimately belong to a different character in this same list.
        final String sql = "SELECT b.buddy_id, b.buddy_name, c.char_name FROM character_buddys b "
                + "JOIN characters c ON c.objid=b.buddy_id WHERE b.char_id=?";
        buddy.ClearFriends();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement pstm = con.prepareStatement(sql)) {
            pstm.setInt(1, buddy.GetCharId());
            boolean stale = false;
            try (ResultSet rs = pstm.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("char_name");
                    stale |= !name.equals(rs.getString("buddy_name"));
                    buddy.AddFriend(rs.getInt("buddy_id"), name);
                }
            }
            if (stale) {
                // Heal legacy data once, always from current DB identities
                // rather than replaying a name captured before a later rename.
                try (var repair = con.prepareStatement(
                        "UPDATE character_buddys b JOIN characters c ON c.objid=b.buddy_id "
                        + "SET b.buddy_name=c.char_name WHERE b.char_id=? AND BINARY b.buddy_name<>BINARY c.char_name")) {
                    repair.setInt(1, buddy.GetCharId());
                    repair.executeUpdate();
                }
            }
            buddy.RefreshFriendNames();
        } catch (SQLException | RuntimeException e) {
            buddy.ClearFriends();
            _log.log(Level.WARNING, "CFriendsDb load failed: " + buddy.GetCharId(), e);
            return false;
        }
        buddy.SetLoaded(true);
        return true;
    }

    /** A failed write may have committed before its JDBC response was lost.
     * Force the next ordered operation to reload authoritative rows instead
     * of publishing a guessed result or replaying a possibly committed write. */
    private static void invalidate(CFriends buddy) {
        buddy.SetLoaded(false);
        buddy.ClearFriends();
    }

    public static final int SUCCESS = 0, DUPLICATE = 1, FAILED = 2;

    public void EstablishFriendship(L1PcInstance pc, int objId, String name, IntConsumer completion) {
        if (pc == null || objId <= 0 || pc.getId() == objId || name == null || name.isEmpty()) {
            complete(completion, FAILED);
            return;
        }
        synchronized (this) {
            final CFriends buddy = acquire(pc);
            if (buddy != null && enqueue(buddy, objId, () -> complete(completion, establish(buddy, objId, name)))) return;
        }
        complete(completion, FAILED);
    }

    private int establish(CFriends buddy, int objId, String name) {
        if (!LoadFriends(buddy)) return FAILED;
        // The target's existing CacheD lane also orders rename and deletion.
        // Reject a stale selection instead of following a recycled name.
        if (buddy.HasFriend(objId)) return DUPLICATE;
        final var current = CUserDb.getInstance().GetCharNameById(objId);
        if (current == null || !current.getName().equals(name)) return FAILED;
        if (buddy.HasFriend(name)) return DUPLICATE;
        final String sql = "INSERT INTO character_buddys(char_id,buddy_id,buddy_name) "
                + "SELECT ?,objid,char_name FROM characters WHERE objid=? "
                + "AND BINARY CONVERT(char_name USING utf8mb4)=BINARY CONVERT(? USING utf8mb4)";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement pstm = con.prepareStatement(sql)) {
            pstm.setInt(1, buddy.GetCharId());
            pstm.setInt(2, objId);
            pstm.setString(3, name);
            if (pstm.executeUpdate() != 1) return FAILED;
        } catch (SQLException | RuntimeException e) {
            invalidate(buddy);
            _log.log(Level.WARNING, "CFriendsDb EstablishFriendship error", e);
            return FAILED;
        }
        try {
            if (!buddy.AddFriend(objId, name)) throw new IllegalStateException("Committed friend not added");
        } catch (RuntimeException e) {
            invalidate(buddy);
            _log.log(Level.WARNING, "CFriendsDb friend cache publication failed", e);
            return FAILED;
        }
        return SUCCESS;
    }

    public void BreakFriendship(L1PcInstance pc, String buddyName, IntConsumer completion) {
        if (pc == null || buddyName == null || buddyName.isEmpty()) {
            complete(completion, FAILED);
            return;
        }
        synchronized (this) {
            final CFriends buddy = acquire(pc);
            if (buddy != null && enqueue(buddy, () -> complete(completion, remove(buddy, buddyName)))) return;
        }
        complete(completion, FAILED);
    }

    private int remove(CFriends buddy, String buddyName) {
        if (!LoadFriends(buddy)) return FAILED;
        int id = buddy.GetFriendDbId(buddyName);
        if (id == 0) return SUCCESS;
        final String sql = "DELETE FROM character_buddys WHERE char_id = ? AND buddy_id = ?";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement pstm = con.prepareStatement(sql)) {
            pstm.setInt(1, buddy.GetCharId());
            pstm.setInt(2, id);
            pstm.executeUpdate();
        } catch (SQLException | RuntimeException e) {
            invalidate(buddy);
            _log.log(Level.WARNING, "CFriendsDb BreakFriendship error", e);
            return FAILED;
        }
        buddy.RemoveFriend(id);
        return SUCCESS;
    }

    /** Called under this monitor so admission and retirement cannot race.
     * CacheD workers execute outside their queue lock; no JDBC or callbacks
     * execute on the submitting thread under the friend-cache monitor. */
    private boolean enqueue(CFriends buddy, Runnable task) {
        return enqueue(buddy, 0, task);
    }

    private boolean enqueue(CFriends buddy, int targetId, Runnable task) {
        buddy.BeginMutation();
        boolean admitted = false;
        try {
            CacheD.getInstance().submitDbJobOrdered(buddy.GetCharId(), targetId, () -> {
                try { task.run(); }
                finally { finish(buddy); }
            });
            admitted = true;
            return true;
        } catch (RuntimeException e) {
            _log.log(Level.WARNING, "Friend operation admission rejected", e);
            return false;
        } finally {
            if (!admitted) finish(buddy);
        }
    }

    private synchronized void finish(CFriends buddy) {
        buddy.EndMutation();
        if (!buddy.HasPendingMutation()
                && (buddy.GetSessionEpoch() == 0L || !buddy.IsLoaded())
                && _buddys.get(buddy.GetCharId()) == buddy) {
            _buddys.remove(buddy.GetCharId());
        }
    }

    /** Take a stable snapshot. Warm queries do not enqueue a DB job; cold or
     * pending queries enter the same owner FIFO as add/delete operations. */
    public void MakeFriendList(L1PcInstance pc, Consumer<FriendSnapshot> response, Runnable failed) {
        FriendSnapshot snapshot = null;
        synchronized (this) {
            final CFriends buddy = acquire(pc);
            if (buddy != null) {
                if (buddy.IsLoaded() && !buddy.HasPendingMutation()) {
                    buddy.RefreshFriendNames();
                    snapshot = buddy.Snapshot();
                } else if (enqueue(buddy, () -> {
                    if (LoadFriends(buddy)) response.accept(buddy.Snapshot());
                    else failed.run();
                })) return;
            }
        }
        if (snapshot == null) failed.run();
        else response.accept(snapshot);
    }

    private static void complete(IntConsumer callback, int result) {
        if (callback != null) callback.accept(result);
    }
}
