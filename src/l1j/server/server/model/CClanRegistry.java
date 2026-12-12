package l1j.server.server.model;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.stream.Stream;

import gnu.trove.map.hash.TIntObjectHashMap;

import l1j.server.server.model.world.siege.War;

/** World-owned clan identity indexes and active wars. */
final class CClanRegistry {
    // A detached clan can be edited or moved between worlds under the same lock.
    private static final Object CLAN_LOCK = new Object();
    private static final Comparator<String> NAME_ORDER = Comparator.comparingInt(String::length)
            .thenComparing(String.CASE_INSENSITIVE_ORDER);

    private final CIntRegistry<CPledge> byId = new CIntRegistry<>();
    private final CIntRegistry<CPledge> activeBlessings = new CIntRegistry<>();
    private final CIntRegistry<CPledge[]> houseOwners = new CIntRegistry<>();
    // Leader IDs cover the character ID space. This compact index is only read with CLAN_LOCK.
    private final TIntObjectHashMap<CPledge[]> clanLeaders = new TIntObjectHashMap<>();
    private final Collection<CPledge> blessings = Collections.unmodifiableCollection(activeBlessings.values());
    private final Collection<CPledge> clans = Collections.unmodifiableCollection(byId.values());
    private volatile ConcurrentSkipListMap<String, NameMatches> byName = new ConcurrentSkipListMap<>(NAME_ORDER);
    private final AtomicReferenceArray<NameMatches> castleOwners =
            new AtomicReferenceArray<>(CCastleLocation.DIAD_CASTLE_ID + 1);
    private final CIntRegistry<War> wars = new CIntRegistry<>();
    private final WeakReference<CClanRegistry> owner = new WeakReference<>(this);

    void store(CPledge clan) {
        synchronized (CLAN_LOCK) {
            final CClanRegistry previousOwner = clan.clanRegistry();
            if (previousOwner == this) return;
            if (previousOwner != null) previousOwner.removeLocked(clan);
            storeLocked(clan);
        }
    }

    private void storeLocked(CPledge clan) {
        final CPledge replaced = byId.put(clan.getClanId(), clan);
        clan.setClanRegistry(owner);
        updateCastleOwnerLocked(clan, replaced);
        if (replaced != null) activeBlessings.remove(clan.getClanId(), replaced);
        updateBlessingLocked(clan);
        updateResidenceLocked(clan, replaced);
        if (replaced != null) {
            replaced.setClanRegistry(null);
            final String name = clan.getClanName();
            if (name != null && name.equalsIgnoreCase(replaced.getClanName())) {
                byName.get(name).replace(replaced, clan);
                return;
            }
            removeName(replaced);
        }
        addName(clan);
    }

    void remove(CPledge clan) {
        synchronized (CLAN_LOCK) {
            removeLocked(clan);
        }
    }

    private void removeLocked(CPledge clan) {
        if (byId.remove(clan.getClanId(), clan)) detachName(clan);
    }

    private void detachName(CPledge clan) {
        activeBlessings.remove(clan.getClanId(), clan);
        removeResidenceLocked(clan);
        removeName(clan);
        removeCastleOwnerLocked(clan);
        clan.setClanRegistry(null);
    }

    void clear() {
        synchronized (CLAN_LOCK) {
            for (CPledge clan : clans) clan.setClanRegistry(null);
            byId.clear();
            for (int castleId = 1; castleId < castleOwners.length(); castleId++)
                castleOwners.set(castleId, null);
            activeBlessings.clear();
            houseOwners.clear();
            clanLeaders.clear();
            byName = new ConcurrentSkipListMap<>(NAME_ORDER);
        }
    }

    CPledge find(String name) {
        Objects.requireNonNull(name, "clanName");
        final NameMatches matches = byName.get(name);
        return matches == null ? null : matches.first;
    }

    CPledge findCastleOwner(int castleId) {
        if (!isCastleId(castleId)) return null;
        final NameMatches matches = castleOwners.get(castleId);
        return matches == null ? null : matches.first;
    }

    boolean hasDuplicateCastleOwners(int castleId) {
        if (!isCastleId(castleId)) return false;
        final NameMatches matches = castleOwners.get(castleId);
        return matches != null && matches.duplicates != null;
    }

    boolean hasDuplicateNames(String name) {
        final NameMatches matches = byName.get(name);
        return matches != null && matches.duplicates != null;
    }

    static void changeCastleId(CPledge clan, int castleId) {
        synchronized (CLAN_LOCK) {
            if (clan.getCastleId() == castleId) return;
            final CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeCastleOwnerLocked(clan);
            clan.assignCastleId(castleId);
            if (registry != null) registry.addCastleOwnerLocked(clan);
        }
    }

    private boolean isCastleId(int castleId) {
        return castleId > 0 && castleId < castleOwners.length();
    }

    private void updateCastleOwnerLocked(CPledge clan, CPledge replaced) {
        final int castleId = clan.getCastleId();
        if (replaced != null && castleId == replaced.getCastleId()) {
            if (isCastleId(castleId)) castleOwners.get(castleId).replace(replaced, clan);
            return;
        }
        if (replaced != null) removeCastleOwnerLocked(replaced);
        addCastleOwnerLocked(clan);
    }

    private void addCastleOwnerLocked(CPledge clan) {
        final int castleId = clan.getCastleId();
        if (!isCastleId(castleId)) return;
        final NameMatches matches = castleOwners.get(castleId);
        if (matches == null) castleOwners.set(castleId, new NameMatches(clan));
        else matches.add(clan);
    }

    private void removeCastleOwnerLocked(CPledge clan) {
        final int castleId = clan.getCastleId();
        if (!isCastleId(castleId)) return;
        final NameMatches matches = castleOwners.get(castleId);
        if (matches.duplicates == null) castleOwners.set(castleId, null);
        else matches.remove(clan);
    }

    CPledge get(int id) {
        return byId.get(id);
    }

    Collection<CPledge> clans() {
        return clans;
    }

    Collection<CPledge> activeBlessings() { return blessings; }

    CPledge findHouseOwner(int houseId) {
        if (houseId == 0) {
            // Zero is the unowned value, so it has no retained index bucket.
            for (CPledge clan : clans) if (clan.getHouseId() == 0) return clan;
        }
        CPledge[] owners = houseOwners.get(houseId);
        return owners == null ? null : owners[0];
    }

    List<CPledge> auctionClans(int houseId, int bidderId) {
        synchronized (CLAN_LOCK) {
            CPledge[] owners = houseOwners.get(houseId);
            CPledge[] leaders = bidderId > 0 ? clanLeaders.get(bidderId) : null;
            if (houseId != 0) {
                if (owners == null) return leaders == null ? List.of() : List.of(leaders);
                if (leaders == null) return List.of(owners);
            }
            var candidates = new ArrayList<CPledge>();
            if (houseId == 0) {
                for (CPledge clan : clans) if (clan.getHouseId() == 0) candidates.add(clan);
            } else {
                Collections.addAll(candidates, owners);
            }
            if (leaders != null) {
                for (CPledge clan : leaders) if (clan.getHouseId() != houseId) candidates.add(clan);
                candidates.sort((a, b) -> Integer.compareUnsigned(a.getClanId(), b.getClanId()));
            }
            return candidates;
        }
    }

    static void changeHouseId(CPledge clan, int houseId) {
        synchronized (CLAN_LOCK) {
            int oldHouseId = clan.getHouseId();
            if (oldHouseId == houseId) return;
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeHouseOwnerLocked(oldHouseId, clan);
            clan.assignHouseId(houseId);
            if (registry != null) registry.addHouseOwnerLocked(houseId, clan);
        }
    }

    static void changeLeaderId(CPledge clan, int leaderId) {
        synchronized (CLAN_LOCK) {
            int oldLeaderId = clan.getLeaderId();
            if (oldLeaderId == leaderId) return;
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeLeaderLocked(oldLeaderId, clan);
            clan.assignLeaderId(leaderId);
            if (registry != null) registry.addLeaderLocked(leaderId, clan);
        }
    }

    private void updateResidenceLocked(CPledge clan, CPledge replaced) {
        int houseId = clan.getHouseId();
        if (replaced != null && replaced.getHouseId() == houseId) {
            // Keep the owner continuously visible when a reload replaces the same clan in place.
            if (houseId != 0) {
                CPledge[] updated = houseOwners.get(houseId).clone();
                for (int i = 0; i < updated.length; i++) {
                    if (updated[i] != replaced) continue;
                    updated[i] = clan;
                    break;
                }
                houseOwners.put(houseId, updated);
            }
        } else {
            if (replaced != null) removeHouseOwnerLocked(replaced.getHouseId(), replaced);
            addHouseOwnerLocked(houseId, clan);
        }
        if (replaced != null) removeLeaderLocked(replaced.getLeaderId(), replaced);
        addLeaderLocked(clan.getLeaderId(), clan);
    }

    private void removeResidenceLocked(CPledge clan) {
        removeHouseOwnerLocked(clan.getHouseId(), clan);
        removeLeaderLocked(clan.getLeaderId(), clan);
    }

    private void addHouseOwnerLocked(int houseId, CPledge clan) {
        if (houseId != 0) houseOwners.put(houseId, addMatch(houseOwners.get(houseId), clan));
    }

    private void removeHouseOwnerLocked(int houseId, CPledge clan) {
        CPledge[] matches = houseOwners.get(houseId);
        if (matches == null) return;
        CPledge[] remaining = removeMatch(matches, clan);
        if (remaining == null) houseOwners.remove(houseId);
        else houseOwners.put(houseId, remaining);
    }

    private void addLeaderLocked(int leaderId, CPledge clan) {
        if (leaderId > 0) clanLeaders.put(leaderId, addMatch(clanLeaders.get(leaderId), clan));
    }

    private void removeLeaderLocked(int leaderId, CPledge clan) {
        CPledge[] matches = clanLeaders.get(leaderId);
        if (matches == null) return;
        CPledge[] remaining = removeMatch(matches, clan);
        if (remaining == null) clanLeaders.remove(leaderId);
        else clanLeaders.put(leaderId, remaining);
    }

    // Duplicates remain visible to settlement. Single-owner reads use the old world ID order.
    private static CPledge[] addMatch(CPledge[] matches, CPledge added) {
        if (matches == null) return new CPledge[] {added};
        int index = 0;
        while (index < matches.length && Integer.compareUnsigned(matches[index].getClanId(), added.getClanId()) < 0) index++;
        CPledge[] updated = Arrays.copyOf(matches, matches.length + 1);
        System.arraycopy(matches, index, updated, index + 1, matches.length - index);
        updated[index] = added;
        return updated;
    }

    private static CPledge[] removeMatch(CPledge[] matches, CPledge removed) {
        for (int i = 0; i < matches.length; i++) {
            if (matches[i] != removed) continue;
            if (matches.length == 1) return null;
            CPledge[] updated = Arrays.copyOf(matches, matches.length - 1);
            System.arraycopy(matches, i + 1, updated, i, matches.length - i - 1);
            return updated;
        }
        return matches;
    }

    static void blessingChanged(CPledge clan) {
        synchronized (CLAN_LOCK) {
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.updateBlessingLocked(clan);
        }
    }

    private void updateBlessingLocked(CPledge clan) {
        int id = clan.getClanId();
        if (byId.get(id) != clan) return;
        if (clan.getBless() != 0) activeBlessings.put(id, clan);
        else activeBlessings.remove(id, clan);
    }

    static void changeId(CPledge clan, int id) {
        synchronized (CLAN_LOCK) {
            if (clan.getClanId() == id) return;
            final CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeLocked(clan);
            clan.assignClanId(id);
            if (registry != null) registry.storeLocked(clan);
        }
    }

    static void rename(CPledge clan, String name) {
        synchronized (CLAN_LOCK) {
            final String previousName = clan.getClanName();
            if (Objects.equals(previousName, name)) return;
            final CClanRegistry registry = clan.clanRegistry();
            final boolean reindex = registry != null && (name == null || !name.equalsIgnoreCase(previousName));
            if (reindex) registry.removeName(clan);
            clan.assignClanName(name);
            if (reindex) registry.addName(clan);
        }
    }

    private void addName(CPledge clan) {
        final String name = clan.getClanName();
        if (name == null) return;
        final NameMatches matches = byName.get(name);
        if (matches == null) byName.put(name, new NameMatches(clan));
        else matches.add(clan);
    }

    private void removeName(CPledge clan) {
        final String name = clan.getClanName();
        if (name == null) return;
        final NameMatches matches = byName.get(name);
        if (matches.duplicates == null) byName.remove(name);
        else matches.remove(clan);
    }

    void addWar(War war) {
        wars.put(war.getId(), war);
    }

    War removeWar(War war) {
        return wars.remove(war.getId(), war) ? war : null;
    }

    Stream<War> wars() {
        return wars.values().stream();
    }

    private static final class NameMatches {
        private volatile CPledge first;
        // Old ID iteration selected the lowest unsigned ID. Duplicate keys need an ordered bucket.
        private volatile TreeMap<Integer, CPledge> duplicates;

        private NameMatches(CPledge clan) {
            first = clan;
        }

        private void add(CPledge clan) {
            if (duplicates == null) {
                duplicates = new TreeMap<>(Integer::compareUnsigned);
                duplicates.put(first.getClanId(), first);
            }
            duplicates.put(clan.getClanId(), clan);
            if (Integer.compareUnsigned(clan.getClanId(), first.getClanId()) < 0) first = clan;
        }

        private void remove(CPledge clan) {
            duplicates.remove(clan.getClanId());
            if (first == clan) first = duplicates.firstEntry().getValue();
            if (duplicates.size() == 1) duplicates = null;
        }

        private void replace(CPledge previous, CPledge replacement) {
            if (duplicates != null) duplicates.put(replacement.getClanId(), replacement);
            if (first == previous) first = replacement;
        }
    }
}
