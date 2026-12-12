/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model;

import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.hash.TLongObjectHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.shared.GameRandom;

// Referenced classes of package l1j.server.server.model:
// L1Teleport, L1PcInstance

public class DungeonRandom {

	private static final Logger _log = Logger.getLogger(DungeonRandom.class.getName());

    private static volatile DungeonRandom _instance = null;

    private final Int2ObjectOpenHashMap<TLongObjectHashMap<NewDungeonRandom>> portalsByMap =
            new Int2ObjectOpenHashMap<>();

    public static DungeonRandom getInstance() {
        DungeonRandom current = _instance;
        if (current != null) return current;
        synchronized (DungeonRandom.class) {
            current = _instance;
            if (current == null) _instance = current = new DungeonRandom();
        }
        return current;
    }

    public static synchronized void reload() { _instance = new DungeonRandom(); }

	private DungeonRandom() {
		try (var rs = CDefinitionScript.open("dungeon_random")) {
			while (rs.next()) {
				int srcMapId = rs.getInt("src_mapid");
				int srcX = rs.getInt("src_x");
				int srcY = rs.getInt("src_y");
				final long key = tileKey(srcX, srcY);
				int[] newX = new int[5];
				int[] newY = new int[5];
				short[] newMapId = new short[5];
				newX[0] = rs.getInt("new_x1");
				newY[0] = rs.getInt("new_y1");
				newMapId[0] = rs.getShort("new_mapid1");
				newX[1] = rs.getInt("new_x2");
				newY[1] = rs.getInt("new_y2");
				newMapId[1] = rs.getShort("new_mapid2");
				newX[2] = rs.getInt("new_x3");
				newY[2] = rs.getInt("new_y3");
				newMapId[2] = rs.getShort("new_mapid3");
				newX[3] = rs.getInt("new_x4");
				newY[3] = rs.getInt("new_y4");
				newMapId[3] = rs.getShort("new_mapid4");
				newX[4] = rs.getInt("new_x5");
				newY[4] = rs.getInt("new_y5");
				newMapId[4] = rs.getShort("new_mapid5");
				int heading = rs.getInt("new_heading");
				final var portals = portalsByMap.computeIfAbsent(srcMapId, ignored -> new TLongObjectHashMap<>());
				if (portals.put(key, new NewDungeonRandom(newX, newY, newMapId, heading)) != null) {
					_log.log(Level.WARNING, "같은 키의 dungeon 데이터가 있습니다. map=" + srcMapId
							+ ", x=" + srcX + ", y=" + srcY);
				}
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load dungeon_random definitions", e); }
	}

	private static long tileKey(int x, int y) {
		return ((long) x << 32) | Integer.toUnsignedLong(y);
	}

	private record NewDungeonRandom(int[] x, int[] y, short[] mapId, int heading) {}

	public boolean dg(int locX, int locY, int mapId, L1PcInstance pc) {
		final var portals = portalsByMap.get(mapId);
		if (portals == null) return false;
		final var portal = portals.get(tileKey(locX, locY));
		if (portal == null) return false;
		final int destination = GameRandom.nextInt(5);
		pc.TeleportToLocation(portal.x()[destination], portal.y()[destination], portal.mapId()[destination],
				portal.heading(), 169, false, false);
		return true;
	}
}
