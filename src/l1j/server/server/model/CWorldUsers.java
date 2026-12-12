package l1j.server.server.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.town.CResidenceSettlement;

/** Online users by character name and the other characters on their account. */
final class CWorldUsers {
    record OnlineClanPlayers(long revision, L1PcInstance[] players) {}
    private static final OnlineClanPlayers NO_CLAN_PLAYERS = new OnlineClanPlayers(0L, new L1PcInstance[0]);
    private static final java.util.concurrent.atomic.AtomicLong CLAN_REVISION = new java.util.concurrent.atomic.AtomicLong();

    private static final class Keys {
        String name;
        String account;
        CUserSocket countedSocket;
        int onlineClan;
    }

    private final ConcurrentHashMap<String, L1PcInstance> byName = new ConcurrentHashMap<>(8192);
    private final Collection<L1PcInstance> online = Collections.unmodifiableCollection(byName.values());
    private final ConcurrentSkipListMap<String, L1PcInstance[]> byAccount =
            new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);
    // Writers also need the keys from before an in-place rename or account change.
    // Indexed reads never acquire this monitor or call into the world under it.
    private final java.util.Set<L1PcInstance> residents = ConcurrentHashMap.newKeySet();
    private final Collection<L1PcInstance> residentView = Collections.unmodifiableSet(residents);
    private final HashSet<L1PcInstance> gms = new HashSet<>();
    private volatile List<L1PcInstance> gmAudience = List.of();
    private final ConcurrentHashMap<Integer, OnlineClanPlayers> clanPlayers = new ConcurrentHashMap<>();
    private final IdentityHashMap<L1PcInstance, Keys> keys = new IdentityHashMap<>();
    private final IdentityHashMap<CUserSocket, Integer> countedSockets = new IdentityHashMap<>();
    private volatile int connectedCount;

    Collection<L1PcInstance> online() {
        return online;
    }

    Collection<L1PcInstance> residents() {
        return residentView;
    }

    Collection<L1PcInstance> gms() { return gmAudience; }

    int connectedCount() { return connectedCount; }

    OnlineClanPlayers clanPlayers(int clanId) {
        return clanPlayers.getOrDefault(clanId, NO_CLAN_PLAYERS);
    }

    synchronized void stateChanged(L1PcInstance pc) {
        final Keys entry = keys.get(pc);
        if (entry != null) publishState(pc, entry, entry.name != null && byName.get(entry.name) == pc, null, 0);
    }

    synchronized void socketDisconnected(CUserSocket socket) {
        final Integer count = countedSockets.remove(socket);
        if (count != null) connectedCount -= count;
    }

    synchronized void townChanged(L1PcInstance pc) {
        Keys entry = keys.get(pc);
        if (entry != null && entry.name != null && byName.get(entry.name) == pc && CResidenceSettlement.isTracked(pc.getHomeTownId()))
            residents.add(pc);
        else
            residents.remove(pc);
    }

    L1PcInstance find(String name) {
        return name == null ? null : byName.get(name.toUpperCase(Locale.ROOT));
    }

    boolean contains(L1PcInstance pc) {
        final String key = pc.getWorldNameKey();
        return key != null && byName.get(key) == pc;
    }

    synchronized void register(L1PcInstance pc) {
        Keys entry = keys.get(pc);
        if (entry == null) {
            entry = new Keys();
            keys.put(pc, entry);
        }
        update(pc, entry, true);
    }

    synchronized void keysChanged(L1PcInstance pc) {
        Keys entry = keys.get(pc);
        if (entry != null) update(pc, entry, false);
    }

    private void update(L1PcInstance pc, Keys entry, boolean registering) {
        String key = pc.getWorldNameKey();
        String account = pc.getAccountName();
        boolean renamed = !Objects.equals(entry.name, key);
        boolean accountChanged = !Objects.equals(entry.account, account);
        if (!registering && !renamed && !accountChanged) return;

        boolean wasOnline = entry.name != null && byName.get(entry.name) == pc;
        if (wasOnline && (renamed || accountChanged)) removeAccount(entry.account, pc);
        if (wasOnline && renamed) {
            byName.remove(entry.name, pc);
            residents.remove(pc);
        }
        entry.name = key;
        entry.account = account;
        if (key == null) {
            publishState(pc, entry, false, null, 0);
            return;
        }
        L1PcInstance displaced = null;
        int connectedDelta = 0;
        if (renamed || registering) {
            displaced = byName.put(key, pc);
            if (displaced != null && displaced != pc) {
                final Keys replaced = keys.get(displaced);
                removeAccount(replaced.account, displaced);
                residents.remove(displaced);
                connectedDelta = updateState(displaced, replaced, false);
            } else {
                displaced = null;
            }
        }
        if ((!wasOnline || renamed || accountChanged) && byName.get(key) == pc) addAccount(account, pc);
        if (CResidenceSettlement.isTracked(pc.getHomeTownId()) && byName.get(key) == pc) residents.add(pc);
        publishState(pc, entry, byName.get(key) == pc, displaced, connectedDelta);
    }

    synchronized void remove(L1PcInstance pc) {
        residents.remove(pc);
        Keys entry = keys.remove(pc);
        if (entry != null && entry.name != null && byName.remove(entry.name, pc)) {
            removeAccount(entry.account, pc);
        }
        if (entry != null) publishState(pc, entry, false, null, 0);
    }

    // Readers of either index see the previous or final state for a name replacement.
    private void publishState(L1PcInstance pc, Keys entry, boolean indexed, L1PcInstance displaced,
            int connectedDelta) {
        final boolean removedGm = displaced != null && gms.remove(displaced);
        final boolean gmChanged = indexed && pc.isGm() ? gms.add(pc) : gms.remove(pc);
        final int delta = connectedDelta + updateState(pc, entry, indexed);
        if (removedGm || gmChanged) gmAudience = List.copyOf(gms);
        if (delta != 0) connectedCount += delta;
    }

    private int updateState(L1PcInstance pc, Keys entry, boolean indexed) {
        int delta = 0;
        final CUserSocket socket = indexed && !pc.isNoPlayerCK() && !pc.isNoPlayerck2()
                ? pc.getNetConnection() : null;
        final CUserSocket connected = socket != null && socket.isConnected() ? socket : null;
        if (entry.countedSocket != connected) {
            final CUserSocket previous = entry.countedSocket;
            if (previous != null) {
                final Integer count = countedSockets.get(previous);
                // A disconnected socket's entire contribution was removed together.
                if (count != null) {
                    if (count == 1) countedSockets.remove(previous);
                    else countedSockets.put(previous, count - 1);
                    delta--;
                }
            }
            entry.countedSocket = connected;
            if (connected != null) {
                countedSockets.put(connected, countedSockets.getOrDefault(connected, 0) + 1);
                delta++;
            }
        }

        final int clan = indexed && pc.getOnlineStatus() == 1 && !pc.isLogoutStarted()
                ? pc.getClanid() : 0;
        if (entry.onlineClan != clan) {
            if (entry.onlineClan != 0) removeClanPlayer(entry.onlineClan, pc);
            entry.onlineClan = clan;
            if (clan != 0) {
                final L1PcInstance[] previous = clanPlayers(clan).players();
                final L1PcInstance[] next = Arrays.copyOf(previous, previous.length + 1);
                next[previous.length] = pc;
                publishClanPlayers(clan, next);
            }
        }
        return delta;
    }

    private void removeClanPlayer(int clan, L1PcInstance pc) {
        final L1PcInstance[] previous = clanPlayers(clan).players();
        for (int i = 0; i < previous.length; i++) {
            if (previous[i] != pc) continue;
            if (previous.length == 1) clanPlayers.remove(clan);
            else {
                final L1PcInstance[] next = Arrays.copyOf(previous, previous.length - 1);
                System.arraycopy(previous, i + 1, next, i, next.length - i);
                publishClanPlayers(clan, next);
            }
            return;
        }
    }

    private void publishClanPlayers(int clan, L1PcInstance[] players) {
        clanPlayers.put(clan, new OnlineClanPlayers(CLAN_REVISION.incrementAndGet(), players));
    }

    private void addAccount(String account, L1PcInstance pc) {
        if (account == null) return;
        L1PcInstance[] members = byAccount.get(account);
        if (members == null) {
            byAccount.put(account, new L1PcInstance[] {pc});
        } else {
            L1PcInstance[] next = Arrays.copyOf(members, members.length + 1);
            next[members.length] = pc;
            byAccount.put(account, next);
        }
    }

    private void removeAccount(String account, L1PcInstance pc) {
        if (account == null) return;
        L1PcInstance[] members = byAccount.get(account);
        if (members == null) return;
        for (int i = 0; i < members.length; i++) {
            if (members[i] != pc) continue;
            if (members.length == 1) {
                byAccount.remove(account);
            } else {
                L1PcInstance[] next = Arrays.copyOf(members, members.length - 1);
                System.arraycopy(members, i + 1, next, i, next.length - i);
                byAccount.put(account, next);
            }
            return;
        }
    }

    boolean hasOtherPrivateShop(L1PcInstance pc) {
        String account = pc.getAccountName();
        L1PcInstance[] members = account == null ? null : byAccount.get(account);
        if (members != null) {
            for (L1PcInstance other : members) {
                if (other.getId() != pc.getId() && account.equalsIgnoreCase(other.getAccountName())
                        && other.isPrivateShop()) return true;
            }
        }
        return false;
    }
}
