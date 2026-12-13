package l1j.server.server.model.npc.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import gnu.trove.map.hash.TLongObjectHashMap;
import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.utils.GameUtils;
import l1j.server.server.model.npc.ai.CSuperPoint.SuperPointNode;

/** Publish only complete patrol definitions. One opt-in path per single NPC spawn. */
public final class CSuperPointManager {
    private static final String FILE = "superpoint.tsv";
    private static final String PROPERTY = "rkern.superpoint";
    private static final String HEADER = "name\tspawn\tnpc\tmap\torder\tx\ty\tdelay_ms\taction\tmessage";
    private static volatile CSuperPointManager current = new CSuperPointManager();
    private final TLongObjectHashMap<CSuperPoint> bySpawn = new TLongObjectHashMap<>();
    private final Map<String, CSuperPoint> byName = new HashMap<>();
    private static long generation;

    private CSuperPointManager() {}

    public static boolean Active() { return !current.bySpawn.isEmpty(); }
    public static CSuperPoint Find(String name) { return current.byName.get(name); }

    private static long key(int spawn, int npc) {
        return (long) spawn << 32 | Integer.toUnsignedLong(npc);
    }

    public static CSuperPoint Find(CNPC npc) {
        if (npc == null) return null;
        final var maker = npc.getSpawn();
        if (maker == null || maker.getAmount() != 1 || maker.getGroupId() != 0
                || maker.getMapId() != npc.getMapId() || maker.getNpcId() != npc.getNpcId()) return null;
        final var route = current.bySpawn.get(key(maker.getId(), npc.getNpcId()));
        if (route == null || route.MapId() != npc.getMapId()
                || CWorldMap.getInstance().findMap(route.MapId()) != npc.getMap()
                || CWorld.getInstance().findObject(npc.getId()) != npc) return null;
        return route;
    }

    public static synchronized int Load() {
        // Older installations without this optional file keep their old behavior.
        if (System.getProperty(PROPERTY) == null && Files.notExists(Path.of("script", FILE))
                && Files.notExists(Path.of("src", "script", FILE))
                && Files.notExists(Path.of("rkern", "src", "script", FILE))
                && CSuperPointManager.class.getResource("/script/" + FILE) == null) return current.bySpawn.size();
        return Reload();
    }

    public static synchronized int Reload() {
        try {
            final var candidate = ItemScript.load(FILE, PROPERTY, CSuperPointManager::read);
            current = candidate;
            return candidate.bySpawn.size();
        } catch (RuntimeException error) {
            throw new IllegalArgumentException(FILE + " - " + error.getMessage(), error);
        }
    }

    private static final class Builder {
        final int spawn, npc, map;
        final ArrayList<SuperPointNode> nodes = new ArrayList<>();
        boolean matched;
        Builder(int spawn, int npc, int map) {
            this.spawn = spawn;
            this.npc = npc;
            this.map = map;
        }
    }

    private static CSuperPointManager read(String source, BufferedReader reader) throws IOException {
        final var result = new CSuperPointManager();
        final Map<String,Builder> routes = new HashMap<>();
        // Only this load owns the lookup tables. Node equality includes the
        // delay, action and message, which may differ at the same location.
        final Map<SuperPointNode,SuperPointNode> nodes = new HashMap<>();
        final var encoder = Charset.forName("MS949").newEncoder();
        final boolean[] header = { false };
        ItemScript.readRows(source, reader, row -> {
            if (!header[0]) {
                if (!HEADER.equals(String.join("\t", row))) throw new IllegalArgumentException("invalid header");
                header[0] = true;
                return;
            }
            ItemScript.requireFields(row, 10);
            final String name = row[0];
            if (name.isEmpty() || name.length() > 64) throw new IllegalArgumentException("invalid path name");
            final int spawn = number(row[1], 1, Integer.MAX_VALUE);
            final int npc = number(row[2], 1, Integer.MAX_VALUE);
            final int map = number(row[3], 0, Short.MAX_VALUE);
            final var builder = routes.computeIfAbsent(name, ignored -> new Builder(spawn, npc, map));
            if (builder.spawn != spawn || builder.npc != npc || builder.map != map
                    || number(row[4], 1, 256) != builder.nodes.size() + 1)
                throw new IllegalArgumentException("path binding or order mismatch: " + name);
            final int x = number(row[5], 1, 65535), y = number(row[6], 1, 65535);
            final var terrain = CWorldMap.getInstance().findMap(map);
            if (terrain == null || !terrain.isInMap(x, y) || !hasExit(terrain, x, y))
                throw new IllegalArgumentException("unknown map or unreachable tile: " + name);
            final String text = row[9].equals("-") ? "" : row[9];
            if (text.length() > 128 || text.chars().anyMatch(Character::isISOControl) || !encoder.canEncode(text))
                throw new IllegalArgumentException("invalid NPC message: " + name);
            final var node = new SuperPointNode(x, y, number(row[7], 0, 60000),
                    number(row[8], -1, 255), text);
            builder.nodes.add(nodes.computeIfAbsent(node, point -> point));
        });
        if (!header[0]) throw new IllegalArgumentException("missing header");
        if (routes.isEmpty()) return result;
        final var assignments = new TLongObjectHashMap<Builder>(routes.size());
        final Map<List<SuperPointNode>,SuperPointNode[]> paths = new HashMap<>();
        for (var entry : routes.entrySet()) {
            final String name = entry.getKey();
            final var b = entry.getValue();
            if (b.nodes.size() < 2 || assignments.put(key(b.spawn, b.npc), b) != null)
                throw new IllegalArgumentException("short or duplicate patrol: " + name);
            final var template = CObjectDB.GetNPC(b.npc);
            if (template == null || !template.isMovable()
                    || (!CObjectDB.CreatesMonster(template)
                        && template.getCreationType() != CObjectDB.ResolveNPCType("CGuard")
                        && template.getCreationType() != CObjectDB.ResolveNPCType("CCastleGuard")))
                throw new IllegalArgumentException("unsupported or immobile NPC: " + b.npc);
            for (int i = 0; i < b.nodes.size(); i++) {
                final var from = b.nodes.get(i);
                final var to = b.nodes.get((i+1) % b.nodes.size());
                final int distance = Math.max(Math.abs(to.x()-from.x()), Math.abs(to.y()-from.y()));
                if (distance == 0 || distance > 40)
                    throw new IllegalArgumentException("invalid leg length: " + name);
            }
            // The lists are complete now. Share only the ordered node array,
            // never the spawn's map binding or the generation used by its cursor.
            final var points = paths.computeIfAbsent(b.nodes, list -> list.toArray(SuperPointNode[]::new));
            final var route = new CSuperPoint(points, b.map, ++generation);
            result.byName.put(name, route);
            result.bySpawn.put(key(b.spawn, b.npc), route);
        }
        // Check source definitions only when at least one patrol is enabled.
        validateSpawns(assignments, "spawnlist");
        validateSpawns(assignments, "spawnlist_npc");
        for (var b : routes.values()) if (!b.matched)
            throw new IllegalArgumentException("no matching spawn: " + b.spawn + "/" + b.npc);
        return result;
    }

    // Use terrain edge bits, not temporary NPC/PC occupancy or a closed door.
    // A standing guard must not invalidate its own waypoint on reload.
    private static boolean hasExit(CMap map, int x, int y) {
        for (int h = 0; h < 8; h += 2) {
            if (map.isInMap(x + GameUtils.HEADING_TABLE_X[h], y + GameUtils.HEADING_TABLE_Y[h])
                    && map.isUserPassable(x, y, h)) return true;
        }
        return false;
    }

    private static void validateSpawns(TLongObjectHashMap<Builder> assignments, String table) throws IOException {
        try (var rows = CDefinitionScript.open(table)) {
            while (rows.next()) {
                final var b = assignments.get(key(rows.getInt("id"), rows.getInt("npc_templateid")));
                if (b == null || b.map != rows.getInt("mapid")) continue;
                if (b.matched || rows.getInt("count") != 1 || ("spawnlist".equals(table)
                        && (rows.getInt("group_id") != 0 || rows.getBoolean("rest"))))
                    throw new IllegalArgumentException("patrol requires a single mobile spawn: " + b.spawn);
                b.matched = true;
                int radius = rows.getInt("movement_distance");
                final var template = CObjectDB.GetNPC(b.npc);
                if (radius <= 0 && CObjectDB.CreatesMonster(template))
                    radius = template.get_hp() >= 100000 ? Config.Boss_Location : Config.Npc_Location;
                int x = rows.getInt("locx"), y = rows.getInt("locy");
                if (radius > 0 && x > 0 && y > 0) {
                    for (var p : b.nodes) if (Math.hypot(p.x()-x, p.y()-y) > radius)
                        throw new IllegalArgumentException("outside spawn radius: " + b.spawn);
                }
            }
        } catch (SQLException ex) {
            throw new IOException("cannot validate " + table, ex);
        }
    }

    private static int number(String raw, int min, int max) {
        int n = Integer.parseInt(raw);
        if (n < min || n > max) throw new IllegalArgumentException("out of range: " + raw);
        return n;
    }
}
