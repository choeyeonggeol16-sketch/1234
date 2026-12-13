// 월드에 존재하는 객체의 식별자와 위치 등 공통 정보를 관리한다.
package l1j.server.server.model;

import java.io.IOException;
import java.io.Serializable;

import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.types.Point;
import l1j.server.server.utils.BytesOutputStream;

public class CWorldObject implements Serializable {
	private static final long serialVersionUID = 1L;
	private int _id;
	private int _x;
	private int _y;
	private CMap _map = CMap.newNull();

	public short getMapId() {
		return (short) _map.getId();
	}

	public void setMap(short mapId) {
		_map = CWorldMap.getInstance().getMap(mapId);
	}

	private transient volatile long _clusterPosition;
	private transient volatile CMap _clusterTerrain;
	private transient volatile int _clusterTerrainRevision;

	public final int terrainPublicationRevision() { return _clusterTerrainRevision; }

	final long clusterPosition() { return _clusterPosition - 1L; }
	private void setClusterPosition(long position) { _clusterPosition = position + 1L; }

	final CMap clusterTerrain() { return _clusterTerrain; }
	public final boolean isPublishedIn(CMap terrain) {
		return terrain != null && getClusterMapId() == terrain.getId() && _clusterTerrain == terrain;
	}

	public static final long NO_PUBLISHED_TILE = Long.MIN_VALUE;

	public final long publishedTileOn(CMap terrain) {
		final int revision = _clusterTerrainRevision;
		if ((revision & 1) != 0) return NO_PUBLISHED_TILE;
		final long position = LocalWorldMap.publishedPosition(this);
		if (position == LocalWorldMap.NO_POSITION || terrain == null || _clusterTerrain != terrain
				|| terrain.getId() != LocalWorldMap.positionMap(position)) return NO_PUBLISHED_TILE;
		final int x = LocalWorldMap.positionX(position);
		final int y = LocalWorldMap.positionY(position);
		if (_map != terrain || _x != x || _y != y || LocalWorldMap.publishedPosition(this) != position
				|| _clusterTerrainRevision != revision) return NO_PUBLISHED_TILE;
		return ((long) x << 32) | Integer.toUnsignedLong(y);
	}

	public static int tileX(long tile) { return (int) (tile >>> 32); }
	public static int tileY(long tile) { return (int) tile; }

	final void publishClusterPosition(long position, CMap terrain) {
		if (_clusterTerrain == terrain) {
			setClusterPosition(position);
			return;
		}
		final int revision = _clusterTerrainRevision;
		_clusterTerrainRevision = revision + 1;
		_clusterTerrain = terrain;
		setClusterPosition(position);
		_clusterTerrainRevision = revision + 2;
	}

	public synchronized void setClusterPos(int x, int y) {
		final int mapId = getClusterMapId();
		final int tileX = LocalWorldMap.clusterTile(x), tileY = LocalWorldMap.clusterTile(y);
		publishClusterPosition(LocalWorldMap.packPosition(mapId, tileX, tileY),
				LocalWorldMap.isSanePosition(mapId, tileX, tileY) ? _clusterTerrain : null);
	}

	public int getClusterX() { return LocalWorldMap.clusterCell(LocalWorldMap.positionX(clusterPosition())); }
	public int getClusterY() { return LocalWorldMap.clusterCell(LocalWorldMap.positionY(clusterPosition())); }
	public int getClusterMapId() {
		final int id = LocalWorldMap.positionMap(clusterPosition());
		return id == LocalWorldMap.MAP_MASK ? -1 : id;
	}
	public synchronized void setClusterMapId(int id) {
		final long position = clusterPosition();
		publishClusterPosition(LocalWorldMap.packPosition(id, LocalWorldMap.positionX(position),
				LocalWorldMap.positionY(position)), id == getClusterMapId() ? _clusterTerrain : null);
	}

	public CMap getMap() {
		return _map;
	}

	public void setMap(CMap map) {
		if (map == null) {
			throw new NullPointerException();
		}
		_map = map;
	}

	public int getId() {
		return _id;
	}

	public void setId(int id) {
		_id = id;
	}

	public int getX() {
		return _x;
	}

	public void setX(int x) {
		_x = x;
	}

	public int getY() {
		return _y;
	}

	public void setY(int y) {
		_y = y;
	}

	public final void SetPos(int x, int y) {
		_x = x;
		_y = y;
	}

	public final void SetPos(int x, int y, CMap map) {
		SetPos(x, y);
		_map = map;
	}

	public final void CopyPositionFrom(CWorldObject object) {
		_map = object._map;
		SetPos(object._x, object._y);
	}

	public final void CopyPositionFrom(CLocation position) {
		_map = position._map;
		SetPos(position.getX(), position.getY());
	}

	public final CLocation CopyPosition() {
		return new CLocation(_x, _y, _map);
	}

	public void setLocation(CLocation position) {
		SetPos(position.getX(), position.getY());
		setMap((short) position.getMapId());
	}

	public void setLocation(int x, int y, int mapId) {
		SetPos(x, y);
		setMap((short) mapId);
	}

	public final boolean HasPosition(CWorldObject object) {
		return _map == object._map && isSamePoint(object);
	}

	public final boolean HasPosition(CLocation position) {
		return _map == position.getMap() && isSamePoint(position);
	}

	public final boolean isSamePoint(CWorldObject object) {
		return isSamePoint(object._x, object._y);
	}

	public final boolean isSamePoint(Point point) {
		return isSamePoint(point.getX(), point.getY());
	}

	public final boolean isSamePoint(int x, int y) {
		return _x == x && _y == y;
	}

	public final void forwardPosition(int heading) {
		_x += Point.headingDeltaX(heading);
		_y += Point.headingDeltaY(heading);
	}

	public final void backwardPosition(int heading) {
		_x -= Point.headingDeltaX(heading);
		_y -= Point.headingDeltaY(heading);
	}

	public double getLineDistance(CWorldObject object) {
		return getLineDistance(object._x, object._y);
	}

	public final double getLineDistance(Point point) {
		return getLineDistance(point.getX(), point.getY());
	}

	public final double getLineDistance(int x, int y) {
		return Point.lineDistance(_x, _y, x, y);
	}

	public int getTileLineDistance(CWorldObject object) {
		return getTileLineDistance(object._x, object._y);
	}

	public final int getTileLineDistance(Point point) {
		return getTileLineDistance(point.getX(), point.getY());
	}

	public final int getTileLineDistance(int x, int y) {
		return Point.tileLineDistance(_x, _y, x, y);
	}

	public int getTileDistance(CWorldObject object) {
		return getTileDistance(object._x, object._y);
	}

	public final int getTileDistance(Point point) {
		return getTileDistance(point.getX(), point.getY());
	}

	public final int getTileDistance(int x, int y) {
		return Point.tileDistance(_x, _y, x, y);
	}

	public final boolean isInScreen(CWorldObject object) {
		return isInScreen(object._x, object._y);
	}

	public final boolean isInScreen(Point point) {
		return isInScreen(point.getX(), point.getY());
	}

	public final boolean isInScreen(int x, int y) {
		return Point.isInScreen(_x, _y, x, y);
	}

	public final CLocation randomLocation(int max, boolean randomTeleport) {
		return randomLocation(0, max, randomTeleport);
	}

	public final CLocation randomLocation(int min, int max, boolean randomTeleport) {
		return CLocation.randomLocation(_x, _y, _map, min, max, randomTeleport);
	}

	public void onPerceive(User perceivedFrom) {
	}

	public void onPerceive(CSupport perceivedFrom) {
	}

	public void onAction(User actionFrom) {
	}
	public void onAction(User actionFrom, int adddmg) {
	}
	public void onTalkAction(User talkFrom) {
	}

	public int getObjectTypeMask() {
		return CObjectType.OBJECT;
	}

	public boolean instanceOf(int flg) {
		return (getObjectTypeMask() & flg) > 0;
	}

    protected static void writeStaticWorldObjectTail(BytesOutputStream s) throws IOException {
        s.write(0x52);
        s.write(0x00);
        s.write(0x58);
        s.write(0x00);
        s.write(0x60);
        s.write(0x00);
        s.write(0x68);
        s.writeBit(0x00);
        s.write(0x70);
        s.write(0x00);
        s.write(0x78);
        s.write(0x00);
        s.writeBit(0x80);
        s.write(0x00);
        s.writeBit(0x88);
        s.write(0x00);
        s.writeBit(0x90);
        s.write(0x00);
        s.writeBit(0x98);
        s.write(0x00);
        s.writeBit(0xA2);
        s.write(0x00);
        s.writeBit(0xAA);
        s.write(0x00);
        s.writeBit(0xB0);
        s.write(0x00);
        s.writeBit(0xB8);
        s.writeBit(-1);
        s.writeBit(0xC0);
        s.write(0x00);
        s.writeBit(0xD0);
        s.write(0x00);
        s.writeBit(0xD8);
        s.write(0x00);
        s.writeBit(0xE0);
        s.writeBit(0x00);
        s.writeBit(0xE8);
        s.write(0x00);
        s.writeBit(0xF0);
        s.writeBit(-1);
        s.writeBit(0xF8);
        s.write(0x00);
        s.writeBit(0x100);
        s.write(0x00);
        s.writeH(0x00);
    }
}
