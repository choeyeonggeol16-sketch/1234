package l1j.server.server.model.world.event;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.action.listener.ActionListenerLoader;
import l1j.server.server.model.character.action.listener.npc.TeleporterActionListener;

/** Builds one field event for all NPC routes to the same destination. */
public final class CFieldCycleSystem {
    private static final int[] INIT_NPCS = {70086, 77103, 77108, 7320148, 7320177,
            7320179, 7320183, 7320190, 50000020};
    private volatile static int initialOpen;

    private CFieldCycleSystem() {}

    public static void LoadInitialOpen(Properties settings) {
        int flags = 0;
        for (int i = 0; i < INIT_NPCS.length; i++) {
            if (Integer.parseInt(settings.getProperty("rodun0" + (i + 1), "0")) == 1) flags |= 1 << i;
        }
        initialOpen = flags;
    }

    public static boolean IsInitiallyOpen(int npcId) {
        for (int i = 0; i < INIT_NPCS.length; i++) {
            if (INIT_NPCS[i] == npcId) return (initialOpen & (1 << i)) != 0;
        }
        return false;
    }

    public static boolean IsOpen(int npcId) {
        return ActionListenerLoader.getInstance().isFieldOpen(npcId);
    }

    public static void Enter(L1PcInstance pc, int npcId, int x, int y, int map) {
        final var loader = ActionListenerLoader.getInstance();
        final CFieldCycle cycle = loader.getOpenField(npcId);
        if (cycle != null) {
            final Object token = cycle.OpenToken();
            final var request = pc.PreparePaidTeleport(x, y, map, pc.getAutoHunt());
            if (request != null && cycle.Accepts(token, map) && pc.CompletePreparedTeleport(request))
                cycle.OnArrival(pc, request.destination(), token);
        } else if (loader.isFieldOpen(npcId)) {
            pc.TeleportToLocation(x, y, map, pc.getHeading(), 169, true, pc.getAutoHunt());
        }
    }

    public static final class Definitions {
        private final Map<Short, List<Route>> fields = new LinkedHashMap<>();

        public void add(TeleporterActionListener listener, TimePeriodInfo period) {
            final short[] maps = listener.get_teleport_map_id();
            if (maps == null || maps.length == 0) throw new IllegalArgumentException("Timed entrance without maps");
            fields.computeIfAbsent(maps[0], ignored -> new ArrayList<>()).add(new Route(listener, period));
        }

        public void finish(List<CEvent> events, Map<Integer, List<CFieldCycle>> byNpc) {
            fields.forEach((primaryMap, routes) -> {
                final short[] maps = mapsFor(routes);
                final List<TimePeriodInfo> periods = routes.stream().map(Route::period).distinct().toList();
                final CFieldCycle cycle = new CFieldCycle("field:" + primaryMap, maps,
                        routes.getFirst().listener().get_destination_name(), periods);
                events.add(cycle);
                for (Route route : routes) {
                    route.listener().setFieldCycle(cycle);
                    var cycles = byNpc.computeIfAbsent(route.listener().get_npc_id(), ignored -> new ArrayList<>());
                    if (!cycles.contains(cycle)) cycles.add(cycle);
                }
            });
        }

        private static short[] mapsFor(List<Route> routes) {
            final short[] result = new short[routes.stream().mapToInt(r -> r.listener().get_teleport_map_id().length).sum()];
            int size = 0;
            for (Route route : routes) {
                for (short map : route.listener().get_teleport_map_id()) {
                    int i = 0;
                    while (i < size && result[i] != map) ++i;
                    if (i == size) result[size++] = map;
                }
            }
            return Arrays.copyOf(result, size);
        }

        private record Route(TeleporterActionListener listener, TimePeriodInfo period) {}
    }
}
