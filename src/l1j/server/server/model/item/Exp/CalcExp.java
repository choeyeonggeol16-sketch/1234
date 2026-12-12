package l1j.server.server.model.item.Exp;

import java.util.Arrays;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.HateInfoList;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.item.drop.CContributeData;

/** Hunting rewards. Loot ownership continues to use the separate damage snapshot. */
public final class CalcExp {
    public static final int MAX_EXP = ExpTable.getExpByLevel(100) - 1;
    private static final ThreadLocal<ContributeTargets> TARGETS = ThreadLocal.withInitial(ContributeTargets::new);

    private CalcExp() {}

    public static void AddExp(L1PcInstance pc, int exp, int lawful) {
        if (Config.STANDBY_SERVER || exp <= 0 || !CParty.CanGetExpSp(pc)) return;
        pc.addLawful((int) ((long) lawful * (long) Config.RATE_LAWFUL) * -1);
        final int earned = ExpGainCalculator.calcAddExpAndApplySideEffects(pc, exp);
        if (earned <= 0) return;
        final L1CompanionInstance companion = pc.get_companion();
        if (companion != null) companion.update_exp((int) (earned * CompanionSettings.EXP_BY_MASTER_EXP));
        pc.ExpInc(earned, true);
    }

    /** 클라우디아 경험치 지급용 */
    public static void AddExp(L1PcInstance pc, int exp) {
        if (pc == null || Config.STANDBY_SERVER || pc.isDead() || exp <= 0) return;
        final int maxLevel = Config.LIMITLEVEL;
        if (pc.getLevel() > maxLevel) return;
        final int max = ExpTable.getExpByLevel(maxLevel + 1);
        if ((long) max <= (long) pc.getExp() + exp) {
            pc.setExp(max - 1);
            pc.onChangeExp();
        } else {
            pc.addExp(exp);
        }
    }

    public static void calcExp(L1PcInstance killerPc, int targetId, HateInfoList.Snapshot snapshot, int baseExp) {
        if (killerPc == null || baseExp <= 0 || snapshot == null || snapshot.GetCount() == 0) return;
        if (!(CWorld.getInstance().findObject(targetId) instanceof L1NpcInstance npc)
                || npc instanceof L1SummonInstance) return;

        if (killerPc.getLevel() < 10) {
            if (!CParty.CanGetExpSp(killerPc)) return;
            killerPc.addLawful((int) ((long) npc.getLawful() * (long) Config.RATE_LAWFUL) * -1);
            double penalty = ExpTable.getPenaltyRate(killerPc.getLevel());
            int gain = (int) (baseExp * penalty * Config.RATE_XP_CLAUDIA);
            if (killerPc.getLevel() < 5) gain *= 5;
            if (gain > 0) killerPc.addExp(gain);
            return;
        }

        // A level-up callback can itself award EXP. Use the same calculation with independent scratch.
        ContributeTargets targets = TARGETS.get();
        if (targets.busy) targets = new ContributeTargets();
        targets.busy = true;
        try {
            targets.Distribute(killerPc, npc, snapshot, baseExp);
        } finally {
            targets.Clear();
        }
    }

    private static final class ContributeTargets {
        private static final int INITIAL = 8;
        private static final int CREDITED_SUMMON = 7320000;
        private boolean busy;
        private int count;
        private long totalHate, totalLawfulHate;
        private L1PcInstance[] owners = new L1PcInstance[INITIAL];
        private long[] direct = new long[INITIAL], summons = new long[INITIAL], credited = new long[INITIAL];
        private int[] index = new int[INITIAL * 2];
        private L1PcInstance[] members = new L1PcInstance[INITIAL];
        private long[] levelSquares = new long[INITIAL];
        private int[] contributions = new int[INITIAL];

        private void Clear() {
            Arrays.fill(owners, 0, count, null);
            Arrays.fill(index, 0);
            Arrays.fill(members, null);
            count = 0;
            totalHate = totalLawfulHate = 0;
            busy = false;
        }

        private void Reserve(int size) {
            if (size <= owners.length) return;
            int capacity = Integer.highestOneBit(size - 1) << 1;
            owners = new L1PcInstance[capacity];
            direct = new long[capacity];
            summons = new long[capacity];
            credited = new long[capacity];
            index = new int[capacity * 2];
        }

        // Identity comparison keeps a replacement session separate from an old combat entry.
        // Zero is an empty bucket, positive indices point to the first occurrence in snapshot order.
        private int GetContributor(L1PcInstance owner) {
            final int mask = index.length - 1;
            int slot = (owner.getId() * 0x9e3779b9) >>> Integer.numberOfLeadingZeros(mask);
            while (index[slot] != 0) {
                int i = index[slot] - 1;
                if (owners[i] == owner) return i;
                slot = (slot + 1) & mask;
            }
            int i = count++;
            index[slot] = i + 1;
            owners[i] = owner;
            direct[i] = summons[i] = credited[i] = 0;
            return i;
        }

        private void GetContributeInfos(HateInfoList.Snapshot snapshot) {
            Reserve(snapshot.GetCount());
            for (int i = 0; i < snapshot.GetCount(); i++) {
                final var actor = snapshot.GetCreature(i);
                final int hate = snapshot.GetHateValue(i);
                if (actor == null || hate <= 0) continue;
                final var owner = CContributeData.GetUserOrMaster(actor);
                // Companion combat has always been credited to its master. Ordinary summons
                // contribute to the pool but do not grant their share to the owner.
                if (actor instanceof L1CompanionInstance && owner != null) {
                    if (!CParty.CanGetExpSp(owner)) continue;
                } else if (actor.isDead() || (owner != null && !CParty.CanGetExpSp(owner))) {
                    continue;
                }
                totalHate += hate;
                if (owner == null) continue;
                final int slot = GetContributor(owner);
                if (actor instanceof L1SummonInstance summon) {
                    summons[slot] += hate;
                    if (summon.getNpcTemplate() != null && summon.getNpcTemplate().get_npcId() == CREDITED_SUMMON)
                        credited[slot] += hate;
                } else {
                    direct[slot] += hate;
                    totalLawfulHate += hate;
                }
            }
        }

        private void Distribute(L1PcInstance killer, L1NpcInstance npc, HateInfoList.Snapshot snapshot, int exp) {
            GetContributeInfos(snapshot);
            if (totalHate <= 0) return;
            if (CParty.CanGetExpSp(killer)) killer.addContribution(npc.getLevel() / 10);
            final int lawful = npc.getLawful();
            final CParty party = killer.getParty();
            if (party != null) {
                final CParty.Roster roster = party.GetAllMember();
                final int size = roster.GetMemberCount();
                if (members.length < size) {
                    members = new L1PcInstance[size];
                    levelSquares = new long[size];
                    contributions = new int[size];
                }
                final int eligible = party.GetAllMemberWhoCanGetExpSp(roster, killer, members);
                if (eligible > 1) {
                    ArrangePartyContribute(killer, party, roster, eligible, exp, lawful);
                    return;
                }
            }
            for (int i = 0; i < count; i++)
                DistributeToOneContributor(i, direct[i] + credited[i], exp, lawful);
        }

        private void DistributeToOneContributor(int i, long weight, int exp, int lawful) {
            if (weight <= 0) return;
            // Credited summons add EXP only. The lawful pool counts PC and companion hits.
            AddExp(owners[i], Share(exp, weight, totalHate), Share(lawful, direct[i], totalLawfulHate));
        }

        private void ArrangePartyContribute(L1PcInstance viewer, CParty party, CParty.Roster roster,
                int eligible, int exp, int lawful) {
            long levels = 0;
            double bonus = 0.0;
            double crownBonus = 0.0;
            for (int slot = 0; slot < eligible; slot++) {
                L1PcInstance member = members[slot];
                long level = member.getLevel();
                levelSquares[slot] = level * level;
                levels += levelSquares[slot];
                contributions[slot] = -1;
                bonus += 0.04;
                if (member == roster.GetLeader() && member.isCrown()) crownBonus = 0.059;
            }

            long partyHate = 0, partyLawfulHate = 0;
            for (int i = 0; i < count; i++) {
                if (!roster.IsMember(owners[i])) {
                    // In party mode the legacy non-party path only credits direct hits.
                    DistributeToOneContributor(i, direct[i], exp, lawful);
                    continue;
                }
                partyHate += direct[i] + summons[i];
                partyLawfulHate += direct[i];
                for (int slot = 0; slot < eligible; slot++) {
                    if (members[slot] == owners[i]) {
                        contributions[slot] = i;
                        break;
                    }
                }
            }
            if (levels <= 0 || partyHate <= 0) return;
            int pool = (int) (Share(exp, partyHate, totalHate) * (0.5 + bonus + crownBonus));
            if (Config.IS_PARTY_EXP) {
                double rate = Config.ADD_PARTY_EXP;
                if (!Double.isFinite(rate) || rate <= 0) return;
                // Correct a one-ULP decimal multiplication error (5800 * 1.15), then truncate.
                pool = (int) Math.nextUp(pool * rate);
            }
            final int partyLawful = Share(lawful, partyLawfulHate, totalLawfulHate);
            for (int slot = 0; slot < eligible; slot++) {
                final double ratio = (double) levelSquares[slot] / levels;
                int gain = (int) (pool * ratio);
                int i = contributions[slot];
                if (i >= 0) gain = Share(gain, direct[i] + credited[i], direct[i] + summons[i]);
                if (gain > 0 && party.CanGetExpSp(roster, viewer, members[slot]))
                    AddExp(members[slot], gain, (int) (partyLawful * ratio));
            }
        }

        private static int Share(int value, long part, long total) {
            if (total <= 0 || part <= 0 || value == 0) return 0;
            if (part == total) return value;
            // The sum of several positive int contributions can exceed one int.
            if (part <= Long.MAX_VALUE / Math.abs((long) value)) return (int) (part * value / total);
            return (int) (value * ((double) part / total));
        }
    }
}
