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

    private final L1IntRegistry<L1Clan> byId = new L1IntRegistry<>();
    private final L1IntRegistry<L1Clan> activeBlessings = new L1IntRegistry<>();
    private final L1IntRegistry<L1Clan[]> houseOwners = new L1IntRegistry<>();
    // Leader IDs cover the character ID space. This compact index is only read with CLAN_LOCK.
    private final TIntObjectHashMap<L1Clan[]> clanLeaders = new TIntObjectHashMap<>();
    private final Collection<L1Clan> blessings = Collections.unmodifiableCollection(activeBlessings.values());
    private final Collection<L1Clan> clans = Collections.unmodifiableCollection(byId.values());
    private volatile ConcurrentSkipListMap<String, NameMatches> byName = new ConcurrentSkipListMap<>(NAME_ORDER);
    private final AtomicReferenceArray<NameMatches> castleOwners =
            new AtomicReferenceArray<>(L1CastleLocation.DIAD_CASTLE_ID + 1);
    private final L1IntRegistry<War> wars = new L1IntRegistry<>();
    private final WeakReference<CClanRegistry> owner = new WeakReference<>(this);

    void store(L1Clan clan) {
        synchronized (CLAN_LOCK) {
            final CClanRegistry previousOwner = clan.clanRegistry();
            if (previousOwner == this) return;
            if (previousOwner != null) previousOwner.removeLocked(clan);
            storeLocked(clan);
        }
    }

    private void storeLocked(L1Clan clan) {
        final L1Clan replaced = byId.put(clan.getClanId(), clan);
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

    void remove(L1Clan clan) {
        synchronized (CLAN_LOCK) {
            removeLocked(clan);
        }
    }

    private void removeLocked(L1Clan clan) {
        if (byId.remove(clan.getClanId(), clan)) detachName(clan);
    }

    private void detachName(L1Clan clan) {
        activeBlessings.remove(clan.getClanId(), clan);
        removeResidenceLocked(clan);
        removeName(clan);
        removeCastleOwnerLocked(clan);
        clan.setClanRegistry(null);
    }

    void clear() {
        synchronized (CLAN_LOCK) {
            for (L1Clan clan : clans) clan.setClanRegistry(null);
            byId.clear();
            for (int castleId = 1; castleId < castleOwners.length(); castleId++)
                castleOwners.set(castleId, null);
            activeBlessings.clear();
            houseOwners.clear();
            clanLeaders.clear();
            byName = new ConcurrentSkipListMap<>(NAME_ORDER);
        }
    }

    L1Clan find(String name) {
        Objects.requireNonNull(name, "clanName");
        final NameMatches matches = byName.get(name);
        return matches == null ? null : matches.first;
    }

    L1Clan findCastleOwner(int castleId) {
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

    static void changeCastleId(L1Clan clan, int castleId) {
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

    private void updateCastleOwnerLocked(L1Clan clan, L1Clan replaced) {
        final int castleId = clan.getCastleId();
        if (replaced != null && castleId == replaced.getCastleId()) {
            if (isCastleId(castleId)) castleOwners.get(castleId).replace(replaced, clan);
            return;
        }
        if (replaced != null) removeCastleOwnerLocked(replaced);
        addCastleOwnerLocked(clan);
    }

    private void addCastleOwnerLocked(L1Clan clan) {
        final int castleId = clan.getCastleId();
        if (!isCastleId(castleId)) return;
        final NameMatches matches = castleOwners.get(castleId);
        if (matches == null) castleOwners.set(castleId, new NameMatches(clan));
        else matches.add(clan);
    }

    private void removeCastleOwnerLocked(L1Clan clan) {
        final int castleId = clan.getCastleId();
        if (!isCastleId(castleId)) return;
        final NameMatches matches = castleOwners.get(castleId);
        if (matches.duplicates == null) castleOwners.set(castleId, null);
        else matches.remove(clan);
    }

    L1Clan get(int id) {
        return byId.get(id);
    }

    Collection<L1Clan> clans() {
        return clans;
    }

    Collection<L1Clan> activeBlessings() { return blessings; }

    L1Clan findHouseOwner(int houseId) {
        if (houseId == 0) {
            // Zero is the unowned value, so it has no retained index bucket.
            for (L1Clan clan : clans) if (clan.getHouseId() == 0) return clan;
        }
        L1Clan[] owners = houseOwners.get(houseId);
        return owners == null ? null : owners[0];
    }

    List<L1Clan> auctionClans(int houseId, int bidderId) {
        synchronized (CLAN_LOCK) {
            L1Clan[] owners = houseOwners.get(houseId);
            L1Clan[] leaders = bidderId > 0 ? clanLeaders.get(bidderId) : null;
            if (houseId != 0) {
                if (owners == null) return leaders == null ? List.of() : List.of(leaders);
                if (leaders == null) return List.of(owners);
            }
            var candidates = new ArrayList<L1Clan>();
            if (houseId == 0) {
                for (L1Clan clan : clans) if (clan.getHouseId() == 0) candidates.add(clan);
            } else {
                Collections.addAll(candidates, owners);
            }
            if (leaders != null) {
                for (L1Clan clan : leaders) if (clan.getHouseId() != houseId) candidates.add(clan);
                candidates.sort((a, b) -> Integer.compareUnsigned(a.getClanId(), b.getClanId()));
            }
            return candidates;
        }
    }

    static void changeHouseId(L1Clan clan, int houseId) {
        synchronized (CLAN_LOCK) {
            int oldHouseId = clan.getHouseId();
            if (oldHouseId == houseId) return;
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeHouseOwnerLocked(oldHouseId, clan);
            clan.assignHouseId(houseId);
            if (registry != null) registry.addHouseOwnerLocked(houseId, clan);
        }
    }

    static void changeLeaderId(L1Clan clan, int leaderId) {
        synchronized (CLAN_LOCK) {
            int oldLeaderId = clan.getLeaderId();
            if (oldLeaderId == leaderId) return;
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeLeaderLocked(oldLeaderId, clan);
            clan.assignLeaderId(leaderId);
            if (registry != null) registry.addLeaderLocked(leaderId, clan);
        }
    }

    private void updateResidenceLocked(L1Clan clan, L1Clan replaced) {
        int houseId = clan.getHouseId();
        if (replaced != null && replaced.getHouseId() == houseId) {
            // Keep the owner continuously visible when a reload replaces the same clan in place.
            if (houseId != 0) {
                L1Clan[] updated = houseOwners.get(houseId).clone();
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

    private void removeResidenceLocked(L1Clan clan) {
        removeHouseOwnerLocked(clan.getHouseId(), clan);
        removeLeaderLocked(clan.getLeaderId(), clan);
    }

    private void addHouseOwnerLocked(int houseId, L1Clan clan) {
        if (houseId != 0) houseOwners.put(houseId, addMatch(houseOwners.get(houseId), clan));
    }

    private void removeHouseOwnerLocked(int houseId, L1Clan clan) {
        L1Clan[] matches = houseOwners.get(houseId);
        if (matches == null) return;
        L1Clan[] remaining = removeMatch(matches, clan);
        if (remaining == null) houseOwners.remove(houseId);
        else houseOwners.put(houseId, remaining);
    }

    private void addLeaderLocked(int leaderId, L1Clan clan) {
        if (leaderId > 0) clanLeaders.put(leaderId, addMatch(clanLeaders.get(leaderId), clan));
    }

    private void removeLeaderLocked(int leaderId, L1Clan clan) {
        L1Clan[] matches = clanLeaders.get(leaderId);
        if (matches == null) return;
        L1Clan[] remaining = removeMatch(matches, clan);
        if (remaining == null) clanLeaders.remove(leaderId);
        else clanLeaders.put(leaderId, remaining);
    }

    // Duplicates remain visible to settlement. Single-owner reads use the old world ID order.
    private static L1Clan[] addMatch(L1Clan[] matches, L1Clan added) {
        if (matches == null) return new L1Clan[] {added};
        int index = 0;
        while (index < matches.length && Integer.compareUnsigned(matches[index].getClanId(), added.getClanId()) < 0) index++;
        L1Clan[] updated = Arrays.copyOf(matches, matches.length + 1);
        System.arraycopy(matches, index, updated, index + 1, matches.length - index);
        updated[index] = added;
        return updated;
    }

    private static L1Clan[] removeMatch(L1Clan[] matches, L1Clan removed) {
        for (int i = 0; i < matches.length; i++) {
            if (matches[i] != removed) continue;
            if (matches.length == 1) return null;
            L1Clan[] updated = Arrays.copyOf(matches, matches.length - 1);
            System.arraycopy(matches, i + 1, updated, i, matches.length - i - 1);
            return updated;
        }
        return matches;
    }

    static void blessingChanged(L1Clan clan) {
        synchronized (CLAN_LOCK) {
            CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.updateBlessingLocked(clan);
        }
    }

    private void updateBlessingLocked(L1Clan clan) {
        int id = clan.getClanId();
        if (byId.get(id) != clan) return;
        if (clan.getBless() != 0) activeBlessings.put(id, clan);
        else activeBlessings.remove(id, clan);
    }

    static void changeId(L1Clan clan, int id) {
        synchronized (CLAN_LOCK) {
            if (clan.getClanId() == id) return;
            final CClanRegistry registry = clan.clanRegistry();
            if (registry != null) registry.removeLocked(clan);
            clan.assignClanId(id);
            if (registry != null) registry.storeLocked(clan);
        }
    }

    static void rename(L1Clan clan, String name) {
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

    private void addName(L1Clan clan) {
        final String name = clan.getClanName();
        if (name == null) return;
        final NameMatches matches = byName.get(name);
        if (matches == null) byName.put(name, new NameMatches(clan));
        else matches.add(clan);
    }

    private void removeName(L1Clan clan) {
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
        private volatile L1Clan first;
        // Old ID iteration selected the lowest unsigned ID. Duplicate keys need an ordered bucket.
        private volatile TreeMap<Integer, L1Clan> duplicates;

        private NameMatches(L1Clan clan) {
            first = clan;
        }

        private void add(L1Clan clan) {
            if (duplicates == null) {
                duplicates = new TreeMap<>(Integer::compareUnsigned);
                duplicates.put(first.getClanId(), first);
            }
            duplicates.put(clan.getClanId(), clan);
            if (Integer.compareUnsigned(clan.getClanId(), first.getClanId()) < 0) first = clan;
        }

        private void remove(L1Clan clan) {
            duplicates.remove(clan.getClanId());
            if (first == clan) first = duplicates.firstEntry().getValue();
            if (duplicates.size() == 1) duplicates = null;
        }

        private void replace(L1Clan previous, L1Clan replacement) {
            if (duplicates != null) duplicates.put(replacement.getClanId(), replacement);
            if (first == previous) first = replacement;
        }
    }
}
