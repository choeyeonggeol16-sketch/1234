package l1j.server.server.model.map;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import gnu.trove.map.hash.TLongIntHashMap;
import l1j.server.server.types.Point;

@SuppressWarnings("preview")
public class L1V1Map extends L1Map {

	private int _mapId;
	private int _baseMapId;
	private int _worldTopLeftX;
	private int _worldTopLeftY;
	private int _worldBottomRightX;
	private int _worldBottomRightY;

	private final CGeoData _terrain;
	private volatile Passability _passability;
	private int _mapWidth;
	private int _mapHeight;

	// Publish tile changes directly to movement readers without a lock or a slice allocation.
	private static final VarHandle DOOR_TILE = MemoryLayout.sequenceLayout(Integer.MAX_VALUE, ValueLayout.JAVA_BYTE)
			.varHandle(MemoryLayout.PathElement.sequenceElement());
	private volatile MemorySegment _closedDoorCache;
	private TLongIntHashMap closedDoorCounts;

	private boolean _isUnderwater;
	private boolean _isMarkable;
	private boolean _isTeleportable;
	private boolean _isEscapable;
	private boolean _isUseResurrection;
	private boolean _isUsePainwand;
	private boolean _isEnabledDeathPenalty;
	private boolean _isTakePets;
	private boolean _isRecallPets;
	private boolean _isUsableItem;
	private boolean _isUsableSkill;
	private boolean _is_ruler;
	private static final byte BITFLAG_IS_IMPASSABLE = (byte) 128; // 1000 0000

	protected L1V1Map() { _terrain = null; }

	public L1V1Map(int mapId, byte map[][], int worldTopLeftX,
			int worldTopLeftY, boolean underwater, boolean markable,
			boolean teleportable, boolean escapable, boolean useResurrection,
			boolean usePainwand, boolean enabledDeathPenalty, boolean takePets,
			boolean recallPets, boolean usableItem, boolean usableSkill, boolean isRuler) {
		_mapId = mapId;
		_baseMapId = mapId;

		_terrain = new CGeoData(map, worldTopLeftX, worldTopLeftY);
		_mapWidth = _terrain.width;
		_mapHeight = _terrain.height;
		_worldTopLeftX = _terrain.x;
		_worldTopLeftY = _terrain.y;

		_worldBottomRightX = worldTopLeftX + _mapWidth - 1;
		_worldBottomRightY = worldTopLeftY + _mapHeight - 1;

		_isUnderwater = underwater;
		_isMarkable = markable;
		_isTeleportable = teleportable;
		_isEscapable = escapable;
		_isUseResurrection = useResurrection;
		_isUsePainwand = usePainwand;
		_isEnabledDeathPenalty = enabledDeathPenalty;
		_isTakePets = takePets;
		_isRecallPets = recallPets;
		_isUsableItem = usableItem;
		_isUsableSkill = usableSkill;
		_is_ruler = isRuler;
	}

	/**
	 * CachedMapReader용 평탄 타일 생성자.
	 * flatMap의 배치는 기존 byte[x][y]를 x-major로 평탄화한 순서다.
	 */
	public L1V1Map(int mapId, byte[] flatMap, int mapWidth, int mapHeight,
			int worldTopLeftX, int worldTopLeftY,
			boolean underwater, boolean markable,
			boolean teleportable, boolean escapable, boolean useResurrection,
			boolean usePainwand, boolean enabledDeathPenalty, boolean takePets,
			boolean recallPets, boolean usableItem, boolean usableSkill, boolean isRuler) {

		_mapId = mapId;
		_baseMapId = mapId;
		_terrain = new CGeoData(flatMap, mapWidth, mapHeight, worldTopLeftX, worldTopLeftY);
		_mapWidth = _terrain.width;
		_mapHeight = _terrain.height;
		_worldTopLeftX = _terrain.x;
		_worldTopLeftY = _terrain.y;

		_worldBottomRightX = worldTopLeftX + _mapWidth - 1;
		_worldBottomRightY = worldTopLeftY + _mapHeight - 1;

		_isUnderwater = underwater;
		_isMarkable = markable;
		_isTeleportable = teleportable;
		_isEscapable = escapable;
		_isUseResurrection = useResurrection;
		_isUsePainwand = usePainwand;
		_isEnabledDeathPenalty = enabledDeathPenalty;
		_isTakePets = takePets;
		_isRecallPets = recallPets;
		_isUsableItem = usableItem;
		_isUsableSkill = usableSkill;
		_is_ruler = isRuler;
	}

	public L1V1Map(L1V1Map map) {
		_mapId = map._mapId;
		_baseMapId = map._baseMapId;

		_mapWidth = map._mapWidth;
		_mapHeight = map._mapHeight;
		_terrain = map._terrain;
		_passability = map.forkPassability();

		_worldTopLeftX = map._worldTopLeftX;
		_worldTopLeftY = map._worldTopLeftY;
		_worldBottomRightX = map._worldBottomRightX;
		_worldBottomRightY = map._worldBottomRightY;
	}

	public L1V1Map clone(int id){//레이드
		L1V1Map map = new L1V1Map(this);
		map._mapId = id;
		map._isUnderwater = _isUnderwater;
		map._isMarkable = _isMarkable;
		map._isTeleportable = _isTeleportable;
		map._isEscapable = _isEscapable;
		map._isUseResurrection = _isUseResurrection;
		map._isUsePainwand = _isUsePainwand;
		map._isEnabledDeathPenalty = _isEnabledDeathPenalty;
		map._isTakePets = _isTakePets;
		map._isRecallPets = _isRecallPets;
		map._isUsableItem = _isUsableItem;
		map._isUsableSkill = _isUsableSkill;
		map._is_ruler = _is_ruler;
		return map;
	}

	private long tileOffset(int ix, int iy) {
		return (long) ix * _mapHeight + iy;
	}

	private int rawTileLocal(int ix, int iy) {
		return effectiveTile(_terrain.tiles, _passability, tileOffset(ix, iy));
	}

	private static byte effectiveTile(MemorySegment tiles, Passability passability, long offset) {
		final byte base = tiles.get(ValueLayout.JAVA_BYTE, offset);
		return passability != null && passability.flips(offset) ? (byte) (base ^ BIT_IMPASSABLE) : base;
	}

	private Passability forkPassability() {
		// A pristine fork linearizes at the first read; it needs no lock.
		if (_passability == null) return null;
		synchronized (this) {
			final Passability snapshot = _passability;
			if (snapshot != null) snapshot.shared = true;
			return snapshot;
		}
	}

	public int accessTile(int x, int y) {
		if (!isInMap(x, y)) {
			return 0;
		}

		return rawTileLocal(x - _worldTopLeftX, y - _worldTopLeftY);
	}

	private int accessEdgeTile(int x, int y) {
		// Preserve virtual tile access for custom map subclasses.
		if (getClass() != L1V1Map.class) return accessTile(x, y);
		if (!isInMap(x, y)) return 0;
		return _terrain.tiles.get(ValueLayout.JAVA_BYTE, tileOffset(x - _worldTopLeftX, y - _worldTopLeftY));
	}

	private int accessOriginalTile(int x, int y) {
		return accessEdgeTile(x, y) & (~BITFLAG_IS_IMPASSABLE);
	}

	/** Returns an independent x-major copy of the effective map. */
	public synchronized byte[][] getRawTiles() {
		final byte[][] raw = new byte[_mapWidth][_mapHeight];
		for (int ix = 0; ix < _mapWidth; ix++) {
			MemorySegment.copy(_terrain.tiles, ValueLayout.JAVA_BYTE,
					(long) ix * _mapHeight, raw[ix], 0, _mapHeight);
		}
		final Passability passability = _passability;
		if (passability != null) passability.applyTo(null, raw, _mapHeight);
		return raw;
	}

	/** Writes the same effective bytes in the cache's x-major layout. */
	public synchronized void copyRawTilesTo(byte[] dst) {
		final int total = Math.multiplyExact(_mapWidth, _mapHeight);
		if (dst == null || dst.length < total) {
			throw new IllegalArgumentException("destination too small: required=" + total);
		}
		MemorySegment.copy(_terrain.tiles, ValueLayout.JAVA_BYTE, 0, dst, 0, total);
		final Passability passability = _passability;
		if (passability != null) passability.applyTo(dst, null, _mapHeight);
	}

	@Override
	public L1V1Map copyMap(int newMapId){//임시 추가
		return clone(newMapId);
	}

	@Override
	public int getId() {
		return _mapId;
	}

	@Override
	public int getX() {
		return _worldTopLeftX;
	}

	@Override
	public int getY() {
		return _worldTopLeftY;
	}

	@Override
	public int getWidth() {
		return _worldBottomRightX - _worldTopLeftX + 1;
	}

	@Override
	public int getHeight() {
		// TODO Auto-generated method stub
		return _worldBottomRightY - _worldTopLeftY + 1;
	}

	@Override
	public int getTile(int x, int y) {
		final int tile = rawTileLocal(x - _worldTopLeftX, y - _worldTopLeftY);
		if ((tile & BIT_IMPASSABLE) != 0) return 300;
		if (getClass() != L1V1Map.class) return accessOriginalTile(x, y);
		return isInMap(x, y) ? tile & 0x7F : 0;
	}

	@Override
	public int getOriginalTile(int x, int y) {
		return accessOriginalTile(x, y);
	}

	@Override
	public boolean isInMap(Point pt) {
		return isInMap(pt.getX(), pt.getY());
	}

	@Override
	public boolean isInMap(int x, int y) {
		if (_mapId == 4
				&& (x < 32520 || y < 32070 || (y < 32190 && x < 33950))) {
			return false;
		}
		return (_worldTopLeftX <= x && x <= _worldBottomRightX
				&& _worldTopLeftY <= y && y <= _worldBottomRightY);
	}

	@Override
	public boolean isPassable(Point pt) {
		return isPassable(pt.getX(), pt.getY());
	}

	@Override
	public boolean isPassable(int x, int y) {
		return isPassable(x, y - 1, 4) || isPassable(x + 1, y, 6)
				|| isPassable(x, y + 1, 0) || isPassable(x - 1, y, 2);
	}

	@Override
	public boolean isPassable(Point pt, int heading) {
		return isPassable(pt.getX(), pt.getY(), heading);
	}

	@Override
	public boolean isUserPassable(int x, int y, int heading)
	{
		int tile1 = accessEdgeTile(x, y);
		int tile2;

		switch(heading){
		case 0: tile2 = accessEdgeTile(x, y - 1); break;
		case 1: tile2 = accessEdgeTile(x + 1, y - 1); break;
		case 2: tile2 = accessEdgeTile(x + 1, y); break;
		case 3: tile2 = accessEdgeTile(x + 1, y + 1); break;
		case 4: tile2 = accessEdgeTile(x, y + 1); break;
		case 5: tile2 = accessEdgeTile(x - 1, y + 1); break;
		case 6: tile2 = accessEdgeTile(x - 1, y); break;
		case 7: tile2 = accessEdgeTile(x - 1, y - 1); 	break;
		default: return false;
		}

		switch(heading){
		case 0:{ return (tile1 & 0x02) == 0x02; }
		case 1:{
			int tile3 = accessEdgeTile(x, y - 1);
			int tile4 = accessEdgeTile(x + 1, y);
			return (tile1 & 0x02) == 0x02 && (tile3 & 0x01) == 0x01 || (tile1 & 0x01) == 0x01 && (tile4 & 0x02) == 0x02; }
		case 2:{ return (tile1 & 0x01) == 0x01; }
		case 3:{
			int tile3 = accessEdgeTile(x, y + 1);
			return (tile3 & 0x03) == 0x03 || (tile1 & 0x01) == 0x01 && (tile2 & 0x02) == 0x02;
		}
		case 4:{ return (tile2 & 0x02) == 0x02; }
		case 5:{
			int tile3 = accessEdgeTile(x, y + 1);
			int tile4 = accessEdgeTile(x - 1, y);
			return (tile2 & 0x01) == 0x01 && ( tile3 & 0x02 ) == 0x02 || (tile2 & 0x02) == 0x02 && (tile4 & 0x01) == 0x01; }
		case 6:{ return (tile2 & 0x01) == 0x01; }
		case 7:{
			int tile3 = accessEdgeTile(x - 1, y);
			return (tile3 & 0x03) == 0x03 || (tile1 & 0x02) == 0x02 && (tile2 & 0x01) == 0x01;
		}
		default:break;
		}

		return false;		
	}

	@Override
	public boolean isPassable(int x, int y, int heading) {
		int tile1 = accessEdgeTile(x, y);
		int tile2;

		switch(heading){
		case 0: tile2 = accessTile(x, y - 1); break;
		case 1: tile2 = accessTile(x + 1, y - 1); break;
		case 2: tile2 = accessTile(x + 1, y); break;
		case 3: tile2 = accessTile(x + 1, y + 1); break;
		case 4: tile2 = accessTile(x, y + 1); break;
		case 5: tile2 = accessTile(x - 1, y + 1); break;
		case 6: tile2 = accessTile(x - 1, y); break;
		case 7: tile2 = accessTile(x - 1, y - 1); 	break;
		default: return false;
		}

		if ((tile2 & BITFLAG_IS_IMPASSABLE) == BITFLAG_IS_IMPASSABLE) {
			return false;
		}

		switch(heading){
		case 0:{ return (tile1 & 0x02) == 0x02; }
		case 1:{
			int tile3 = accessEdgeTile(x, y - 1);
			int tile4 = accessEdgeTile(x + 1, y);
			return (tile1 & 0x02) == 0x02 && (tile3 & 0x01) == 0x01 || (tile1 & 0x01) == 0x01 && (tile4 & 0x02) == 0x02; }
		case 2:{ return (tile1 & 0x01) == 0x01; }
		case 3:{
			int tile3 = accessEdgeTile(x, y + 1);
			return (tile3 & 0x03) == 0x03 || (tile1 & 0x01) == 0x01 && (tile2 & 0x02) == 0x02;
		}
		case 4:{ return (tile2 & 0x02) == 0x02; }
		case 5:{
			int tile3 = accessEdgeTile(x, y + 1);
			int tile4 = accessEdgeTile(x - 1, y);
			return (tile2 & 0x01) == 0x01 && ( tile3 & 0x02 ) == 0x02 || (tile2 & 0x02) == 0x02 && (tile4 & 0x01) == 0x01; }
		case 6:{ return (tile2 & 0x01) == 0x01; }
		case 7:{
			int tile3 = accessEdgeTile(x - 1, y);
			return (tile3 & 0x03) == 0x03 || (tile1 & 0x02) == 0x02 && (tile2 & 0x01) == 0x01;
		}
		default:break;
		}

		return false;
	}

	@Override
	public void setPassable(Point pt, boolean isPassable) {
		setPassable(pt.getX(), pt.getY(), isPassable);
	}

	@Override
	public synchronized void setPassable(int x, int y, boolean isPassable) {
		if (!isInMap(x, y)) return;
		final long offset = tileOffset(x - _worldTopLeftX, y - _worldTopLeftY);
		final boolean baseBlocked = (_terrain.tiles.get(ValueLayout.JAVA_BYTE, offset) & BIT_IMPASSABLE) != 0;
		// XOR represents both blocking an open tile and opening a blocked tile.
		final boolean flip = baseBlocked == isPassable;
		Passability state = _passability;
		if (state == null) {
			if (flip) {
				final long size = _terrain.tiles.byteSize();
				final long wordCount = ((size - 1) >>> 6) + 1;
				final int pageCount = Math.toIntExact(((size - 1) >>> SparsePassability.PAGE_SHIFT) + 1);
				_passability = new SparsePassability(new PassabilityPage[pageCount], wordCount)
						.withFlip(offset, true);
			}
			return;
		}
		_passability = state.withFlip(offset, flip);
	}


	@Override
	public boolean isSafetyZone(Point pt) {
		return isSafetyZone(pt.getX(), pt.getY());
	}

	@Override
	public boolean isSafetyZone(int x, int y) {
		int tile = accessOriginalTile(x, y);

		return (tile & 0x30) == 0x10;
	}

	@Override
	public boolean isCombatZone(Point pt) {
		return isCombatZone(pt.getX(), pt.getY());
	}

	@Override
	public boolean isCombatZone(int x, int y) {
		int tile = accessOriginalTile(x, y);

		return (tile & 0x30) == 0x20;
	}

	@Override
	public boolean isNormalZone(Point pt) {
		return isNormalZone(pt.getX(), pt.getY());
	}

	@Override
	public boolean isNormalZone(int x, int y) {
		int tile = accessOriginalTile(x, y);
		return (tile & 0x30) == 0x00;
	}

	@Override
	public boolean isArrowPassable(Point pt) {
		return isArrowPassable(pt.getX(), pt.getY());
	}

	@Override
	public boolean isArrowPassable(int x, int y) {
		return (accessOriginalTile(x, y) & 0x0e) != 0;
	}

	@Override
	public boolean isArrowPassable(Point pt, int heading) {
		return isArrowPassable(pt.getX(), pt.getY(), heading);
	}

	@Override
	public boolean isArrowPassable(int x, int y, int heading) {
		int tile1 = accessEdgeTile(x, y);
		int tile2;
		int newX;
		int newY;

		switch(heading){
		case 0: tile2 = accessEdgeTile(x, y - 1); newX = x; newY = y - 1; break;
		case 1: tile2 = accessEdgeTile(x + 1, y - 1); newX = x + 1; newY = y - 1; break;
		case 2: tile2 = accessEdgeTile(x + 1, y); newX = x + 1; newY = y; break;
		case 3: tile2 = accessEdgeTile(x + 1, y + 1); newX = x + 1; newY = y + 1; break;
		case 4: tile2 = accessEdgeTile(x, y + 1); newX = x; newY = y + 1; break;
		case 5: tile2 = accessEdgeTile(x - 1, y + 1); newX = x - 1; newY = y + 1; break;
		case 6: tile2 = accessEdgeTile(x - 1, y); newX = x - 1; newY = y; break;
		case 7: tile2 = accessEdgeTile(x - 1, y - 1); newX = x - 1; newY = y - 1; break;
		default: return false;
		}

		if (isClosedDoorCached(newX, newY)) {
			return false;
		}

		switch(heading){
		case 0:{ return (tile1 & 0x08) == 0x08; }
		case 1:{ int tile3 = accessEdgeTile(x, y - 1); int tile4 = accessEdgeTile(x + 1, y); return (tile3 & 0x04) == 0x04 || (tile4 & 0x08) == 0x08; }
		case 2:{ return (tile1 & 0x04) == 0x04; }
		case 3:{ int tile3 = accessEdgeTile(x, y + 1); return (tile3 & 0x04) == 0x04; }
		case 4:{ return (tile2 & 0x08) == 0x08; }
		case 5:{ return (tile2 & 0x04) == 0x04 || (tile2 & 0x08) == 0x08; }
		case 6:{ return (tile2 & 0x04) == 0x04; }
		case 7:{ int tile3 = accessEdgeTile(x - 1, y); return (tile3 & 0x08) == 0x08; }
		default: break;
		}
		return false;
	}

	@Override
	public boolean isUnderwater() {
		return _isUnderwater;
	}

	@Override
	public boolean isMarkable() {
		return _isMarkable;
	}

	@Override
	public boolean isTeleportable() {
		return _isTeleportable;
	}

	@Override
	public boolean isEscapable() {
		return _isEscapable;
	}

	@Override
	public boolean isUseResurrection() {
		return _isUseResurrection;
	}

	@Override
	public boolean isUsePainwand() {
		return _isUsePainwand;
	}

	@Override
	public boolean isEnabledDeathPenalty() {
		return _isEnabledDeathPenalty;
	}

	@Override
	public boolean isTakePets() {
		return _isTakePets;
	}

	@Override
	public boolean isRecallPets() {
		return _isRecallPets;
	}

	@Override
	public boolean isUsableItem() {
		return _isUsableItem;
	}

	@Override
	public boolean isUsableSkill() {
		return _isUsableSkill;
	}

	@Override
	public boolean isRuler(){
		return _is_ruler;
	}

	@Override
	public boolean isFishingZone(int x, int y) {
		return accessOriginalTile(x, y) == 16;
	}

	@Override
	public boolean isExistDoor(int x, int y) {
		return isClosedDoorCached(x, y);
	}

	@Override
	public String toString(Point pt) {
		return "" + getOriginalTile(pt.getX(), pt.getY());
	} 
	@Override
	public void setId(int mapId) {
		_mapId = mapId;
	}

	@Override
	public int getBaseMapId() {
		return _baseMapId;
	}

	@Override
	public int getTestTile(int x, int y) {
		return rawTileLocal(x - _worldTopLeftX, y - _worldTopLeftY);
	}

	@Override
	public L1Map set_isUnderwater(boolean isUnderwater) {
		_isUnderwater = isUnderwater;
		return this;
	}

	@Override
	public L1Map set_isMarkable(boolean isMarkable) {
		_isMarkable = isMarkable;
		return this;
	}

	@Override
	public L1Map set_isTeleportable(boolean isTeleportable) {
		_isTeleportable = isTeleportable;
		return this;
	}

	@Override
	public L1Map set_isEscapable(boolean isEscapable) {
		_isEscapable = isEscapable;
		return this;
	}

	@Override
	public L1Map set_isUseResurrection(boolean isUseResurrection) {
		_isUseResurrection = isUseResurrection;
		return this;
	}

	@Override
	public L1Map set_isUsePainwand(boolean isUsePainwand) {
		_isUsePainwand = isUsePainwand;
		return this;
	}

	@Override
	public L1Map set_isEnabledDeathPenalty(boolean isEnabledDeathPenalty) {
		_isEnabledDeathPenalty = isEnabledDeathPenalty;
		return this;
	}

	@Override
	public L1Map set_isTakePets(boolean isTakePets) {
		_isTakePets = isTakePets;
		return this;
	}

	@Override
	public L1Map set_isRecallPets(boolean isRecallPets) {
		_isRecallPets = isRecallPets;
		return this;
	}

	@Override
	public L1Map set_isUsableItem(boolean isUsableItem) {
		_isUsableItem = isUsableItem;
		return this;
	}

	@Override
	public L1Map set_isUsableSkill(boolean isUsableSkill) {
		_isUsableSkill = isUsableSkill;
		return this;
	}

	private boolean rawDoorLocal(MemorySegment door, int ix, int iy) {
		return (byte) DOOR_TILE.getAcquire(door, tileOffset(ix, iy)) != 0;
	}

	private void rawDoorLocal(MemorySegment door, long tile, boolean closed) {
		DOOR_TILE.setRelease(door, tile, (byte) (closed ? 1 : 0));
	}

	@Override
	public boolean isTileBlocked(int x, int y) {
		return !isInMap(x, y) || (accessTile(x, y) & BITFLAG_IS_IMPASSABLE) != 0;
	}

	@Override
	public boolean isClosedDoorCached(int x, int y) {
		final MemorySegment door = _closedDoorCache;
		if (door == null || !isInMap(x, y)) return false;

		final int ix = x - _worldTopLeftX;
		final int iy = y - _worldTopLeftY;
		if ((ix | iy) < 0 || ix >= _mapWidth || iy >= _mapHeight) return false;

		return rawDoorLocal(door, ix, iy);
	}

	@Override
	public synchronized void AdjustClosedDoor(int x, int y, int delta) {
		if (!isInMap(x, y)) return;

		final int ix = x - _worldTopLeftX;
		final int iy = y - _worldTopLeftY;
		if ((ix | iy) < 0 || ix >= _mapWidth || iy >= _mapHeight) return;

		final long tile = tileOffset(ix, iy);
		if (closedDoorCounts == null) {
			if (delta <= 0) return;
			final TLongIntHashMap counts = new TLongIntHashMap();
			counts.put(tile, delta);
			final MemorySegment door = Arena.ofAuto().allocate((long) _mapWidth * _mapHeight, 1);
			rawDoorLocal(door, tile, true);
			// Publish only after the count and the first blocked tile are ready.
			closedDoorCounts = counts;
			_closedDoorCache = door;
			bumpDoorVersion();
			return;
		}
		final int previous = closedDoorCounts.get(tile);
		final int count = previous + delta;
		if (count < 0) throw new IllegalStateException("Unbalanced door collision at " + x + "," + y);
		if (count == 0) closedDoorCounts.remove(tile);
		else closedDoorCounts.put(tile, count);
		if ((previous == 0) != (count == 0)) {
			rawDoorLocal(_closedDoorCache, tile, count != 0);
			bumpDoorVersion();
		}
	}

	private static final int BIT_IMPASSABLE = 0x80; // 128

	@Override
	public boolean isRayTraceable(
	        final int startX,
	        final int startY,
	        final int targetX,
	        final int targetY) {

	    if (!isInMap(startX, startY)) return false;
	    if (startX == targetX && startY == targetY) return true;
	    if (!isInMap(targetX, targetY)) return false;

	    final MemorySegment raw = _terrain.tiles;
	    final MemorySegment door = _closedDoorCache;

	    final int offX = _worldTopLeftX;
	    final int offY = _worldTopLeftY;
	    final int w = _mapWidth;
	    final int h = _mapHeight;

	    int x = startX;
	    int y = startY;

	    final int dx = Math.abs(targetX - startX);
	    final int dy = Math.abs(targetY - startY);

	    final int sx = startX < targetX ? 1 : -1;
	    final int sy = startY < targetY ? 1 : -1;

	    int err = dx - dy;
	    int limit = dx + dy + 1;

	    while (limit-- > 0) {

	        if (x == targetX && y == targetY) {
	            return true;
	        }

	        final int prevX = x;
	        final int prevY = y;

	        final int e2 = err << 1;

	        if (e2 > -dy) {
	            err -= dy;
	            x += sx;
	        }

	        if (e2 < dx) {
	            err += dx;
	            y += sy;
	        }

	        final int ix1 = prevX - offX;
	        final int iy1 = prevY - offY;
	        final int ix2 = x - offX;
	        final int iy2 = y - offY;

	        if ((ix1 | iy1 | ix2 | iy2) < 0
	                || ix1 >= w
	                || ix2 >= w
	                || iy1 >= h
	                || iy2 >= h) {
	            return false;
	        }

	        /*
	         * 닫힌 문:
	         * 중간에 있는 문은 공격선을 막는다.
	         * 단, 최종 목적지 자체가 문이면 문을 공격할 수 있어야 하므로
	         * 마지막 타일의 closed-door는 허용한다.
	         */
	        final boolean finalStep =
	                x == targetX && y == targetY;

	        if (!finalStep
	                && door != null
	                && rawDoorLocal(door, ix2, iy2)) {
	            return false;
	        }

	        final int stepX = x - prevX;
	        final int stepY = y - prevY;

	        final int heading;

	        if (stepX == 0) {
	            heading = stepY < 0 ? 0 : 4;
	        } else if (stepY == 0) {
	            heading = stepX > 0 ? 2 : 6;
	        } else if (stepX > 0) {
	            heading = stepY < 0 ? 1 : 3;
	        } else {
	            heading = stepY > 0 ? 5 : 7;
	        }

	        /*
	         * 공격 LOS는 이동 비트(0x01 / 0x02)가 아니라
	         * 기존 Lineage arrow 비트(0x04 / 0x08)를 사용한다.
	         */
	        if (!isArrowStepPassableRaw(
	                raw,
	                ix1,
	                iy1,
	                ix2,
	                iy2,
	                heading,
	                w,
	                h)) {

	            return false;
	        }
	    }

	    return false;
	}


	/**
	 * isArrowPassable(x, y, heading)의 타일 비트 판정을
	 * door 체크 없이 그대로 수행한다.
	 *
	 * door는 isRayTraceable()에서 따로 처리한다.
	 * 그래야 중간 문은 차단하면서 최종 목적지인 문 자체는 공격 가능하다.
	 */
	private static boolean isArrowStepPassableRaw(
	        final MemorySegment raw,
	        final int ix1,
	        final int iy1,
	        final int ix2,
	        final int iy2,
	        final int heading,
	        final int w,
	        final int h) {

	    final int tile1 =
	            raw.get(
	                    ValueLayout.JAVA_BYTE,
	                    (long) ix1 * h + iy1) & 0xFF;

	    final int tile2 =
	            raw.get(
	                    ValueLayout.JAVA_BYTE,
	                    (long) ix2 * h + iy2) & 0xFF;

	    switch (heading) {

	    case 0: // N
	        return (tile1 & 0x08) != 0;

	    case 1: { // NE
	        final int iyN = iy1 - 1;
	        final int ixE = ix1 + 1;

	        if (iyN < 0 || ixE >= w) {
	            return false;
	        }

	        final int tileN =
	                raw.get(
	                        ValueLayout.JAVA_BYTE,
	                        (long) ix1 * h + iyN) & 0xFF;

	        final int tileE =
	                raw.get(
	                        ValueLayout.JAVA_BYTE,
	                        (long) ixE * h + iy1) & 0xFF;

	        return (tileN & 0x04) != 0
	                || (tileE & 0x08) != 0;
	    }

	    case 2: // E
	        return (tile1 & 0x04) != 0;

	    case 3: { // SE
	        final int iyS = iy1 + 1;

	        if (iyS >= h) {
	            return false;
	        }

	        final int tileS =
	                raw.get(
	                        ValueLayout.JAVA_BYTE,
	                        (long) ix1 * h + iyS) & 0xFF;

	        return (tileS & 0x04) != 0;
	    }

	    case 4: // S
	        return (tile2 & 0x08) != 0;

	    case 5: // SW
	        return (tile2 & 0x04) != 0
	                || (tile2 & 0x08) != 0;

	    case 6: // W
	        return (tile2 & 0x04) != 0;

	    case 7: { // NW
	        final int ixW = ix1 - 1;

	        if (ixW < 0) {
	            return false;
	        }

	        final int tileW =
	                raw.get(
	                        ValueLayout.JAVA_BYTE,
	                        (long) ixW * h + iy1) & 0xFF;

	        return (tileW & 0x08) != 0;
	    }

	    default:
	        return false;
	    }
	}

	private static final int[] DX8 = { 0, 1, 1, 1, 0, -1, -1, -1 };
	private static final int[] DY8 = { -1, -1, 0, 1, 1, 1, 0, -1 };


	@Override
	public boolean isMovePassableGeo(int x, int y, int heading) {
		if ((heading & ~7) != 0) return false;

		// 시작점은 보통 무조건 맵 안이지만, 꼬인 좌표 방지
		if (!isInMap(x, y)) return false;

		final int nx = x + DX8[heading];
		final int ny = y + DY8[heading];

		// isInMap 특수룰(맵4) 포함
		if (!isInMap(nx, ny)) return false;

		// 로컬 캐시
		final MemorySegment raw = _terrain.tiles;
		final int w = _mapWidth;
		final int h = _mapHeight;
		final int offX = _worldTopLeftX;
		final int offY = _worldTopLeftY;

		final int ix1 = x  - offX;
		final int iy1 = y  - offY;
		final int ix2 = nx - offX;
		final int iy2 = ny - offY;

		// bounds (비트 OR로 음수 빠른 체크)
		if ((ix1 | iy1 | ix2 | iy2) < 0) return false;
		if (ix1 >= w || ix2 >= w || iy1 >= h || iy2 >= h) return false;

		// 1) 문 닫힘 차단(목적지)
		final MemorySegment door = _closedDoorCache;
		if (door != null && rawDoorLocal(door, ix2, iy2)) return false;

		// 2) 목적지 벽 차단
		final int tile2 = effectiveTile(raw, _passability, (long) ix2 * h + iy2) & 0xFF;
		if ((tile2 & 0x80) != 0) return false;

		// 3) 방향 비트 로직
		final int tile1 = raw.get(ValueLayout.JAVA_BYTE, (long) ix1 * h + iy1) & 0xFF;

		switch (heading) {
		case 0:
			return (tile1 & 0x02) == 0x02;
		case 2:
			return (tile1 & 0x01) == 0x01;
		case 4:
			return (tile2 & 0x02) == 0x02;
		case 6:
			return (tile2 & 0x01) == 0x01;
		case 1: {
			// (x, y-1) and (x+1, y)
			final int ix3 = ix1;
			final int iy3 = iy1 - 1;
			final int ix4 = ix1 + 1;

			if (iy3 < 0 || ix4 >= w) return false;
			final int tile3 = raw.get(ValueLayout.JAVA_BYTE, (long) ix3 * h + iy3) & 0xFF;
			final int tile4 = raw.get(ValueLayout.JAVA_BYTE, (long) ix4 * h + iy1) & 0xFF;

			return (((tile1 & 0x02) == 0x02) && ((tile3 & 0x01) == 0x01))
					|| (((tile1 & 0x01) == 0x01) && ((tile4 & 0x02) == 0x02));
		}
		case 3: {
			// (x, y+1)
			final int iy3 = iy1 + 1;
			if (iy3 >= h) return false;
			final int tile3 = raw.get(ValueLayout.JAVA_BYTE, (long) ix1 * h + iy3) & 0xFF;

			return ((tile3 & 0x03) == 0x03)
					|| (((tile1 & 0x01) == 0x01) && ((tile2 & 0x02) == 0x02));
		}
		case 5: {
			// (x, y+1) and (x-1, y)
			final int iy3 = iy1 + 1;
			final int ix4 = ix1 - 1;

			if (iy3 >= h || ix4 < 0) return false;
			final int tile3 = raw.get(ValueLayout.JAVA_BYTE, (long) ix1 * h + iy3) & 0xFF;
			final int tile4 = raw.get(ValueLayout.JAVA_BYTE, (long) ix4 * h + iy1) & 0xFF;

			return (((tile2 & 0x01) == 0x01) && ((tile3 & 0x02) == 0x02))
					|| (((tile2 & 0x02) == 0x02) && ((tile4 & 0x01) == 0x01));
		}
		case 7: {
			// (x-1, y)
			final int ix3 = ix1 - 1;
			if (ix3 < 0) return false;
			final int tile3 = raw.get(ValueLayout.JAVA_BYTE, (long) ix3 * h + iy1) & 0xFF;

			return ((tile3 & 0x03) == 0x03)
					|| (((tile1 & 0x02) == 0x02) && ((tile2 & 0x01) == 0x01));
		}
		default:
			return false;
		}
	}


	@Override
	public boolean isMovePassableGeoNpc(int x, int y, int heading) {
		if ((heading & ~7) != 0) return false;
		if (!isInMap(x, y)) return false;

		final int nx = x + DX8[heading];
		final int ny = y + DY8[heading];
		if (!isInMap(nx, ny)) return false;

		final MemorySegment raw = _terrain.tiles;
		final Passability passability = _passability;
		final MemorySegment door = _closedDoorCache;
		final int offX = _worldTopLeftX;
		final int offY = _worldTopLeftY;
		final int w = _mapWidth;
		final int h = _mapHeight;

		final int ix1 = x  - offX;
		final int iy1 = y  - offY;
		final int ix2 = nx - offX;
		final int iy2 = ny - offY;

		if ((ix1 | iy1 | ix2 | iy2) < 0) return false;
		if (ix1 >= w || ix2 >= w || iy1 >= h || iy2 >= h) return false;

		// 목적지 문/벽 차단
		if (door != null && rawDoorLocal(door, ix2, iy2)) return false;

		final int tile2 = effectiveTile(raw, passability, (long) ix2 * h + iy2) & 0xFF;
		if ((tile2 & BIT_IMPASSABLE) != 0) return false;

		final int tile1 = raw.get(ValueLayout.JAVA_BYTE, (long) ix1 * h + iy1) & 0xFF;

		switch (heading) {
		case 0:  return (tile1 & 0x02) == 0x02; // N
		case 2:  return (tile1 & 0x01) == 0x01; // E
		case 4:  return (tile2 & 0x02) == 0x02; // S
		case 6:  return (tile2 & 0x01) == 0x01; // W

		// ----- 대각: 2개의 L자 후보 중 하나라도 성립하면 true -----
		case 1: { // NE: (x, y-1)=N tile, (x+1, y)=E tile
			final int ixN = ix1,     iyN = iy1 - 1;   // (x, y-1)
			final int ixE = ix1 + 1, iyE = iy1;       // (x+1, y)
			if (iyN < 0 || ixE >= w) return false;

			// 후보 A: N -> E
			boolean a = false;
			if ((tile1 & 0x02) != 0) { // 북 이동 비트
				if (door == null || !rawDoorLocal(door, ixN, iyN)) {
					final int tileN = effectiveTile(raw, passability, (long) ixN * h + iyN) & 0xFF;
					if ((tileN & BIT_IMPASSABLE) == 0 && (tileN & 0x01) != 0) { // N타일에서 E 가능
						a = true;
					}
				}
			}

			// 후보 B: E -> N
			boolean b = false;
			if ((tile1 & 0x01) != 0) { // 동 이동 비트
				if (door == null || !rawDoorLocal(door, ixE, iyE)) {
					final int tileE = effectiveTile(raw, passability, (long) ixE * h + iyE) & 0xFF;
					if ((tileE & BIT_IMPASSABLE) == 0 && (tileE & 0x02) != 0) { // E타일에서 N 가능(=0x02)
						b = true;
					}
				}
			}

			return a || b;
		}

		case 3: { // SE: (x, y+1)=S tile, (x+1, y)=E tile
			final int ixS = ix1,     iyS = iy1 + 1;   // (x, y+1)
			final int ixE = ix1 + 1, iyE = iy1;       // (x+1, y)
			if (iyS >= h || ixE >= w) return false;

			// 후보 A: S -> E
			boolean a = false;
			// S는 1스텝에서 목적지 타일이 (x,y+1)라서 tileS의 0x02가 필요
			if (door == null || !rawDoorLocal(door, ixS, iyS)) {
				final int tileS = effectiveTile(raw, passability, (long) ixS * h + iyS) & 0xFF;
				if ((tileS & BIT_IMPASSABLE) == 0 && (tileS & 0x02) != 0 && (tileS & 0x01) != 0) {
					// tileS가 S(0x02)도 되고, 그 자리에서 E(0x01)도 되어야 함
					a = true;
				}
			}

			// 후보 B: E -> S
			boolean b = false;
			if ((tile1 & 0x01) != 0) {
				if (door == null || !rawDoorLocal(door, ixE, iyE)) {
					final int tileE = effectiveTile(raw, passability, (long) ixE * h + iyE) & 0xFF;
					if ((tileE & BIT_IMPASSABLE) == 0 && (tile2 & 0x02) != 0) {
						// E타일은 벽/문만 확인(중간 스텝), S는 최종 목적지 tile2의 0x02
						b = true;
					}
				}
			}

			return a || b;
		}

		case 5: { // SW: (x, y+1)=S tile, (x-1, y)=W tile
			final int ixS = ix1,     iyS = iy1 + 1;   // (x, y+1)
			final int ixW = ix1 - 1, iyW = iy1;       // (x-1, y)
			if (iyS >= h || ixW < 0) return false;

			// 후보 A: S -> W (중간: tileS, 마지막: tile2(목적지))
			boolean a = false;
			if ((tile2 & 0x01) != 0) { // W는 목적지(tile2) 0x01
				if (door == null || !rawDoorLocal(door, ixS, iyS)) {
					final int tileS = effectiveTile(raw, passability, (long) ixS * h + iyS) & 0xFF;
					if ((tileS & BIT_IMPASSABLE) == 0 && (tileS & 0x02) != 0) {
						a = true;
					}
				}
			}

			// 후보 B: W -> S (중간: tileW, 마지막: tile2)
			boolean b = false;
			if (door == null || !rawDoorLocal(door, ixW, iyW)) {
				final int tileW = effectiveTile(raw, passability, (long) ixW * h + iyW) & 0xFF;
				if ((tileW & BIT_IMPASSABLE) == 0 && (tileW & 0x01) != 0 && (tile2 & 0x02) != 0) {
					b = true;
				}
			}

			return a || b;
		}

		case 7: { // NW: (x, y-1)=N tile, (x-1, y)=W tile
			final int ixN = ix1,     iyN = iy1 - 1;   // (x, y-1)
			final int ixW = ix1 - 1, iyW = iy1;       // (x-1, y)
			if (iyN < 0 || ixW < 0) return false;

			// 후보 A: N -> W (중간: tileN, 마지막: tile2)
			boolean a = false;
			if ((tile1 & 0x02) != 0 && (tile2 & 0x01) != 0) {
				if (door == null || !rawDoorLocal(door, ixN, iyN)) {
					final int tileN = effectiveTile(raw, passability, (long) ixN * h + iyN) & 0xFF;
					if ((tileN & BIT_IMPASSABLE) == 0) {
						a = true;
					}
				}
			}

			// 후보 B: W -> N (중간: tileW가 0x03, 마지막: tile2는 문/벽 이미 통과)
			boolean b = false;
			if (door == null || !rawDoorLocal(door, ixW, iyW)) {
				final int tileW = effectiveTile(raw, passability, (long) ixW * h + iyW) & 0xFF;
				if ((tileW & BIT_IMPASSABLE) == 0 && (tileW & 0x03) == 0x03) {
					b = true;
				}
			}

			return a || b;
		}

		default:
			return false;
		}
	}


	@Override
	public L1Map set_isRuler(boolean isRuler) {
		_is_ruler = isRuler;
		return this;
	}
	/** Map writers own the mutable state until a fork freezes it. */
	private abstract static class Passability {
		static final VarHandle WORD = MethodHandles.arrayElementVarHandle(long[].class);
		volatile boolean shared;

		abstract boolean flips(long offset);
		abstract Passability withFlip(long offset, boolean flip);
		abstract void applyTo(byte[] flat, byte[][] columns, int height);

		static void applyWord(long bits, long firstTile, byte[] flat, byte[][] columns, int height) {
			while (bits != 0) {
				long offset = firstTile + Long.numberOfTrailingZeros(bits);
				if (flat != null) flat[(int) offset] ^= BITFLAG_IS_IMPASSABLE;
				else columns[(int) (offset / height)][(int) (offset % height)] ^= BITFLAG_IS_IMPASSABLE;
				bits &= bits - 1;
			}
		}
	}

	/** A direct directory of dirty pages keeps sparse reads constant-time. */
	private static final class SparsePassability extends Passability {
		static final int PAGE_SHIFT = 10;
		private static final VarHandle PAGE = MethodHandles.arrayElementVarHandle(PassabilityPage[].class);
		final PassabilityPage[] pages;
		final long wordCount;
		private int usedPages;

		SparsePassability(PassabilityPage[] pages, long wordCount) {
			this.pages = pages;
			this.wordCount = wordCount;
		}

		@Override
		boolean flips(long offset) {
			PassabilityPage page = (PassabilityPage) PAGE.getAcquire(pages, (int) (offset >>> PAGE_SHIFT));
			return page != null && page.flips(offset);
		}

		@Override
		Passability withFlip(long offset, boolean flip) {
			int index = (int) (offset >>> PAGE_SHIFT);
			PassabilityPage page = pages[index];
			if ((page != null && page.flips(offset)) == flip) return this;

			SparsePassability working = shared ? copy() : this;
			page = working.pages[index];
			if (page == null) {
				page = new PassabilityPage();
				page.set(offset, true);
				++working.usedPages;
				PAGE.setRelease(working.pages, index, page);
				// Dense edits no longer benefit from a separate lookup per page.
				if (wordCount <= Integer.MAX_VALUE - 8L && working.usedPages >= (pages.length + 1) / 2)
					return working.toDense();
			} else {
				page.set(offset, flip);
				if (page.usedWords == 0) {
					PAGE.setRelease(working.pages, index, null);
					if (--working.usedPages == 0) return null;
				}
			}
			return working;
		}

		private SparsePassability copy() {
			PassabilityPage[] detached = new PassabilityPage[pages.length];
			for (int i = 0; i < pages.length; i++) {
				if (pages[i] != null) detached[i] = new PassabilityPage(pages[i]);
			}
			SparsePassability copy = new SparsePassability(detached, wordCount);
			copy.usedPages = usedPages;
			return copy;
		}

		private DensePassability toDense() {
			long[] words = new long[(int) wordCount];
			long used = 0;
			for (int i = 0; i < pages.length; i++) {
				PassabilityPage page = pages[i];
				if (page == null) continue;
				int first = i << (PAGE_SHIFT - 6);
				int count = Math.min(page.words.length, words.length - first);
				System.arraycopy(page.words, 0, words, first, count);
				for (int word = 0; word < count; word++) used += Long.bitCount(page.words[word]);
			}
			return new DensePassability(words, used);
		}

		@Override
		void applyTo(byte[] flat, byte[][] columns, int height) {
			for (int i = 0; i < pages.length; i++) {
				PassabilityPage page = pages[i];
				if (page == null) continue;
				long pageStart = (long) i << PAGE_SHIFT;
				for (int word = 0; word < page.words.length; word++)
					applyWord(page.words[word], pageStart + ((long) word << 6), flat, columns, height);
			}
		}
	}

	private static final class DensePassability extends Passability {
		final long[] words;
		private long used;

		DensePassability(long[] words, long used) {
			this.words = words;
			this.used = used;
		}

		@Override
		boolean flips(long offset) {
			long word = (long) WORD.getAcquire(words, (int) (offset >>> 6));
			return (word & (1L << (int) offset)) != 0;
		}

		@Override
		Passability withFlip(long offset, boolean flip) {
			int index = (int) (offset >>> 6);
			long before = words[index];
			long mask = 1L << (int) offset;
			long after = flip ? before | mask : before & ~mask;
			if (before == after) return this;
			long count = used + (flip ? 1 : -1);
			if (count == 0) return null;
			DensePassability working = shared ? new DensePassability(words.clone(), count) : this;
			working.used = count;
			WORD.setRelease(working.words, index, after);
			return working;
		}

		@Override
		void applyTo(byte[] flat, byte[][] columns, int height) {
			for (int i = 0; i < words.length; i++)
				applyWord(words[i], (long) i << 6, flat, columns, height);
		}
	}

	private static final class PassabilityPage {
		private static final int WORD_COUNT = 1 << (SparsePassability.PAGE_SHIFT - 6);
		final long[] words;
		int usedWords;

		PassabilityPage() {
			words = new long[WORD_COUNT];
		}

		PassabilityPage(PassabilityPage source) {
			words = source.words.clone();
			usedWords = source.usedWords;
		}

		boolean flips(long offset) {
			long word = (long) Passability.WORD.getAcquire(words, wordIndex(offset));
			return (word & (1L << (int) offset)) != 0;
		}

		void set(long offset, boolean flip) {
			int index = wordIndex(offset);
			long before = words[index];
			long mask = 1L << (int) offset;
			long after = flip ? before | mask : before & ~mask;
			if (before == 0) usedWords++;
			else if (after == 0) usedWords--;
			Passability.WORD.setRelease(words, index, after);
		}

		private static int wordIndex(long offset) {
			return (int) (offset >>> 6) & (WORD_COUNT - 1);
		}
	}
}
