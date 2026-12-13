// 던전 입구의 좌표에 연결된 목적지를 찾아 이동시킨다.
package l1j.server.server.model;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.item.CDefinitionScript;

public class Dungeon {

	private static final Logger _log = Logger.getLogger(Dungeon.class.getName());

	private static volatile Dungeon _instance;

	private final Long2ObjectOpenHashMap<TelPos> _dungeonMap = new Long2ObjectOpenHashMap<>(1024);

	private enum DungeonType {
		NONE, SHIP_FOR_FI, SHIP_FOR_HEINE, SHIP_FOR_PI, SHIP_FOR_HIDDENDOCK, SHIP_FOR_GLUDIN, SHIP_FOR_TI
	};

	public static Dungeon getInstance() {
		Dungeon current = _instance;
		if (current != null) return current;
		synchronized (Dungeon.class) {
			current = _instance;
			if (current == null) _instance = current = new Dungeon();
		}
		return current;
	}

	public static synchronized void reload() { _instance = new Dungeon(); }

	private long makeKey(int mapId, int locX, int locY) {
		return ((long) mapId << 32) | ((long) (locX & 0xFFFF) << 16) | (locY & 0xFFFF);
	}

	private Dungeon() {
		try (var rs = CDefinitionScript.open("dungeon")) {
			var exits = new HashMap<TelPos, TelPos>();
			while (rs.next()) {
				int srcMapId = rs.getInt("src_mapid");
				int srcX = rs.getInt("src_x");
				int srcY = rs.getInt("src_y");

				long key = makeKey(srcMapId, srcX, srcY);

				int newX = rs.getInt("new_x");
				int newY = rs.getInt("new_y");
				int newMapId = rs.getInt("new_mapid");
				int heading = rs.getInt("new_heading");

				DungeonType dungeonType = DungeonType.NONE;
				if ((srcX == 33423 || srcX == 33424 || srcX == 33425 || srcX == 33426) && srcY == 33502 && srcMapId == 4
						|| (srcX == 32733 || srcX == 32734 || srcX == 32735 || srcX == 32736) && srcY == 32794 && srcMapId == 83) {
					dungeonType = DungeonType.SHIP_FOR_FI;
				} else if ((srcX == 32935 || srcX == 32936 || srcX == 32937) && srcY == 33058 && srcMapId == 70
						|| (srcX == 32732 || srcX == 32733 || srcX == 32734 || srcX == 32735) && srcY == 32796 && srcMapId == 84) {
					dungeonType = DungeonType.SHIP_FOR_HEINE;
				} else if ((srcX == 32750 || srcX == 32751 || srcX == 32752) && srcY == 32874 && srcMapId == 445
						|| (srcX == 32731 || srcX == 32732 || srcX == 32733) && srcY == 32796 && srcMapId == 447) {
					dungeonType = DungeonType.SHIP_FOR_PI;
				} else if ((srcX == 32296 || srcX == 32297 || srcX == 32298) && srcY == 33087 && srcMapId == 440
						|| (srcX == 32735 || srcX == 32736 || srcX == 32737) && srcY == 32794 && srcMapId == 446) {
					dungeonType = DungeonType.SHIP_FOR_HIDDENDOCK;
				} else if ((srcX == 32630 || srcX == 32631 || srcX == 32632) && srcY == 32983 && srcMapId == 0
						|| (srcX == 32733 || srcX == 32734 || srcX == 32735) && srcY == 32796 && srcMapId == 5) {
					dungeonType = DungeonType.SHIP_FOR_GLUDIN;
				} else if ((srcX == 32540 || srcX == 32542 || srcX == 32543 || srcX == 32544 || srcX == 32545) && srcY == 32728 && srcMapId == 4
						|| (srcX == 32734 || srcX == 32735 || srcX == 32736 || srcX == 32737) && srcY == 32794 && srcMapId == 6) {
					dungeonType = DungeonType.SHIP_FOR_TI;
				}

				var exit = new TelPos(newX, newY, (short) newMapId, heading, dungeonType);
				if (_dungeonMap.put(key, exits.computeIfAbsent(exit, value -> value)) != null) {
					_log.log(Level.WARNING, "같은 키의 dungeon 데이터가 있습니다. map=" + srcMapId + ", x=" + srcX + ", y=" + srcY);
				}
			}
			_log.config("던전(Dungeon) 포탈 데이터 " + _dungeonMap.size() + "건 로드 완료");

		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load dungeon portals", e);
		}
	}

	private record TelPos(int x, int y, short mapId, int heading, DungeonType type) {}

	public boolean dg(int locX, int locY, int mapId, User pc) {
		int nowtime = CGameTime.getSecondOfDay();

		long key = makeKey(mapId, locX, locY);
		TelPos exit = _dungeonMap.get(key);
		if (exit != null) {
			DungeonType dungeonType = exit.type();
			boolean teleportable = false;

			if (dungeonType == DungeonType.NONE) {
				teleportable = true;
			} else {
				if (nowtime >= 15 * 360
						&& nowtime < 25 * 360
						|| nowtime >= 45 * 360
						&& nowtime < 55 * 360
						|| nowtime >= 75 * 360
						&& nowtime < 85 * 360
						|| nowtime >= 105 * 360
						&& nowtime < 115 * 360
						|| nowtime >= 135 * 360 && nowtime < 145 * 360 || nowtime >= 165 * 360 && nowtime < 175 * 360 || nowtime >= 195 * 360 && nowtime < 205 * 360
						|| nowtime >= 225 * 360 && nowtime < 235 * 360) {
					if ((pc.getInventory().HaveItemAmount(40299, 1) && dungeonType == DungeonType.SHIP_FOR_GLUDIN)
							|| (pc.getInventory().HaveItemAmount(40301, 1) && dungeonType == DungeonType.SHIP_FOR_HEINE)
							|| (pc.getInventory().HaveItemAmount(40302, 1) && dungeonType == DungeonType.SHIP_FOR_PI)) {
						teleportable = true;
					}
				} else if (nowtime >= 0 && nowtime < 360 || nowtime >= 30 * 360 && nowtime < 40 * 360 || nowtime >= 60 * 360 && nowtime < 70 * 360 || nowtime >= 90 * 360
						&& nowtime < 100 * 360 || nowtime >= 120 * 360 && nowtime < 130 * 360 || nowtime >= 150 * 360 && nowtime < 160 * 360 || nowtime >= 180 * 360
						&& nowtime < 190 * 360 || nowtime >= 210 * 360 && nowtime < 220 * 360) {
					if ((pc.getInventory().HaveItemAmount(40298, 1) && dungeonType == DungeonType.SHIP_FOR_TI)
							|| (pc.getInventory().HaveItemAmount(40300, 1) && dungeonType == DungeonType.SHIP_FOR_FI)
							|| (pc.getInventory().HaveItemAmount(40303, 1) && dungeonType == DungeonType.SHIP_FOR_HIDDENDOCK)) {
						teleportable = true;
					}
				}
			}

			if (teleportable) {
				pc.TeleportToLocation(exit.x(), exit.y(), exit.mapId(), exit.heading(), 169, false, false);
				return true;
			}
		}
		return false;
	}
}
