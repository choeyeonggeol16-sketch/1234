package l1j.server.server.model.item.drop;

import l1j.server.server.model.HateInfoList;

import java.util.Arrays;
import l1j.server.Config;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMakerDB;
import l1j.server.server.model.CParty;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.Instance.L1EffectInstance;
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
    private L1PcInstance routePrimaryOwner;
    private int[] routeContributors; // used only during synchronous death routing

    private CContributeData(long greatest, int[] allowed, boolean boss,
            boolean hasRouteCandidates, L1PcInstance primaryOwner, int offlinePrimaryId, int[] routeContributors) {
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
    public static L1PcInstance DistributeExperience(L1NpcInstance victim, L1Character lastAttacker) {
        if (lastAttacker == null) return null;
        L1PcInstance pc = GetUserOrMaster(lastAttacker);
        if (pc != null && !pc.isNoPlayerCK() && !pc.isNoPlayerck2() && !pc.isDead()) {
            final HateInfoList.Snapshot hate = victim.GetHateInfoListOrEmpty().CopySnapshot();
            CalcExp.calcExp(pc, victim.getId(), hate, victim.getExp());
            if (victim.isDead()) return pc;
        } else if (lastAttacker instanceof L1EffectInstance) {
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

    public static CContributeData Distribute(L1NpcInstance victim, boolean includeDamage) {
        return victim == null ? null : Distribute(victim, victim.CopyDropContributionSnapshot(), includeDamage);
    }

    public static CContributeData Distribute(L1NpcInstance victim, HateInfoList.Snapshot snapshot, boolean includeDamage) {
        if (victim == null || snapshot == null) return null;
        final int n = snapshot.GetCount();
        if (n == 0) return null;
        if (n == 1) return DistributeSingle(victim, snapshot, includeDamage);
        int[] routeIds = new int[n];
        int routeCount = 0, maxHate = -1;
        L1PcInstance primaryOwner = null;
        int offlinePrimaryId = 0;
        boolean hasRouteCandidates = false;
        final long[] groups = new long[n], totals = new long[n];
        int groupCount = 0, allowedCount = 0;
        int[] allowed = new int[n];
        for (int i = 0; i < n; i++) {
            final Object row = snapshot.GetDropActor(i);
            if (row == null) continue;
            final CLootPlayer.Retired retired = row instanceof CLootPlayer.Retired data ? data : null;
            final boolean offlineInRange = retired != null && WithinRange(retired, victim);
            final int hate = snapshot.GetHateValue(i);
            final boolean route = retired == null ? IsRouteCandidate((L1Character) row, victim, hate)
                    : offlineInRange && retired.mapId() == victim.getMapId() && hate > 0;
            if (route) {
                hasRouteCandidates = true;
                if (row instanceof L1PcInstance pc) routeIds[routeCount++] = pc.getId();
                else if (retired != null) routeIds[routeCount++] = retired.id();
                if (hate > maxHate) {
                    maxHate = hate;
                    primaryOwner = row instanceof L1PcInstance pc ? pc : null;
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
                final L1PcInstance owner = GetUserOrMaster((L1Character) row);
                if (!eligible(owner, victim)) continue;
                ownerId = owner.getId();
                party = owner.getParty();
            }
            final long group = party == null ? Integer.toUnsignedLong(ownerId) : -party.GetLootIdentity();
            if (group == 0) continue;
            int index = 0;
            while (index < groupCount && groups[index] != group) index++;
            if (index == groupCount) {
                groups[index] = group;
                groupCount++;
                if (party != null) {
                    for (L1PcInstance member : party.getList()) {
                        if (!eligible(member, victim) || member.getParty() != party) continue;
                        if (allowedCount == allowed.length) allowed = Arrays.copyOf(allowed, allowed.length * 2);
                        allowed[allowedCount++] = member.getId();
                    }
                }
            }
            totals[index] += amount;
            if (allowedCount == allowed.length) allowed = Arrays.copyOf(allowed, allowed.length * 2);
            allowed[allowedCount++] = ownerId;
        }
        if (groupCount == 0 && !hasRouteCandidates) return null;
        int best = 0;
        for (int i = 1; i < groupCount; i++) {
            if (totals[i] > totals[best] || (totals[i] == totals[best] && groups[i] < groups[best])) best = i;
        }
        Arrays.sort(allowed, 0, allowedCount);
        int unique = 0;
        for (int i = 0; i < allowedCount; i++) {
            if (unique == 0 || allowed[i] != allowed[unique - 1]) allowed[unique++] = allowed[i];
        }
        Arrays.sort(routeIds, 0, routeCount);
        return new CContributeData(groupCount == 0 ? 0L : groups[best], Arrays.copyOf(allowed, unique),
                groupCount != 0 && CBossNpcMakerDB.isBossTemplate(victim.getNpcId()),
                hasRouteCandidates, primaryOwner, offlinePrimaryId, Arrays.copyOf(routeIds, routeCount));
    }

    private static boolean IsRouteCandidate(L1Character actor, L1NpcInstance victim, int hate) {
        return hate > 0
                && !(Config.AUTO_LOOT == 0 && (actor instanceof L1SummonInstance || actor instanceof L1CompanionInstance))
                && actor.getMapId() == victim.getMapId()
                && actor.getTileLineDistance(victim) <= Config.PARTY_LOOT_RANGE;
    }

    private static boolean WithinRange(CLootPlayer.Retired player, L1NpcInstance victim) {
        return Point.tileLineDistance(player.x(), player.y(), victim.getX(), victim.getY())
                <= Config.PARTY_LOOT_RANGE;
    }

    /** Common one-attacker kill: no temporary group/totals arrays. Preserve
     * route eligibility, owner eligibility and party membership checks. */
    private static CContributeData DistributeSingle(L1NpcInstance victim,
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
        final L1Character actor = (L1Character) row;
        if (actor == null) return null;
        final boolean route = IsRouteCandidate(actor, victim, snapshot.GetHateValue(0));
        final L1PcInstance primary = route && actor instanceof L1PcInstance pc ? pc : null;
        final int routeId = primary == null ? 0 : primary.getId();
        long group = 0;
        int[] allowed = EMPTY_IDS;
        if (includeDamage && snapshot.GetTemp(0) > 0) {
            final L1PcInstance owner = GetUserOrMaster(actor);
            if (eligible(owner, victim)) {
                final CParty party = owner.getParty();
                group = party == null ? Integer.toUnsignedLong(owner.getId()) : -party.GetLootIdentity();
                if (group != 0) {
                    if (party == null) {
                        allowed = new int[] { owner.getId() };
                    } else {
                        // One stable roster view, just as in the multi-actor path.
                        int[] ids = new int[1];
                        int count = 0;
                        for (L1PcInstance member : party.getList()) {
                            if (!eligible(member, victim) || member.getParty() != party) continue;
                            if (count == ids.length) ids = Arrays.copyOf(ids, ids.length * 2);
                            ids[count++] = member.getId();
                        }
                        if (count == ids.length) ids = Arrays.copyOf(ids, ids.length * 2);
                        ids[count++] = owner.getId();
                        Arrays.sort(ids, 0, count);
                        int unique = 0;
                        for (int i = 0; i < count; i++) {
                            if (unique == 0 || ids[i] != ids[unique - 1]) ids[unique++] = ids[i];
                        }
                        allowed = unique == ids.length ? ids : Arrays.copyOf(ids, unique);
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

    public L1PcInstance GetPrimaryOwner(L1PcInstance fallback) {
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

    private static boolean eligible(L1PcInstance pc, L1NpcInstance victim) {
        return pc != null && pc.getMapId() == victim.getMap().getId()
                && pc.getTileLineDistance(victim) <= Config.PARTY_LOOT_RANGE;
    }

    public static L1PcInstance GetUserOrMaster(L1Character creature) {
        if (creature instanceof L1PcInstance pc) return pc;
        if (creature instanceof L1CompanionInstance companion) return companion.get_master();
        if (creature instanceof L1SummonInstance summon) {
            final L1Character master = summon.getMaster();
            return master instanceof L1PcInstance pc ? pc : null;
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
    public void AddTimer(L1ItemInstance item) {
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
        CIOThreadCallback.getInstance().scheduleItemTimer(item, L1ItemInstance.TIMER_CONTRIBUTE_EXPIRE,
                dropTimerToken, remaining / 1_000_000L + 1L);
    }

    public boolean IsTimerCurrent(int token) {
        return token != 0 && token == dropTimerToken;
    }

    public void TimerExpired(L1ItemInstance item, int token) {
        if (!IsTimerCurrent(token) || item.GetContributeData() != this) return;
        // Recheck against monotonic time. If the wheel woke early, schedule
        // only the remainder of the original window.
        AddTimer(item);
    }

    public boolean PickableIn5Sec(L1Character creature) {
        final L1PcInstance pc = GetUserOrMaster(creature);
        if (pc == null) return false;
        if (greatestContributor == Integer.toUnsignedLong(pc.getId())) return true;
        final CParty party = pc.getParty();
        return party != null && greatestContributor == -party.GetLootIdentity();
    }

    public boolean PickableIn15Sec(L1Character creature) {
        final L1PcInstance pc = GetUserOrMaster(creature);
        return pc != null && Arrays.binarySearch(contributors, pc.getId()) >= 0;
    }

    public boolean TryPickItem(L1Character creature, long now) {
        final long start = droppedTick;
        if (start == 0L) return false;
        final long elapsed = now - start - extensionSeconds * SECOND;
        if (elapsed > 15L * SECOND) return true;
        return elapsed > 5L * SECOND ? PickableIn15Sec(creature) : PickableIn5Sec(creature);
    }
}
