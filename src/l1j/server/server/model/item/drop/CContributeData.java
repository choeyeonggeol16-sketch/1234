package l1j.server.server.model.item.drop;

import l1j.server.server.model.HateInfoList;

import java.util.Arrays;
import java.util.List;
import l1j.server.Config;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMakerDB;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.item.Exp.CalcExp;
import l1j.server.server.types.Point;

/** Shared per-death contribution data. Only the temporary routing phase retains a PC reference. */
public final class CContributeData {
    private static final long SECOND = 1_000_000_000L;
    private static final int[] EMPTY_IDS = new int[0];
    private final long greatestContributor;
    private final int[] contributors;
    private final int extensionSeconds;
    private volatile int dropTimerToken;
    private volatile long droppedTick;
    private final boolean hasRouteCandidates;
    private int offlinePrimaryId;
    private User routePrimaryOwner;
    private int[] routeContributors; // used only during synchronous death routing

    private CContributeData(long greatest, int[] allowed, boolean boss,
            boolean hasRouteCandidates, User primaryOwner, int offlinePrimaryId, int[] routeContributors) {
        this.hasRouteCandidates = hasRouteCandidates;
        this.routePrimaryOwner = primaryOwner;
        this.offlinePrimaryId = offlinePrimaryId;
        this.routeContributors = routeContributors;
        greatestContributor = greatest;
        contributors = allowed;
        extensionSeconds = boss ? 300 : 0;
    }

    /** Monster XP phase. Keep its original hate metric, owner rules and effect
     * fallback; item rights use actual damage and are sampled later. */
    public static User DistributeExperience(CNPC victim, CCreature lastAttacker) {
        if (lastAttacker == null) return null;
        User pc = GetUserOrMaster(lastAttacker);
        if (pc != null && !pc.isNoPlayerCK() && !pc.isNoPlayerck2() && !pc.isDead()) {
            final HateInfoList.Snapshot hate = victim.GetHateInfoListOrEmpty().CopySnapshot();
            CalcExp.calcExp(pc, victim.getId(), hate, victim.getExp());
            if (victim.isDead()) return pc;
        } else if (lastAttacker instanceof CEffect) {
            final HateInfoList.Snapshot hate = victim.GetHateInfoListOrEmpty().CopySnapshot();
            if (hate.GetCount() != 0) {
                int maxHate = 0;
                for (int i = hate.GetCount() - 1; i >= 0; i--) {
                    if (maxHate < hate.GetHateValue(i)) {
                        maxHate = hate.GetHateValue(i);
                        lastAttacker = hate.GetCreature(i);
                    }
                }
                pc = GetUserOrMaster(lastAttacker);
                CalcExp.calcExp(pc, victim.getId(), hate, victim.getExp());
                if (victim.isDead()) return pc;
            }
        }
        return null;
    }

    public static CContributeData Distribute(CNPC victim, boolean includeDamage) {
        return victim == null ? null : Distribute(victim, victim.CopyDropContributionSnapshot(), includeDamage);
    }

    public static CContributeData Distribute(CNPC victim, HateInfoList.Snapshot snapshot, boolean includeDamage) {
        if (victim == null || snapshot == null) return null;
        final int n = snapshot.GetCount();
        if (n == 0) return null;
        if (n == 1) return DistributeSingle(victim, snapshot, includeDamage);
        int[] routeIds = EMPTY_IDS;
        int routeCount = 0, maxHate = -1;
        User primaryOwner = null;
        int offlinePrimaryId = 0;
        boolean hasRouteCandidates = false;
        // Routing can be requested without damage credit. Allocate each lane
        // only once an eligible contributor for that lane actually appears.
        long[] contributions = null;
        long greatest = 0, bestDamage = 0;
        int allowedCount = 0;
        int[] allowed = EMPTY_IDS;
        for (int i = 0; i < n; i++) {
            final Object row = snapshot.GetDropActor(i);
            if (row == null) continue;
            final CLootPlayer.Retired retired = row instanceof CLootPlayer.Retired data ? data : null;
            final boolean offlineInRange = retired != null && WithinRange(retired, victim);
            final int hate = snapshot.GetHateValue(i);
            final boolean route = retired == null ? IsRouteCandidate((CCreature) row, victim, hate)
                    : offlineInRange && retired.mapId() == victim.getMapId() && hate > 0;
            if (route) {
                hasRouteCandidates = true;
                if (row instanceof User || retired != null) {
                    if (routeIds.length == 0) routeIds = new int[n];
                    routeIds[routeCount++] = retired != null ? retired.id() : ((User) row).getId();
                }
                if (hate > maxHate) {
                    maxHate = hate;
                    primaryOwner = row instanceof User pc ? pc : null;
                    offlinePrimaryId = retired == null ? 0 : retired.id();
                }
            }
            if (!includeDamage) continue;
            final int amount = snapshot.GetTemp(i);
            if (amount <= 0) continue;
            final int ownerId;
            final CParty party;
            if (retired != null) {
                if (!offlineInRange || retired.mapId() != victim.getMap().getId()) continue;
                ownerId = retired.id();
                party = null;
            } else {
                final User owner = GetUserOrMaster((CCreature) row);
                if (!eligible(owner, victim)) continue;
                ownerId = owner.getId();
                party = owner.getParty();
            }
            final long group = party == null ? Integer.toUnsignedLong(ownerId) : -party.GetLootIdentity();
            if (group == 0) continue;
            if (contributions == null) {
                // At most one new group per row. Reserve slack for large fights.
                contributions = new long[Math.multiplyExact(2, n + (n >>> 3))];
                allowed = new int[n];
            }
            int slot = contributionSlot(contributions, group);
            if (contributions[slot] == 0) {
                contributions[slot] = group;
                if (party != null) {
                    var members = party.getList();
                    allowed = reserve(allowed, allowedCount + members.size() + 1);
                    allowedCount = ArrangePartyContribute(members, party, victim, allowed, allowedCount);
                }
            }
            // Only positive damage reaches this point, so the leader can be
            // maintained incrementally. Equal totals use RKern's signed group ID.
            contributions[slot + 1] += amount;
            long total = contributions[slot + 1];
            if (total > bestDamage || (total == bestDamage && group < greatest)) {
                bestDamage = total;
                greatest = group;
            }
            allowed = reserve(allowed, allowedCount + 1);
            allowed[allowedCount++] = ownerId;
        }
        if (greatest == 0 && !hasRouteCandidates) return null;
        int[] contributors = sortedUnique(allowed, allowedCount);
        Arrays.sort(routeIds, 0, routeCount);
        int[] routes = Arrays.equals(contributors, 0, contributors.length, routeIds, 0, routeCount)
                ? contributors : trim(routeIds, routeCount);
        return new CContributeData(greatest, contributors,
                greatest != 0 && CBossNpcMakerDB.isBossTemplate(victim.getNpcId()),
                hasRouteCandidates, primaryOwner, offlinePrimaryId, routes);
    }

    // Temporary [group, damage] pairs. Positive IDs identify players, negative
    // IDs identify parties. Zero is never eligible and denotes an unused pair.
    private static int contributionSlot(long[] table, long group) {
        int hash = Long.hashCode(group) * 0x9e3779b9;
        int slot = 2 * (((hash ^ (hash >>> 16)) & Integer.MAX_VALUE) % (table.length / 2));
        while (table[slot] != 0 && table[slot] != group) {
            slot += 2;
            if (slot == table.length) slot = 0;
        }
        return slot;
    }

    private static int ArrangePartyContribute(List<User> members, CParty party,
            CNPC victim, int[] allowed, int count) {
        for (User member : members) {
            if (eligible(member, victim) && member.getParty() == party) allowed[count++] = member.getId();
        }
        return count;
    }

    private static int[] reserve(int[] ids, int required) {
        return required <= ids.length ? ids : Arrays.copyOf(ids, Math.max(required, ids.length * 2));
    }

    private static int[] sortedUnique(int[] ids, int count) {
        Arrays.sort(ids, 0, count);
        int unique = 0;
        for (int i = 0; i < count; i++) {
            if (unique == 0 || ids[i] != ids[unique - 1]) ids[unique++] = ids[i];
        }
        return trim(ids, unique);
    }

    private static int[] trim(int[] ids, int count) {
        return count == 0 ? EMPTY_IDS : count == ids.length ? ids : Arrays.copyOf(ids, count);
    }

    private static boolean IsRouteCandidate(CCreature actor, CNPC victim, int hate) {
        return hate > 0
                && !(Config.AUTO_LOOT == 0 && (actor instanceof CSummon || actor instanceof CPet))
                && actor.getMapId() == victim.getMapId()
                && actor.getTileLineDistance(victim) <= Config.PARTY_LOOT_RANGE;
    }

    private static boolean WithinRange(CLootPlayer.Retired player, CNPC victim) {
        return Point.tileLineDistance(player.x(), player.y(), victim.getX(), victim.getY())
                <= Config.PARTY_LOOT_RANGE;
    }

    /** Common one-attacker kill: no temporary group/totals arrays. Preserve
     * route eligibility, owner eligibility and party membership checks. */
    private static CContributeData DistributeSingle(CNPC victim,
            HateInfoList.Snapshot snapshot, boolean includeDamage) {
        final Object row = snapshot.GetDropActor(0);
        if (row instanceof CLootPlayer.Retired retired) {
            if (!WithinRange(retired, victim)) return null;
            final boolean route = retired.mapId() == victim.getMapId() && snapshot.GetHateValue(0) > 0;
            final long group = includeDamage && retired.mapId() == victim.getMap().getId() && snapshot.GetTemp(0) > 0
                    ? Integer.toUnsignedLong(retired.id()) : 0L;
            if (group == 0 && !route) return null;
            final int[] ids = { retired.id() };
            return new CContributeData(group, group != 0 ? ids : EMPTY_IDS,
                    group != 0 && CBossNpcMakerDB.isBossTemplate(victim.getNpcId()),
                    route, null, route ? retired.id() : 0, route ? ids : EMPTY_IDS);
        }
        final CCreature actor = (CCreature) row;
        if (actor == null) return null;
        final boolean route = IsRouteCandidate(actor, victim, snapshot.GetHateValue(0));
        final User primary = route && actor instanceof User pc ? pc : null;
        final int routeId = primary == null ? 0 : primary.getId();
        long group = 0;
        int[] allowed = EMPTY_IDS;
        if (includeDamage && snapshot.GetTemp(0) > 0) {
            final User owner = GetUserOrMaster(actor);
            if (eligible(owner, victim)) {
                final CParty party = owner.getParty();
                group = party == null ? Integer.toUnsignedLong(owner.getId()) : -party.GetLootIdentity();
                if (group != 0) {
                    if (party == null) {
                        allowed = new int[] { owner.getId() };
                    } else {
                        var members = party.getList();
                        int[] ids = new int[members.size() + 1];
                        int count = ArrangePartyContribute(members, party, victim, ids, 0);
                        ids[count++] = owner.getId();
                        allowed = sortedUnique(ids, count);
                    }
                }
            }
        }
        if (group == 0 && !route) return null;
        final int[] routeIds = primary == null ? EMPTY_IDS
                : allowed.length == 1 && allowed[0] == routeId ? allowed : new int[] { routeId };
        return new CContributeData(group, allowed,
                group != 0 && CBossNpcMakerDB.isBossTemplate(victim.getNpcId()), route, primary, 0, routeIds);
    }

    public boolean HasGroundPriority() { return greatestContributor != 0L; }
    public boolean HasRouteCandidates() { return hasRouteCandidates; }

    public int GetOfflinePrimaryId() { return offlinePrimaryId; }

    public User GetPrimaryOwner(User fallback) {
        // Ground rights stay with the previous contributor while its session is closed.
        if (offlinePrimaryId != 0) return null;
        return routePrimaryOwner != null ? routePrimaryOwner : fallback;
    }

    public boolean IsRouteContributor(int id) {
        final int[] ids = routeContributors;
        return ids != null && Arrays.binarySearch(ids, id) >= 0;
    }

    /** Ground items require only the immutable permission IDs after routing. */
    public void FinishRouting() {
        routeContributors = null;
        routePrimaryOwner = null;
        offlinePrimaryId = 0;
    }

    private static boolean eligible(User pc, CNPC victim) {
        return pc != null && pc.getMapId() == victim.getMap().getId()
                && pc.getTileLineDistance(victim) <= Config.PARTY_LOOT_RANGE;
    }

    public static User GetUserOrMaster(CCreature creature) {
        if (creature instanceof User pc) return pc;
        if (creature instanceof CPet companion) return companion.get_master();
        if (creature instanceof CSummon summon) {
            final CCreature master = summon.getMaster();
            return master instanceof User pc ? pc : null;
        }
        return null;
    }

    public synchronized void StartDropPeriod() {
        if (droppedTick == 0L) {
            final long now = System.nanoTime();
            droppedTick = now == 0L ? 1L : now;
        }
    }

    public boolean IsExpired(long now) {
        final long start = droppedTick;
        return start != 0L && now - start > (extensionSeconds + 15L) * SECOND;
    }

    /** Only ground items arm a timer. One token identifies this death even
     * when the item is split or re-published after a failed transfer. */
    public void AddTimer(CItem item) {
        final long start = droppedTick;
        if (start == 0L) return;
        final long remaining = (extensionSeconds + 15L) * SECOND - (System.nanoTime() - start);
        if (remaining < 0L) {
            item.ReleaseContributeData(this);
            return;
        }
        if (dropTimerToken == 0) {
            synchronized (this) {
                if (dropTimerToken == 0) dropTimerToken = CIOThreadCallback.nextItemTimerToken();
            }
        }
        // The permission window includes the exact final nanosecond.
        // Shutdown may refuse this cleanup. Pickup and merging still check
        // time directly, so timer admission never decides loot eligibility.
        CIOThreadCallback.getInstance().scheduleItemTimer(item, CItem.TIMER_CONTRIBUTE_EXPIRE,
                dropTimerToken, remaining / 1_000_000L + 1L);
    }

    public boolean IsTimerCurrent(int token) {
        return token != 0 && token == dropTimerToken;
    }

    public void TimerExpired(CItem item, int token) {
        if (!IsTimerCurrent(token) || item.GetContributeData() != this) return;
        // Recheck against monotonic time. If the wheel woke early, schedule
        // only the remainder of the original window.
        AddTimer(item);
    }

    public boolean PickableIn5Sec(CCreature creature) {
        final User pc = GetUserOrMaster(creature);
        if (pc == null) return false;
        if (greatestContributor == Integer.toUnsignedLong(pc.getId())) return true;
        final CParty party = pc.getParty();
        return party != null && greatestContributor == -party.GetLootIdentity();
    }

    public boolean PickableIn15Sec(CCreature creature) {
        final User pc = GetUserOrMaster(creature);
        return pc != null && Arrays.binarySearch(contributors, pc.getId()) >= 0;
    }

    public boolean TryPickItem(CCreature creature, long now) {
        final long start = droppedTick;
        if (start == 0L) return false;
        final long elapsed = now - start - extensionSeconds * SECOND;
        if (elapsed > 15L * SECOND) return true;
        return elapsed > 5L * SECOND ? PickableIn15Sec(creature) : PickableIn5Sec(creature);
    }
}
