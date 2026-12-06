package l1j.server.server.model;

import java.io.Serializable;
import java.io.IOException;
import l1j.server.server.utils.BytesOutputStream;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SupportInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.shared.L1Type;
import l1j.server.server.types.Point;

/**
 * 월드상에 존재하는 모든 오브젝트의 베이스 클래스
 */
public class CWorldObject implements Serializable {
	private static final long serialVersionUID = 1L;
	private int _id;
	private int _x;
	private int _y;
	// Actual position. The spatial index publishes its own tile and terrain below.
	private L1Map _map = L1Map.newNull();

	public short getMapId() {
		return (short) _map.getId();
	}

	public void setMap(short mapId) {
		_map = L1WorldMap.getInstance().getMap(mapId);
	}

	// Zero is unpublished, including after deserialization. The grid writes the exact tile.
	private transient volatile long _clusterPosition;
	private transient volatile L1Map _clusterTerrain;
	private transient volatile int _clusterTerrainRevision;

	public final int terrainPublicationRevision() { return _clusterTerrainRevision; }

	final long clusterPosition() { return _clusterPosition - 1L; }
	private void setClusterPosition(long position) { _clusterPosition = position + 1L; }

	// Read and update the terrain together with the tile under this object's monitor.
	final L1Map clusterTerrain() { return _clusterTerrain; }
	public final boolean isPublishedIn(L1Map terrain) {
		return terrain != null && getClusterMapId() == terrain.getId() && _clusterTerrain == terrain;
	}

	public static final long NO_PUBLISHED_TILE = Long.MIN_VALUE;

	/** Read an exact tile after the position and the terrain generation agree with its publication. */
	public final long publishedTileOn(L1Map terrain) {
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

	final void publishClusterPosition(long position, L1Map terrain) {
		if (_clusterTerrain == terrain) {
			setClusterPosition(position);
			return;
		}
		// Only terrain transitions need a revision. Same-map steps still publish one packed write.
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

	public L1Map getMap() {
		return _map;
	}

	public void setMap(L1Map map) {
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

	public final void SetPos(int x, int y, L1Map map) {
		SetPos(x, y);
		_map = map;
	}

	public final void CopyPositionFrom(CWorldObject object) {
		_map = object._map;
		SetPos(object._x, object._y);
	}

	public final void CopyPositionFrom(L1Location position) {
		_map = position._map;
		SetPos(position.getX(), position.getY());
	}

	public final L1Location CopyPosition() {
		return new L1Location(_x, _y, _map);
	}

	public void setLocation(L1Location position) {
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

	public final boolean HasPosition(L1Location position) {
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

	public final L1Location randomLocation(int max, boolean randomTeleport) {
		return randomLocation(0, max, randomTeleport);
	}

	public final L1Location randomLocation(int min, int max, boolean randomTeleport) {
		return L1Location.randomLocation(_x, _y, _map, min, max, randomTeleport);
	}

	/**
	 * 오브젝트가 플레이어의 화면내에 접어든(인식된) 때에 불려 간다.
	 *
	 * @param perceivedFrom
	 *            이 오브젝트를 인식한 PC
	 */
	public void onPerceive(L1PcInstance perceivedFrom) {
	}

	/**
	 * 오브젝트가 플레이어의 화면내에 접어든(인식된) 때에 불려 간다.
	 *
	 * @param perceivedFrom
	 *            이 오브젝트를 인식한 PC
	 */
	public void onPerceive(L1SupportInstance perceivedFrom) {
	}

	/**
	 * 오브젝트와 액션이 발생할 때 호출
	 *
	 * @param actionFrom
	 *            액션을 일으킨 PC
	 */
	public void onAction(L1PcInstance actionFrom) {
	}
	public void onAction(L1PcInstance actionFrom, int adddmg) {
	}
	/**
	 * 오브젝트와 대화할 때 호출
	 *
	 * @param talkFrom
	 *            말을 건넨 PC
	 */
	public void onTalkAction(L1PcInstance talkFrom) {
	}

	public int getL1Type() {
		return L1Type.L1TYPE_OBJECT;
	}

	public boolean instanceOf(int flg) {
		return (getL1Type() & flg) > 0;
	}

    /** Fixed title-through-trailer fields shared by chest and lift-gate packets. */
    protected static void writeStaticWorldObjectTail(BytesOutputStream s) throws IOException {
        s.write(0x52); 				// title
        s.write(0x00);
        s.write(0x58);	 			// speed data
        s.write(0x00);
        s.write(0x60); 				// emotion
        s.write(0x00);
        s.write(0x68);				// drunken
        s.writeBit(0x00);
        s.write(0x70); 				// isghost
        s.write(0x00);
        s.write(0x78); 				// isparalyzed
        s.write(0x00);
        s.writeBit(0x80);			// isuser
        s.write(0x00);
        s.writeBit(0x88);			// isinvisible
        s.write(0x00);
        s.writeBit(0x90); 			// ispoisoned
        s.write(0x00);
        s.writeBit(0x98);			// emblemid
        s.write(0x00);
        s.writeBit(0xA2); 			// pledgename
        s.write(0x00);
        s.writeBit(0xAA); 			// mastername
        s.write(0x00);
        s.writeBit(0xB0); 			// altitude
        s.write(0x00);
        s.writeBit(0xB8);			// hitratio
        s.writeBit(-1);
        s.writeBit(0xC0); 			// safelevel
        s.write(0x00);
        s.writeBit(0xD0);	 		// weapon sprite
        s.write(0x00);
        s.writeBit(0xD8);	 		// couplestate
        s.write(0x00);
        s.writeBit(0xE0); 			// boundarylevelindex
        s.writeBit(0x00);
        s.writeBit(0xE8); 			// weakelemental
        s.write(0x00);
        s.writeBit(0xF0);			// manaratio
        s.writeBit(-1);
        s.writeBit(0xF8);			// botindex
        s.write(0x00);
        s.writeBit(0x100); 			// home server no
        s.write(0x00);
        s.writeH(0x00);
    }
}
