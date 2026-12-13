// 지도와 좌표를 함께 보관하고 조건에 맞는 이동 위치를 찾는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.world.residence.CHouseLocation;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.types.Point;

public class CLocation extends Point {

	protected CMap _map = CMap.newNull();

	public CLocation() {
		super();
	}

	public CLocation(CLocation loc) {
		this(loc._x, loc._y, loc._map);
	}

	public CLocation(int x, int y, int mapId) {
		super(x, y);
		setMap(mapId);
	}

	public CLocation(int x, int y, CMap map) {
		super(x, y);
		_map = map;
	}

	public CLocation(Point pt, int mapId) {
		super(pt);
		setMap(mapId);
	}

	public CLocation(Point pt, CMap map) {
		super(pt);
		_map = map;
	}

	public void set(CLocation loc) {
		_map = loc._map;
		_x = loc._x;
		_y = loc._y;
	}

	public void set(int x, int y, int mapId) {
		set(x, y);
		setMap(mapId);
	}

	public void set(int x, int y, CMap map) {
		set(x, y);
		_map = map;
	}

	public void set(Point pt, int mapId) {
		set(pt);
		setMap(mapId);
	}

	public void set(Point pt, CMap map) {
		set(pt);
		_map = map;
	}

	public CMap getMap() {
		return _map;
	}

	public int getMapId() {
		return _map.getId();
	}

	public void setMap(CMap map) {
		_map = map;
	}

	public void setMap(int mapId) {
		_map = CWorldMap.getInstance().getMap((short) mapId);
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof CLocation)) {
			return false;
		}
		CLocation loc = (CLocation) obj;
		return (this.getMap() == loc.getMap()) && (this.getX() == loc.getX())
				&& (this.getY() == loc.getY());
	}

	public boolean equals(CLocation loc){
		return (getMap() == loc.getMap()) && (getX() == loc.getX())
				&& (getY() == loc.getY());
	}

	@Override
	public int hashCode() {
		return 7 * _map.getId() + super.hashCode();
	}

	@Override
	public String toString() {
		return String.format("(%d, %d) on %d", _x, _y, _map.getId());
	}

	public CLocation randomLocation(int max, boolean isRandomTeleport) {
		return randomLocation(0, max, isRandomTeleport);
	}

	public CLocation randomLocation(int min, int max, boolean isRandomTeleport) {
		return CLocation.randomLocation(this, min, max, isRandomTeleport);
	}

	public static CLocation randomLocation(CLocation baseLocation, int min,
			int max, boolean isRandomTeleport) {
		return randomLocation(baseLocation.getX(), baseLocation.getY(), baseLocation.getMap(),
				min, max, isRandomTeleport);
	}

	static CLocation randomLocation(int locX, int locY, CMap map, int min,
			int max, boolean isRandomTeleport) {
		if (min > max) {
			throw new IllegalArgumentException("min > max가 되는 인수는 무효");
		}
		if (max <= 0) {
			return new CLocation(locX, locY, map);
		}
		if(min < 5){
			   min = 5;
			}

		CLocation newLocation = new CLocation();
		int newX = 0;
		int newY = 0;
		short mapId = (short) map.getId();

		newLocation.setMap(map);

		int locX1 = locX - max;
		int locX2 = locX + max;
		int locY1 = locY - max;
		int locY2 = locY + max;

		int mapX1 = map.getX();
		int mapX2 = mapX1 + map.getWidth();
		int mapY1 = map.getY();
		int mapY2 = mapY1 + map.getHeight();

		if (locX1 < mapX1) {
			locX1 = mapX1;
		}
		if (locX2 > mapX2) {
			locX2 = mapX2;
		}
		if (locY1 < mapY1) {
			locY1 = mapY1;
		}
		if (locY2 > mapY2) {
			locY2 = mapY2;
		}

		int diffX = locX2 - locX1;
		int diffY = locY2 - locY1;

		int trial = 0;
		int amax = (int) Math.pow(1 + (max * 2), 2);
		int amin = (min == 0) ? 0 : (int) Math.pow(1 + ((min - 1) * 2), 2);
		int trialLimit = 40 * amax / (amax - amin);

		while (true) {
			if (trial >= trialLimit) {
				newLocation.set(locX, locY);
				break;
			}
			trial++;

			if(diffX < 0 ||diffY <0)
				continue;
			newX = locX1 + GameRandom.nextInt(diffX + 1);
			newY = locY1 + GameRandom.nextInt(diffY + 1);

			newLocation.set(newX, newY);

			if (Point.tileLineDistance(locX, locY, newX, newY) < min) {
				continue;

			}
			if (isRandomTeleport) {
				if(newX == locX && newY == locY)
					continue;

				if (CCastleLocation.checkInAllWarArea(newX, newY, mapId)) {
					continue;
				}

				if (CHouseLocation.isInHouse(newX, newY, mapId)) {
					continue;
				}
			}

			if (map.isInMap(newX, newY) && map.isPassable(newX, newY)) {
				break;
			}
		}
		return newLocation;
	}

	public static CLocation randomLocation2(int x, int y, CMap maps,
			short mapid, int min, int max, boolean isRandomTeleport) {
		if (min > max) {
			throw new IllegalArgumentException("min > max가 되는 인수는 무효");
		}
		if (max <= 0) {
			return new CLocation(x, y, mapid);
		}
		if (min < 0) {
			min = 0;
		}

		CLocation newLocation = new CLocation();
		int newX = 0;
		int newY = 0;
		int locX = x;
		int locY = y;
		short mapId = (short) mapid;
		CMap map = maps;

		newLocation.setMap(map);

		int locX1 = locX - max;
		int locX2 = locX + max;
		int locY1 = locY - max;
		int locY2 = locY + max;

		int mapX1 = map.getX();
		int mapX2 = mapX1 + map.getWidth();
		int mapY1 = map.getY();
		int mapY2 = mapY1 + map.getHeight();

		if (locX1 < mapX1) {
			locX1 = mapX1;
		}
		if (locX2 > mapX2) {
			locX2 = mapX2;
		}
		if (locY1 < mapY1) {
			locY1 = mapY1;
		}
		if (locY2 > mapY2) {
			locY2 = mapY2;
		}

		int diffX = locX2 - locX1;
		int diffY = locY2 - locY1;

		int trial = 0;
		int amax = (int) Math.pow(1 + (max * 2), 2);
		int amin = (min == 0) ? 0 : (int) Math.pow(1 + ((min - 1) * 2), 2);
		int trialLimit = 40 * amax / (amax - amin);

		while (true) {
			if (trial >= trialLimit) {
				newLocation.set(locX, locY);
				break;
			}
			trial++;

			newX = locX1 + GameRandom.nextInt(diffX + 1);
			newY = locY1 + GameRandom.nextInt(diffY + 1);

			newLocation.set(newX, newY);

			int a = Math.max(Math.abs(newLocation.getX() - x), Math
					.abs(newLocation.getY() - y));
			if (a < min) {
				continue;
			}
			if (isRandomTeleport) {
				if (CCastleLocation.checkInAllWarArea(newX, newY, mapId)) {
					continue;
				}

				if (CHouseLocation.isInHouse(newX, newY, mapId)) {
					continue;
				}
			}

			if (map.isInMap(newX, newY) && map.isPassable(newX, newY)) {
				break;
			}
		}
		return newLocation;
	}

	public static CLocation notOverlap(User pc, CLocation location) {
		return null;
	}
}
