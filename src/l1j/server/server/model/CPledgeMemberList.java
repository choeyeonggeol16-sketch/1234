package l1j.server.server.model;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.RandomAccess;
import java.util.Spliterator;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan.ClanMember;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CPledgeMemberService;

/** One clan's ID index, ordered roster and online audience. */
final class CPledgeMemberList extends AbstractList<ClanMember> implements RandomAccess {
    private static final ClanMember[] EMPTY_MEMBERS = new ClanMember[0];

    private final Int2ObjectOpenHashMap<ClanMember> memberById = new Int2ObjectOpenHashMap<>(4);
    private final List<ClanMember> view = Collections.unmodifiableList(this);
    private ClanMember[] entries = EMPTY_MEMBERS;
    private int count;
    private volatile ClanMember[] published = EMPTY_MEMBERS;
    private volatile long rosterRevision;
    private long countedClanRevision = Long.MIN_VALUE;
    private int countedClanId;
    private long countedMembers;

    List<ClanMember> view() { return view; }
    long getRosterRevision() { return rosterRevision; }

    List<ClanMember> snapshotView() {
        return Collections.unmodifiableList(Arrays.asList(snapshot()));
    }

    synchronized boolean isOnlineMember(L1Clan clan, ClanMember member) {
        return memberById.get(member.memberId) == member
                && member.FindOnlineMember(CWorld.getInstance(), clan.getClanId()) != null;
    }

    // Bucket order is login order, but client-facing pledge operations use
    // roster order. Keep only offsets, never PCs, sockets or a stale bucket.
    private record OnlineOrder(long revision, long roster, int clanId, int[] positions) {}
    private volatile OnlineOrder onlineOrder;

    private synchronized OnlineOrder PrepareOnlineOrder(CWorld world, int clanId, CWorldUsers.OnlineClanPlayers index) {
        OnlineOrder current = onlineOrder;
        if (current != null && current.revision == index.revision() && current.roster == rosterRevision
                && current.clanId == clanId) return current;

        final L1PcInstance[] players = index.players();
        for (int i = 0; i < players.length; i++) {
            final L1PcInstance pc = players[i];
            if (pc == null) continue;
            final ClanMember member = memberById.get(pc.getId());
            if (member != null) member.m_nOnlineIndex = i;
        }
        final int[] order = new int[Math.min(count, players.length)];
        int selected = 0;
        // Once per changed roster/bucket, check the secondary index against
        // world identity. A partial or racing publication uses the uncached path.
        for (int i = 0; i < count; i++) {
            final ClanMember member = entries[i];
            final L1PcInstance pc = member.FindOnlineMember(world, clanId);
            final int position = member.m_nOnlineIndex;
            final L1PcInstance candidate = position < players.length ? players[position] : null;
            if (pc == null) {
                if (candidate != null && candidate.getId() == member.memberId) return null;
                continue;
            }
            if (candidate != pc || selected == order.length) return null;
            order[selected++] = position;
        }
        if (world.getOnlineClanCandidates(clanId) != index) return null;
        current = new OnlineOrder(index.revision(), rosterRevision, clanId,
                selected == order.length ? order : Arrays.copyOf(order, selected));
        onlineOrder = current;
        return current;
    }

    void ServeForAllMember(L1Clan clan, CPledgeMemberService service, L1PcInstance speaker,
            int channel, CAsyncSendConstBuffer shared) {
        final CWorld world = CWorld.getInstance();
        final int clanId = clan.getClanId();
        if (clanId == 0 || clan.IsDismissed() || world.getClan(clanId) != clan) return;
        final CWorldUsers.OnlineClanPlayers index = world.getOnlineClanCandidates(clanId);
        OnlineOrder order = onlineOrder;
        if (index.revision() == 0) order = null;
        else if (order == null || order.revision != index.revision() || order.roster != rosterRevision
                || order.clanId != clanId) order = PrepareOnlineOrder(world, clanId, index);

        // Never call a service with a roster lock held, or restart a
        // partially served audience when membership changes mid-send.
        if (order == null) {
            for (ClanMember member : snapshot()) {
                final L1PcInstance pc = member.FindOnlineMember(world, clanId);
                if (pc != null && GetDbMember(member.memberId) == member)
                    service.Serve(clan, pc, speaker, channel, shared);
            }
            return;
        }
        final L1PcInstance[] players = index.players();
        for (int position : order.positions) {
            final L1PcInstance pc = players[position];
            if (clan.isOnlineMember(pc)) service.Serve(clan, pc, speaker, channel, shared);
        }
    }

    // Only structural writers use the monitor. A published array is never
    // mutated, including while another shard holds an old iterator.
    private void ensureWritable(int required) {
        final int capacity = entries.length;
        if (required > capacity) {
            final int grown = Math.max(required, Math.max(4, capacity + (capacity >>> 1)));
            entries = Arrays.copyOf(entries, grown);
        } else if (published == entries) {
            entries = Arrays.copyOf(entries, capacity);
        }
    }

    ClanMember[] snapshot() {
        ClanMember[] result = published;
        if (result != null) return result;
        synchronized (this) {
            result = published;
            if (result == null) {
                if (count == 0) entries = EMPTY_MEMBERS;
                else if (entries.length != count) entries = Arrays.copyOf(entries, count);
                result = entries;
                published = result;
            }
            return result;
        }
    }

    @Override public synchronized int size() { return count; }
    @Override public ClanMember get(int index) {
        final ClanMember[] members = snapshot();
        if (index < 0 || index >= members.length) throw new IndexOutOfBoundsException(index);
        return members[index];
    }

    @Override public Iterator<ClanMember> iterator() {
        return listIterator(0);
    }

    @Override public ListIterator<ClanMember> listIterator(int index) {
        return snapshotView().listIterator(index);
    }

    @Override public Spliterator<ClanMember> spliterator() {
        return java.util.Spliterators.spliterator(snapshot(),
                Spliterator.ORDERED | Spliterator.IMMUTABLE);
    }

    @Override public Object[] toArray() {
        final ClanMember[] members = snapshot();
        return Arrays.copyOf(members, members.length, Object[].class);
    }

    @Override public <T> T[] toArray(T[] array) {
        return Arrays.asList(snapshot()).toArray(array);
    }

    @Override public List<ClanMember> subList(int from, int to) {
        return Collections.unmodifiableList(Arrays.asList(snapshot()).subList(from, to));
    }

    synchronized ClanMember GetDbMember(int memberId) {
        return memberById.get(memberId);
    }

    synchronized int GetDbMemberCount() {
        return memberById.size();
    }

    synchronized void AddDbMember(String name, int rank, int memberId) {
        countedClanRevision = Long.MIN_VALUE;
        ClanMember member = memberById.get(memberId);
        if (member != null) {
            member.name = name;
            member.rank = rank;
            rosterRevision++;
            return;
        }
        member = new ClanMember(name, rank, memberId);
        ensureWritable(count + 1);
        memberById.put(memberId, member);
        entries[count++] = member;
        published = null;
        rosterRevision++;
    }

    synchronized ClanMember RemoveDbMember(int memberId) {
        final ClanMember member = memberById.get(memberId);
        if (member == null) return null;
        for (int i = 0; i < count; i++) {
            if (entries[i] == member) return removeAt(i);
        }
        throw new IllegalStateException("Pledge roster index mismatch: " + memberId);
    }

    synchronized ClanMember RemoveDbMember(String name) {
        // Names are mutable and can repeat. Remove the first exact match in roster order.
        for (int i = 0; i < count; i++) {
            if (entries[i].name.equals(name)) return removeAt(i);
        }
        return null;
    }

    // Called under the roster monitor, with the matching position already known.
    private ClanMember removeAt(int index) {
        final ClanMember member = entries[index];
        countedClanRevision = Long.MIN_VALUE;
        ensureWritable(count);
        final int moved = count - index - 1;
        if (moved != 0) System.arraycopy(entries, index + 1, entries, index, moved);
        entries[--count] = null;
        if (count == 0) entries = EMPTY_MEMBERS;
        memberById.remove(member.memberId);
        published = null;
        rosterRevision++;
        return member;
    }

    synchronized void invalidateRosterDetails() {
        rosterRevision++;
    }

    synchronized void setMemberRank(int memberId, int rank) {
        final ClanMember member = memberById.get(memberId);
        if (member != null && member.rank != rank) {
            member.rank = rank;
            rosterRevision++;
        }
    }

    synchronized void renameMember(int memberId, String oldName, String newName) {
        final ClanMember member = memberById.get(memberId);
        if (member != null && oldName.equals(member.name) && !oldName.equals(newName)) {
            member.name = newName;
            rosterRevision++;
        }
    }

    synchronized long getMemberCounts(L1Clan clan) {
        final int clanId = clan.getClanId();
        final CWorld world = CWorld.getInstance();
        final long revision = world.getOnlineClanCandidates(clanId).revision();
        if (clanId != 0 && revision != 0L && countedClanId == clanId && countedClanRevision == revision)
            return countedMembers;
        int online = 0;
        for (int i = 0; i < count; i++) {
            if (entries[i].FindOnlineMember(world, clanId) != null) online++;
        }
        final long result = ((long) count << 32) | Integer.toUnsignedLong(online);
        // Empty buckets reuse revision zero. A scan against changing live
        // actors must not leave a result cached under that reused value.
        if (clanId != 0 && revision != 0L && world.getOnlineClanCandidates(clanId).revision() == revision) {
            countedMembers = result;
            countedClanId = clanId;
            countedClanRevision = revision;
        } else {
            countedClanRevision = Long.MIN_VALUE;
        }
        return result;
    }

    synchronized int countOnlineMembers(int clanId, int limit) {
        final CWorld world = CWorld.getInstance();
        final CWorldUsers.OnlineClanPlayers indexed = world.getOnlineClanCandidates(clanId);
        if (clanId != 0 && countedClanId == clanId && countedClanRevision == indexed.revision())
            return Math.min(limit, (int) countedMembers);
        int online = 0;
        if (clanId != 0 && indexed.players().length < count) {
            for (L1PcInstance pc : indexed.players()) {
                final ClanMember member = memberById.get(pc.getId());
                if (member != null && member.FindOnlineMember(world, clanId) == pc && ++online == limit)
                    break;
            }
        } else {
            for (int i = 0; i < count; i++) {
                if (entries[i].FindOnlineMember(world, clanId) != null && ++online == limit) break;
            }
        }
        return online;
    }
}
