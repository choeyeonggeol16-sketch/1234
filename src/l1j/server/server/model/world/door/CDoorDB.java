package l1j.server.server.model.world.door;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.templates.L1Npc;

public final class CDoorDB {
    private static final Logger LOG = Logger.getLogger(CDoorDB.class.getName());
    private static final CDoorDB INSTANCE = new CDoorDB();

    private record Definition(int id, int sprite, int x, int y, L1Map map, int direction,
                              int left, int right, int hp, int keeper) {
        static Definition Read(ResultSet row) throws SQLException {
            int mapId = row.getInt("mapid");
            Definition definition = new Definition(row.getInt("id"), row.getInt("gfxid"),
                    row.getInt("locx"), row.getInt("locy"), L1WorldMap.getInstance().findMap(mapId),
                    row.getInt("direction"), row.getInt("left_edge_location"),
                    row.getInt("right_edge_location"), row.getInt("hp"), row.getInt("keeper"));
            if (!definition.IsValid()) {
                throw new SQLException("Invalid door " + definition.id + " on map " + mapId
                        + " at " + definition.x + "," + definition.y);
            }
            return definition;
        }

        private boolean IsValid() {
            if (id <= 0 || sprite <= 0 || hp < 0 || keeper < 0 || map == null || !map.isInMap(x, y)
                    || direction < 0 || direction > 1 || left < 0 || right < left) return false;
            if (left == right) return true; // Both 0 and a repeated coordinate represent one tile.
            return direction == 0 ? map.isInMap(left, y) && map.isInMap(right, y)
                    : map.isInMap(x, left) && map.isInMap(x, right);
        }

        CDoor Create(L1Npc template) {
            CDoor door = new CDoor(template);
            door.setId(IdFactory.getInstance().nextId());
            door.setDoorId(id);
            door.setCurrentSprite(sprite);
            door.SetPos(x, y, map);
            door.setHomeX(x);
            door.setHomeY(y);
            door.setDirection(direction);
            door.setLeftEdgeLocation(left);
            door.setRightEdgeLocation(right);
            door.setMaxHp(hp);
            door.setCurrentHp(hp);
            door.setKeeperId(keeper);
            return door;
        }
    }

    private record Entry(Definition definition, CDoor door) { }

    private static final class Snapshot {
        final TIntObjectMap<Entry> doors = new TIntObjectHashMap<>();
        final TIntObjectMap<List<CDoor>> castles = new TIntObjectHashMap<>();
        final TIntObjectMap<List<CDoor>> keepers = new TIntObjectHashMap<>();
        final TIntObjectMap<List<CDoor>> sprites = new TIntObjectHashMap<>();

        void Add(Entry entry) {
            CDoor door = entry.door;
            doors.put(entry.definition.id, entry);
            int castle = L1CastleLocation.getCastleIdByArea(door);
            if (castle != 0) AddToIndex(castles, castle, door);
            if (door.getKeeperId() != 0) AddToIndex(keepers, door.getKeeperId(), door);
            AddToIndex(sprites, entry.definition.sprite, door);
        }

        void Freeze() {
            castles.transformValues(List::copyOf);
            keepers.transformValues(List::copyOf);
            sprites.transformValues(List::copyOf);
        }

        private static void AddToIndex(TIntObjectMap<List<CDoor>> index, int key, CDoor door) {
            List<CDoor> group = index.get(key);
            if (group == null) {
                group = new ArrayList<>();
                index.put(key, group);
            }
            group.add(door);
        }
    }

    private volatile Snapshot snapshot = new Snapshot();

    private CDoorDB() { }

    public static CDoorDB getInstance() { return INSTANCE; }

    public CDoor GetDoor(int id) {
        Entry entry = snapshot.doors.get(id);
        return entry == null ? null : entry.door;
    }

    public List<CDoor> GetCastleDoors(int id) { return GetGroup(snapshot.castles, id); }

    public List<CDoor> GetKeeperDoors(int id) { return GetGroup(snapshot.keepers, id); }

    public List<CDoor> GetSpriteDoors(int sprite) { return GetGroup(snapshot.sprites, sprite); }

    private static List<CDoor> GetGroup(TIntObjectMap<List<CDoor>> index, int id) {
        List<CDoor> doors = index.get(id);
        return doors == null ? List.of() : doors;
    }

    private static List<Definition> ReadDefinitions() throws SQLException {
        List<Definition> definitions = new ArrayList<>();
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement query = con.prepareStatement(
                     "SELECT id,gfxid,locx,locy,mapid,direction,left_edge_location,right_edge_location,hp,keeper "
                             + "FROM spawnlist_door ORDER BY id");
             ResultSet rows = query.executeQuery()) {
            while (rows.next()) definitions.add(Definition.Read(rows));
        }
        return definitions;
    }

    public synchronized boolean Reload() {
        final CWorld world = CWorld.getInstance();
        final Snapshot previous = snapshot;
        final Snapshot next = new Snapshot();
        final List<CDoor> created = new ArrayList<>();
        final List<CDoor> reserved = new ArrayList<>();
        final List<CDoor> installed = new ArrayList<>();
        try {
            List<Definition> definitions = ReadDefinitions();
            L1Npc template = definitions.isEmpty() ? null : CObjectDB.GetNPC(81158);
            if (!definitions.isEmpty() && template == null) throw new SQLException("Missing door NPC template 81158");
            for (Definition definition : definitions) {
                Entry old = previous.doors.get(definition.id);
                if (old != null && definition.equals(old.definition) && !old.door.isDestroyed()
                        && world.findObject(old.door.getId()) == old.door
                        && world.getVisibleObjects(old.door.getMapId()).get(old.door.getId()) == old.door) {
                    next.Add(old);
                } else {
                    CDoor door = definition.Create(template);
                    door.ReserveRetirement();
                    created.add(door);
                    next.Add(new Entry(definition, door));
                }
            }
            for (Entry old : previous.doors.valueCollection()) {
                if (next.doors.get(old.definition.id) == old) continue;
                if (!old.door.ReserveRetirement()) {
                    throw new IllegalStateException("A door interaction is settling for door " + old.definition.id);
                }
                reserved.add(old.door);
            }
            next.Freeze();
            for (CDoor door : created) {
                installed.add(door);
                world.storeAndEnterWorld(door);
                if (world.findObject(door.getId()) != door
                        || world.getVisibleObjects(door.getMapId()).get(door.getId()) != door) {
                    throw new IllegalStateException("Could not publish door " + door.getDoorId());
                }
            }
        } catch (SQLException | RuntimeException e) {
            for (CDoor door : installed) Retire(door);
            for (CDoor door : reserved) door.CancelRetirement();
            LOG.log(Level.WARNING, "Door reload failed; keeping the previous definitions", e);
            return false;
        }
        snapshot = next;
        for (CDoor door : reserved) Retire(door);
        for (CDoor door : installed) door.CancelRetirement();
        return true;
    }

    private static void Retire(CDoor door) {
        try {
            door.deleteMe();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Door retirement failed for " + door.getDoorId(), failure);
        }
    }
}
