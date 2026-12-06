package l1j.server.server.model.npc.action;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;

/** Static selectors narrow the search while the XML load order controls priority. */
public final class NpcActionIndex {
    private record Candidate(int order, L1NpcXmlAction action) {}

    private static final Candidate[] NO_CANDIDATES = new Candidate[0];

    private record NpcCandidates(Candidate[] anyNpc, TIntObjectMap<Candidate[]> exactNpcs,
            Candidate[] firstExactNpc) {
        Candidate[] forNpc(L1NpcInstance npc) {
            if (npc == null || exactNpcs.isEmpty()) return NO_CANDIDATES;
            var template = npc.getNpcTemplate();
            // With no template, the first NPC-specific predicate is still evaluated in XML order.
            if (template == null) return firstExactNpc;
            Candidate[] candidates = exactNpcs.get(template.get_npcId());
            return candidates == null ? NO_CANDIDATES : candidates;
        }
    }

    private static final NpcCandidates EMPTY = new NpcCandidates(NO_CANDIDATES,
            new TIntObjectHashMap<>(0), NO_CANDIDATES);

    private final NpcCandidates anyName;
    private final Map<String, NpcCandidates> exactNames;

    public NpcActionIndex(List<L1NpcAction> actions) {
        var wildcard = new NpcCandidatesBuilder();
        var builders = new HashMap<String, NpcCandidatesBuilder>();
        for (int i = 0; i < actions.size(); i++) {
            var action = (L1NpcXmlAction) actions.get(i);
            String name = action.indexedName();
            var builder = name == null ? wildcard : builders.computeIfAbsent(name, ignored -> new NpcCandidatesBuilder());
            builder.add(new Candidate(i, action));
        }
        anyName = wildcard.build();
        var names = new HashMap<String, NpcCandidates>(builders.size());
        builders.forEach((name, builder) -> names.put(name, builder.build()));
        exactNames = Map.copyOf(names);
    }

    public L1NpcAction firstAccepted(String name, L1PcInstance pc, CWorldObject obj) {
        var named = name == null ? EMPTY : exactNames.getOrDefault(name, EMPTY);
        var npc = obj instanceof L1NpcInstance target ? target : null;
        return firstAccepted(name, pc, obj, named.forNpc(npc), named.anyNpc(), anyName.forNpc(npc), anyName.anyNpc());
    }

    private static L1NpcAction firstAccepted(String name, L1PcInstance pc, CWorldObject obj,
            Candidate[] namedNpc, Candidate[] namedAnyNpc, Candidate[] anyNameNpc, Candidate[] anyNameAnyNpc) {
        int i = 0, j = 0, k = 0, l = 0;
        // Wildcards may have higher priority than exact matches. Merge the four ordered subsets.
        for (;;) {
            Candidate a = next(namedNpc, i);
            Candidate b = next(namedAnyNpc, j);
            Candidate c = next(anyNameNpc, k);
            Candidate d = next(anyNameAnyNpc, l);
            Candidate candidate = earlier(earlier(a, b), earlier(c, d));
            if (candidate == null) return null;
            if (candidate.action().acceptsRequest(name, pc, obj)) return candidate.action();
            if (candidate == a) i++;
            else if (candidate == b) j++;
            else if (candidate == c) k++;
            else l++;
        }
    }

    private static Candidate next(Candidate[] candidates, int index) {
        return index < candidates.length ? candidates[index] : null;
    }

    private static Candidate earlier(Candidate a, Candidate b) {
        return b == null || (a != null && a.order() < b.order()) ? a : b;
    }

    private static final class NpcCandidatesBuilder {
        private final List<Candidate> anyNpc = new ArrayList<>();
        private final TIntObjectMap<List<Candidate>> exactNpcs = new TIntObjectHashMap<>();
        private Candidate firstExactNpc;

        void add(Candidate candidate) {
            L1NpcXmlAction action = candidate.action();
            int count = action.indexedNpcCount();
            if (count == 0) {
                anyNpc.add(candidate);
                return;
            }
            if (firstExactNpc == null) firstExactNpc = candidate;
            for (int i = 0; i < count; i++) {
                int id = action.indexedNpcId(i);
                if (i > 0 && id == action.indexedNpcId(i - 1)) continue;
                List<Candidate> candidates = exactNpcs.get(id);
                if (candidates == null) {
                    candidates = new ArrayList<>();
                    exactNpcs.put(id, candidates);
                }
                candidates.add(candidate);
            }
        }

        NpcCandidates build() {
            if (anyNpc.isEmpty() && exactNpcs.isEmpty()) return EMPTY;
            TIntObjectMap<Candidate[]> exact = new TIntObjectHashMap<>(exactNpcs.size());
            exactNpcs.forEachEntry((id, candidates) -> {
                exact.put(id, candidates.toArray(Candidate[]::new));
                return true;
            });
            return new NpcCandidates(anyNpc.isEmpty() ? NO_CANDIDATES : anyNpc.toArray(Candidate[]::new),
                    exact, firstExactNpc == null ? NO_CANDIDATES : new Candidate[] { firstExactNpc });
        }
    }
}
