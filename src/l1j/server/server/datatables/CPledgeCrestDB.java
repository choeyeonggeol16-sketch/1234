package l1j.server.server.datatables;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.sc.packet.SC_ReturnedStat;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

/** Pledge crest bytes and IDs are independent of world object allocation.
 * All file/SQL mutations run on startup, GM reload, or existing CacheD workers.
 * CACHE_LOCK protects only short in-memory publication/retirement; packet
 * readers never take either lock. The class monitor serializes durable writes
 * with ClanTable reload. No new worker, queue, or DB table is needed.
 */
public final class CPledgeCrestDB {
    private static final Logger LOG = Logger.getLogger(CPledgeCrestDB.class.getName());
    public static final int EMBLEM_SIZE = 384;
    private static final int MAX_WIRE_BYTES = 65535 - 9;
    // IdFactory's persistent object range starts at 0x10000000. Legacy crest
    // IDs in that range remain readable, but no new crest consumes that range.
    private static final int MAX_CREST_ID = 0x0fffffff;
    private static final int RETIRED_LIMIT = 256;
    private static final long CHANGE_INTERVAL_NS = 5_000_000_000L;
    private static final long NOTICE_RETRY_MS = 250L;
    private static final Path DIR = Path.of("emblem");
    // Keep new managed files separate from the administrator's preexisting
    // numeric emblem files. The binary file format and packet stay unchanged.
    private static final Path MANAGED_DIR = DIR.resolve("rkern-managed");
    private static final Path SEQUENCE = MANAGED_DIR.resolve(".rkern-crest-sequence");
    // Independent marker survives loss of the managed directory itself.
    private static final Path INITIALIZED = DIR.resolve(".rkern-crest-initialized");
    private static final String MAGIC = "RKERN_CREST_V1";
    private static final Object CACHE_LOCK = new Object();
    private static volatile ConcurrentHashMap<Integer, Crest> cache = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> activeByClan = new HashMap<>();
    private static final Map<Integer, Integer> activeRefs = new HashMap<>();
    private static final LinkedHashMap<Integer, Boolean> retired = new LinkedHashMap<>();
    private static final Set<Integer> pending = ConcurrentHashMap.newKeySet();
    private static final Set<Integer> uncertain = ConcurrentHashMap.newKeySet();
    private static volatile int tutorialId;
    private static volatile boolean writable;
    // Class monitor only. firstManaged distinguishes existing legacy files
    // from this allocator's files; older legacy files are never auto-deleted.
    private static boolean loaded, sequencePersisted;
    private static int firstManaged, lastId, durableLastId;

    private CPledgeCrestDB() {}

    public static final class Crest {
        private final byte[] bytes;
        private Crest(byte[] bytes) { this.bytes = bytes; }
        public int size() { return bytes.length; }
        public void writeTo(Assemble buffer) { buffer.writeByte(bytes); }
    }

    public static Crest Get(int id) { return id > 0 ? cache.get(id) : null; }
    public static int GetVisibleId(int id) { return Get(id) == null ? 0 : id; }
    public static int GetTutorialId() { return tutorialId; }

    /** Called with a completely loaded clan table, before world publication.
     * The caller serializes reload with UploadOnWorker using this class monitor.
     */
    public static synchronized void LoadClans(Collection<L1Clan> clans) {
        final ConcurrentHashMap<Integer, Crest> next = new ConcurrentHashMap<>();
        final HashMap<Integer, Integer> owners = new HashMap<>();
        final HashMap<Integer, Integer> refs = new HashMap<>();
        final int tutorial = ClanTable.CLAN_TUTORIAL_EMB;
        int highest = inNewRange(tutorial) ? tutorial : 0;
        if (tutorial > 0) loadOne(next, tutorial);
        for (L1Clan clan : clans) {
            final int id = clan.getStoredEmblemId();
            if (id <= 0) continue;
            owners.put(clan.getClanId(), id);
            refs.merge(id, 1, Integer::sum);
            if (inNewRange(id)) highest = Math.max(highest, id);
            loadOne(next, id);
        }
        boolean cleanup = !loaded;
        try {
            Files.createDirectories(DIR);
            // Include *all* old numeric files in the low range, even inactive
            // files. This prevents collisions with pre-migration client IDs.
            highest = Math.max(highest, highestFileId(DIR));
            if (Files.notExists(MANAGED_DIR, LinkOption.NOFOLLOW_LINKS)) {
                // Only a genuinely new installation may initialize a sequence.
                // An existing empty directory is NOT evidence that no IDs were issued.
                if (loaded || sequencePersisted || !Files.notExists(INITIALIZED, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Managed crest directory disappeared; restore the original sequence");
                ensureInitializedMarker();
                Files.createDirectory(MANAGED_DIR);
                firstManaged = highest + 1;
                lastId = highest;
                persistSequence(lastId);
            } else {
                if (!Files.isDirectory(MANAGED_DIR, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Invalid managed crest directory");
                loadSequence(highest);
                if (highestFileId(MANAGED_DIR) > durableLastId)
                    throw new IOException("Managed crest ID exceeds persisted sequence; restore the original sequence");
                ensureInitializedMarker();
            }
            writable = true;
        } catch (IOException | RuntimeException failure) {
            writable = false;
            LOG.log(Level.SEVERE, "Pledge crest allocator unavailable; existing crests remain readable", failure);
        }
        synchronized (CACHE_LOCK) {
            // Keep the bounded old-ID history across GM reload. Previously
            // active IDs which vanished from the DB are now retired as well.
            // Active IDs are reloaded from disk, not silently replaced with
            // historical bytes if their file is missing or invalid.
            final int nextTutorial = next.containsKey(tutorial) ? tutorial : 0;
            preserveRetiredOnReload(next, refs, tutorial);
            activeByClan.clear();
            activeByClan.putAll(owners);
            activeRefs.clear();
            activeRefs.putAll(refs);
            cache = next;
            tutorialId = nextTutorial;
            for (L1Clan clan : clans) clan.setEmblemId(clan.getStoredEmblemId());
            uncertain.clear();
        }
        loaded = true;
        // Only after a complete startup DB load, before runtime services start.
        // Never delete pre-migration files or any currently referenced ID.
        if (cleanup && writable && sequencePersisted) cleanupStartupOrphans(refs, tutorial);
    }

    // CACHE_LOCK held. Carry only immutable bytes, never clan/player objects.
    private static void preserveRetiredOnReload(Map<Integer, Crest> next,
            Map<Integer, Integer> refs, int tutorial) {
        final Map<Integer, Crest> previous = cache;
        retired.keySet().removeIf(id -> id == tutorial || refs.containsKey(id) || !previous.containsKey(id));
        for (int id : activeRefs.keySet()) {
            if (id != tutorial && !refs.containsKey(id) && previous.containsKey(id))
                retired.putIfAbsent(id, Boolean.TRUE);
        }
        if (tutorialId > 0 && tutorialId != tutorial && !refs.containsKey(tutorialId)
                && previous.containsKey(tutorialId)) retired.putIfAbsent(tutorialId, Boolean.TRUE);
        while (retired.size() > RETIRED_LIMIT) retired.remove(retired.keySet().iterator().next());
        for (int id : retired.keySet()) next.putIfAbsent(id, previous.get(id));
    }

    private static void loadOne(Map<Integer, Crest> target, int id) {
        if (target.containsKey(id)) return;
        final String filename = Integer.toString(id);
        final Path managedFile = MANAGED_DIR.resolve(filename);
        final Path file = Files.notExists(managedFile, LinkOption.NOFOLLOW_LINKS)
                ? DIR.resolve(filename) : managedFile;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
        try (InputStream input = Files.newInputStream(file)) {
            // Bound legacy file reads as well as the client packet length.
            final byte[] bytes = input.readNBytes(MAX_WIRE_BYTES + 1);
            if (bytes.length > 0 && bytes.length <= MAX_WIRE_BYTES) target.put(id, new Crest(bytes));
            else LOG.warning("Invalid pledge crest length: " + id);
        } catch (IOException failure) {
            LOG.log(Level.WARNING, "Pledge crest load failed: " + id, failure);
        }
    }

    private static boolean inNewRange(int id) { return id > 0 && id <= MAX_CREST_ID; }

    private static int numericId(Path file) {
        final String name = file.getFileName().toString();
        try {
            final int id = Integer.parseInt(name);
            return id > 0 && name.equals(Integer.toString(id)) ? id : 0;
        } catch (NumberFormatException ignored) { return 0; }
    }

    private static int highestFileId(Path dir) throws IOException {
        int max = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                final int id = numericId(file);
                if (inNewRange(id)) max = Math.max(max, id);
            }
        }
        return max;
    }

    private static void loadSequence(int highest) throws IOException {
        if (Files.notExists(SEQUENCE, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Crest sequence missing; restore the original sequence (do not recreate from remaining IDs)");
        if (!Files.isRegularFile(SEQUENCE, LinkOption.NOFOLLOW_LINKS) || Files.size(SEQUENCE) > 128)
            throw new IOException("Invalid crest sequence file");
        final String[] fields = Files.readString(SEQUENCE, StandardCharsets.US_ASCII).trim().split("\\s+");
        if (fields.length != 3 || !MAGIC.equals(fields[0])) throw new IOException("Invalid crest sequence format");
        final int first = Integer.parseInt(fields[1]);
        final int last = Integer.parseInt(fields[2]);
        if (first <= 0 || first > MAX_CREST_ID + 1 || last < first - 1 || last > MAX_CREST_ID
                || (sequencePersisted && (first != firstManaged || last < durableLastId)))
            throw new IOException("Crest sequence out of range or moved backwards");
        firstManaged = first;
        lastId = Math.max(lastId, Math.max(last, highest));
        durableLastId = last;
        sequencePersisted = true;
    }

    /** Advance durably *before* creating or announcing any new ID. No wrap or
     * reuse after deletion, rollback, or process restart. Atomic move is required;
     * an unsupported filesystem fails only crest registration, not game startup.
     */
    private static int reserveId() throws IOException {
        if (!writable || lastId >= MAX_CREST_ID) throw new IOException("Pledge crest ID range unavailable");
        try {
            // Do not recreate a sequence removed during live operation.
            loadSequence(0);
            if (lastId >= MAX_CREST_ID) throw new IOException("Pledge crest ID range exhausted");
            final int id = lastId + 1;
            persistSequence(id);
            return id;
        } catch (IOException | RuntimeException failure) {
            writable = false;
            throw failure;
        }
    }

    private static void ensureInitializedMarker() throws IOException {
        if (Files.notExists(INITIALIZED, LinkOption.NOFOLLOW_LINKS)) {
            try (FileChannel channel = FileChannel.open(INITIALIZED,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                writeAll(channel, (MAGIC + "\n").getBytes(StandardCharsets.US_ASCII));
            }
        } else if (!Files.isRegularFile(INITIALIZED, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid crest initialization marker");
        }
    }

    private static void persistSequence(int id) throws IOException {
        final Path tmp = Files.createTempFile(MANAGED_DIR, ".crest-seq-", ".tmp");
        try {
            final byte[] data = (MAGIC + " " + firstManaged + " " + id + "\n").getBytes(StandardCharsets.US_ASCII);
            try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                writeAll(channel, data);
            }
            Files.move(tmp, SEQUENCE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            sequencePersisted = true;
            durableLastId = id;
            lastId = id;
        } catch (IOException | RuntimeException failure) {
            // An uncertain rename must never be followed by ID reuse.
            writable = false;
            throw failure;
        } finally { deleteQuietly(tmp); }
    }

    private static void writeAll(FileChannel channel, byte[] bytes) throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) channel.write(buffer);
        channel.force(true);
    }

    private static void storeNewFile(int id, byte[] bytes) throws IOException {
        final String filename = Integer.toString(id);
        final Path file = MANAGED_DIR.resolve(filename);
        // Reject unexpected external additions rather than shadow a legacy ID.
        if (!Files.notExists(DIR.resolve(filename), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Legacy crest ID collision: " + id);
        boolean created = false;
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            created = true;
            writeAll(channel, bytes);
        } catch (IOException | RuntimeException failure) {
            if (created) deleteQuietly(file);
            throw failure;
        }
    }

    /** At most one pending registration per pledge. Packet buffers are copied
     * before handoff; no object ID, file access, or JDBC on the packet owner.
     */
    public static boolean QueueUpload(L1Clan clan, int actorId, byte[] bytes) {
        if (clan == null || actorId <= 0 || bytes == null || bytes.length < EMBLEM_SIZE
                || clan.IsDismissed() || isTutorial(clan)) return false;
        final int clanId = clan.getClanId();
        if (clanId <= 0 || uncertain.contains(clanId) || !pending.add(clanId)) return false;
        boolean admitted = false;
        try {
            if (CWorld.getInstance().getClan(clanId) != clan) return false;
            final int currentId = clan.getStoredEmblemId();
            final Crest current = Get(currentId);
            final boolean same = current != null && current.bytes.length == EMBLEM_SIZE
                    && Arrays.equals(current.bytes, 0, EMBLEM_SIZE, bytes, 0, EMBLEM_SIZE);
            if (!same && !writable) return false;
            if (!clan.TryAdmitCrestChange(System.nanoTime(), CHANGE_INTERVAL_NS)) return false;
            if (same) {
                // A previous notification may have been rejected or lost.
                // Reannounce the committed ID without consuming an ID or SQL.
                notifyCommitted(clanId, currentId);
                admitted = true;
                return true;
            }
            final byte[] owned = Arrays.copyOf(bytes, EMBLEM_SIZE);
            CacheD.getInstance().submitDbJobOrdered(clanId, actorId, () -> uploadOnWorker(clan, actorId, owned));
            admitted = true;
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Pledge crest registration not admitted: " + clanId, failure);
            return false;
        } finally { if (!admitted) pending.remove(clanId); }
    }

    private static boolean isTutorial(L1Clan clan) {
        final String name = clan.getClanName();
        return name != null && name.equalsIgnoreCase(Config.신규혈맹이름);
    }

    private static void uploadOnWorker(L1Clan clan, int actorId, byte[] bytes) {
        final int clanId = clan.getClanId();
        boolean handedOff = false;
        try {
            final int id;
            synchronized (CPledgeCrestDB.class) {
                id = storeAndPublish(clan, actorId, bytes);
            }
            if (id == 0) return;
            // The durable ID/bytes are already published. Notification failure
            // must not roll back the crest or allocate a second crest ID.
            notifyCommitted(clanId, id);
            handedOff = true;
        } catch (IOException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Pledge crest registration failed: " + clanId, failure);
        } finally {
            if (!handedOff) pending.remove(clanId);
        }
    }

    /** Owns the pending slot until the initial notice or its one bounded
     * retry resolves. A later same-image request can always reannounce again.
     */
    private static void notifyCommitted(int clanId, int id) {
        final CWorld world = CWorld.getInstance();
        final CIOThreadCallback cio = CIOThreadCallback.getInstance();
        final Runnable action = () -> {
            if (CWorld.getInstance() != world) return;
            // GM reload may replace the clan object without changing the ID.
            final L1Clan live = world.getClan(clanId);
            if (live == null || live.IsDismissed() || live.getEmblemId() != id) return;
            boolean failed = false;
            for (L1PcInstance pc : live.getOnlineClanMember()) {
                if (world.getClan(clanId) != live || live.IsDismissed() || live.getEmblemId() != id) return;
                if (pc == null || pc.getClanid() != clanId) continue;
                if (!SC_ReturnedStat.sendEmblem(pc, pc.getId(), id)) failed = true;
                SC_ReturnedStat.broadcastEmblem(pc, pc.getId(), id);
            }
            if (failed) throw new IllegalStateException("Crest notice send not admitted");
        };
        cio.completeWorldMutation(world, action, failure -> {
            if (failure == null) { pending.remove(clanId); return; }
            // Existing CIO wheel only; never retry disk/SQL or loop indefinitely.
            try {
                cio.completeOnShard(0, NOTICE_RETRY_MS, action, retryFailure -> {
                    try {
                        if (retryFailure != null)
                            LOG.log(Level.WARNING, "Committed crest notification retry failed: " + clanId, retryFailure);
                    } finally { pending.remove(clanId); }
                });
            } catch (RuntimeException retryAdmissionFailure) {
                pending.remove(clanId);
                LOG.log(Level.WARNING, "Committed crest notification retry not admitted: " + clanId, retryAdmissionFailure);
            }
        });
    }

    // Class monitor held. Keep the old ID/bytes until SQL confirms the new ID.
    private static int storeAndPublish(L1Clan clan, int actorId, byte[] bytes) throws IOException {
        final int clanId = clan.getClanId();
        if (!writable || uncertain.contains(clanId) || clan.IsDismissed() || isTutorial(clan)
                || CWorld.getInstance().getClan(clanId) != clan) return 0;
        final int oldId = clan.getStoredEmblemId();
        final Crest old = Get(oldId);
        if (old != null && Arrays.equals(old.bytes, bytes)) return oldId;
        final int id = reserveId();
        storeNewFile(id, bytes);
        final String name = clan.getClanName();
        final int rows;
        try {
            rows = updateEmblem(clanId, name, oldId, actorId, id);
        } catch (SQLException | RuntimeException failure) {
            // A lost JDBC acknowledgement can mean the UPDATE committed.
            // Never delete the candidate or admit another update on ambiguity.
            if (!confirmCommitted(clanId, name, id)) {
                uncertain.add(clanId);
                LOG.log(Level.SEVERE, "Uncertain crest commit; reload clan data before retry: " + clanId, failure);
                return 0;
            }
            return publishCommitted(clan, oldId, id, bytes);
        }
        if (rows == 0) {
            deleteQuietly(MANAGED_DIR.resolve(Integer.toString(id)));
            return 0;
        }
        if (rows != 1) {
            uncertain.add(clanId);
            LOG.severe("Unexpected crest UPDATE row count: " + rows + ", clan=" + clanId);
            return 0;
        }
        return publishCommitted(clan, oldId, id, bytes);
    }

    private static int updateEmblem(int clanId, String name, int oldId, int actorId, int id) throws SQLException {
        // Persist only the crest column. General metadata writers cannot revert
        // it, and DB rank/membership protect a queued request after expulsion.
        final String sql = "UPDATE clan_data SET emblem_id=? WHERE clan_id=? AND clan_name=? "
                + "AND COALESCE(emblem_id,0)=? AND EXISTS (SELECT 1 FROM characters "
                + "WHERE objid=? AND ClanID=? AND ClanRank IN (4,10))";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            if (!con.getAutoCommit()) throw new SQLException("Crest update requires auto-commit connection");
            ps.setInt(1, id); ps.setInt(2, clanId); ps.setString(3, name);
            ps.setInt(4, oldId); ps.setInt(5, actorId); ps.setInt(6, clanId);
            return ps.executeUpdate();
        }
    }

    private static boolean confirmCommitted(int clanId, String name, int id) {
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT emblem_id FROM clan_data WHERE clan_id=? AND clan_name=?")) {
            ps.setInt(1, clanId); ps.setString(2, name);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getInt(1) == id && !rs.next(); }
        } catch (SQLException | RuntimeException failure) { return false; }
    }

    private static int publishCommitted(L1Clan clan, int oldId, int id, byte[] bytes) {
        final int clanId = clan.getClanId();
        boolean published = false;
        synchronized (CACHE_LOCK) {
            if (CWorld.getInstance().getClan(clanId) == clan && clan.getStoredEmblemId() == oldId) {
                cache.put(id, new Crest(bytes));
                final Integer previous = activeByClan.put(clanId, id);
                activeRefs.merge(id, 1, Integer::sum);
                retired.remove(id);
                clan.setEmblemId(id); // visible only AFTER bytes and DB are ready
                if (previous != null) dropReference(previous);
                published = true;
            }
        }
        if (!published) {
            // A committed deletion/merge may have won. Check DB before cleanup.
            deleteManagedIfUnreferenced(id);
            return 0;
        }
        deleteManagedIfUnreferenced(oldId);
        return id;
    }

    // CACHE_LOCK held. A shared legacy ID remains live until its last user is
    // gone. Keep only a small, bounded history for in-flight old client requests.
    private static void dropReference(int id) {
        final Integer count = activeRefs.get(id);
        if (count == null) return;
        if (count > 1) { activeRefs.put(id, count - 1); return; }
        activeRefs.remove(id);
        if (id == tutorialId || !cache.containsKey(id)) return;
        retired.put(id, Boolean.TRUE);
        if (retired.size() > RETIRED_LIMIT) {
            final int oldest = retired.keySet().iterator().next();
            retired.remove(oldest);
            if (!activeRefs.containsKey(oldest) && oldest != tutorialId) cache.remove(oldest);
        }
    }

    /** Only after durable clan deletion/merge and world removal. No disk/SQL
     * under the game owner's short cache lock. Cleanup is best effort and
     * startup sweeps leftover managed files after a crash or queue rejection.
     */
    public static void OnClanRemoved(L1Clan clan) {
        final int clanId = clan.getClanId();
        final Integer old;
        synchronized (CACHE_LOCK) {
            if (CWorld.getInstance().getClan(clanId) != null) return;
            old = activeByClan.remove(clanId);
            if (old != null) dropReference(old);
            uncertain.remove(clanId);
        }
        if (old == null) return;
        try {
            CacheD.getInstance().submitDbJobOrdered(clanId, () -> {
                synchronized (CPledgeCrestDB.class) { deleteManagedIfUnreferenced(old); }
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Pledge crest file cleanup deferred until startup: " + old, failure);
        }
    }

    private static boolean managed(int id) {
        return writable && sequencePersisted && id >= firstManaged && id <= lastId && inNewRange(id)
                && id != ClanTable.CLAN_TUTORIAL_EMB;
    }

    private static void deleteManagedIfUnreferenced(int id) {
        if (!managed(id)) return;
        synchronized (CACHE_LOCK) { if (activeRefs.containsKey(id)) return; }
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM clan_data WHERE emblem_id=? LIMIT 1")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return; }
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Pledge crest retirement deferred: " + id, failure);
            return;
        }
        deleteQuietly(MANAGED_DIR.resolve(Integer.toString(id)));
    }

    private static void cleanupStartupOrphans(Map<Integer, Integer> refs, int tutorial) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(MANAGED_DIR)) {
            for (Path file : files) {
                final int id = numericId(file);
                if (managed(id) && id != tutorial && !refs.containsKey(id)
                        && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) deleteManagedIfUnreferenced(id);
            }
        } catch (IOException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Pledge crest startup cleanup incomplete", failure);
        }
    }

    private static void deleteQuietly(Path file) {
        try { Files.deleteIfExists(file); }
        catch (IOException | RuntimeException failure) { LOG.log(Level.WARNING, "Pledge crest cleanup failed: " + file, failure); }
    }
}
