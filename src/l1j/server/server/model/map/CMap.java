// 지도의 경계와 타일 속성, 이동 가능 여부를 조회하는 공통 규칙을 정의한다.
package l1j.server.server.model.map;

import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.types.Point;

public abstract class CMap {
	private static CNullMap _nullMap = new CNullMap();

	protected CMap() {
	}

	public abstract int getId();
	public abstract void setId(int mapId);

	public abstract int getBaseMapId();
	public abstract int getX();

	public abstract int getY();

	public abstract int getWidth();

	public abstract int getHeight();

	public abstract int getTile(int x, int y);

	public abstract int getTestTile(int x, int y);

	public abstract int getOriginalTile(int x, int y);

	public abstract boolean isInMap(Point pt);

	public abstract boolean isInMap(int x, int y);

	public abstract boolean isPassable(Point pt);

	public abstract boolean isPassable(int x, int y);

	public abstract boolean isPassable(Point pt, int heading);

	public abstract boolean isUserPassable(int x, int y, int heading);

	public abstract boolean isPassable(int x, int y, int heading);

	public abstract void setPassable(Point pt, boolean isPassable);

	public abstract void setPassable(int x, int y, boolean isPassable);

	public abstract boolean isSafetyZone(Point pt);

	public abstract boolean isSafetyZone(int x, int y);

	public abstract boolean isCombatZone(Point pt);

	public abstract boolean isCombatZone(int x, int y);

	public abstract boolean isNormalZone(Point pt);

	public abstract boolean isNormalZone(int x, int y);

	public abstract boolean isArrowPassable(Point pt);

	public abstract boolean isArrowPassable(int x, int y);

	public abstract boolean isArrowPassable(Point pt, int heading);

	public abstract boolean isArrowPassable(int x, int y, int heading);

	public abstract boolean isUnderwater();

	public abstract CMap set_isUnderwater(boolean isUnderwater);

	public abstract boolean isMarkable();

	public abstract CMap set_isMarkable(boolean isMarkable);

	public abstract boolean isTeleportable();

	public abstract CMap set_isTeleportable(boolean isTeleportable);

	public abstract boolean isEscapable();

	public abstract CMap set_isEscapable(boolean isEscapable);

	public abstract boolean isUseResurrection();

	public abstract CMap set_isUseResurrection(boolean isUseResurrection);

	public abstract boolean isUsePainwand();

	public abstract CMap set_isUsePainwand(boolean isUsePainwand);

	public abstract boolean isEnabledDeathPenalty();

	public abstract CMap set_isEnabledDeathPenalty(boolean isEnabledDeathPenalty);

	public abstract boolean isTakePets();

	public abstract CMap set_isTakePets(boolean isTakePets);

	public abstract boolean isRecallPets();

	public abstract CMap set_isRecallPets(boolean isRecallPets);

	public abstract boolean isUsableItem();

	public abstract CMap set_isUsableItem(boolean isUsableItem);

	public abstract boolean isUsableSkill();

	public abstract CMap set_isUsableSkill(boolean isUsableSkill);

	public abstract boolean isFishingZone(int x, int y);

	public abstract boolean isExistDoor(int x, int y);

	public boolean isClosedDoorCached(int x, int y) {
		return false;
	}
	public boolean isTileBlocked(int x, int y) {
		return false;
	}
	public boolean isMovePassableGeo(int x, int y, int heading) {
		return false;
	}

	public boolean isMovePassableGeoNpc(int x, int y, int heading) {
		return false;
	}
	public void AdjustClosedDoor(int x, int y, int delta) {
	}

	public boolean isRayTraceable(int startX, int startY, int targetX, int targetY) {
		return false;
	}

	private final AtomicInteger _doorVersion = new AtomicInteger(0);

	public int getDoorVersion() {
	    return _doorVersion.get();
	}

	public void bumpDoorVersion() {
	    _doorVersion.incrementAndGet();
	}

	public abstract CTileMap copyMap(int a);

	public static CMap newNull() {
		return _nullMap;
	}

	public abstract String toString(Point pt);

	public boolean isNull() {
		return false;
	}

	public static boolean isTeleportable(int x, int y, int mapId){
		if( mapId == 4 && x >= 33469 && x <= 33528 && y >= 32839 && y <= 32869 ){
			return false;
		}
		return true;
	}

	public abstract CMap set_isRuler(boolean isRuler);

	public boolean isRuler(){
		return false;
	}
}

class CNullMap extends CMap {
	public CNullMap() {
	}

	@Override
	public int getId() {
		return 0;
	}

	@Override
	public int getX() {
		return 0;
	}

	@Override
	public int getY() {
		return 0;
	}

	@Override
	public int getWidth() {
		return 0;
	}

	@Override
	public int getHeight() {
		return 0;
	}

	@Override
	public int getTile(int x, int y) {
		return 0;
	}

	@Override
	public int getOriginalTile(int x, int y) {
		return 0;
	}

	@Override
	public boolean isInMap(int x, int y) {
		return false;
	}

	@Override
	public boolean isInMap(Point pt) {
		return false;
	}

	@Override
	public boolean isPassable(int x, int y) {
		return false;
	}

	@Override
	public boolean isUserPassable(int x, int y, int heading) {
		return false;
	}

	@Override
	public boolean isPassable(Point pt) {
		return false;
	}

	@Override
	public boolean isPassable(int x, int y, int heading) {
		return false;
	}

	@Override
	public boolean isPassable(Point pt, int heading) {
		return false;
	}

	@Override
	public void setPassable(int x, int y, boolean isPassable) {
	}

	@Override
	public void setPassable(Point pt, boolean isPassable) {
	}

	@Override
	public boolean isSafetyZone(int x, int y) {
		return false;
	}

	@Override
	public boolean isSafetyZone(Point pt) {
		return false;
	}

	@Override
	public boolean isCombatZone(int x, int y) {
		return false;
	}

	@Override
	public boolean isCombatZone(Point pt) {
		return false;
	}

	@Override
	public boolean isNormalZone(int x, int y) {
		return false;
	}

	@Override
	public boolean isNormalZone(Point pt) {
		return false;
	}

	@Override
	public boolean isArrowPassable(int x, int y) {
		return false;
	}

	@Override
	public boolean isArrowPassable(Point pt) {
		return false;
	}

	@Override
	public boolean isArrowPassable(int x, int y, int heading) {
		return false;
	}

	@Override
	public boolean isArrowPassable(Point pt, int heading) {
		return false;
	}

	@Override
	public boolean isUnderwater() {
		return false;
	}

	@Override
	public boolean isMarkable() {
		return false;
	}

	@Override
	public boolean isTeleportable() {
		return false;
	}

	@Override
	public boolean isEscapable() {
		return false;
	}

	@Override
	public boolean isUseResurrection() {
		return false;
	}

	@Override
	public boolean isUsePainwand() {
		return false;
	}

	@Override
	public boolean isEnabledDeathPenalty() {
		return false;
	}

	@Override
	public boolean isTakePets() {
		return false;
	}

	@Override
	public boolean isRecallPets() {
		return false;
	}

	@Override
	public boolean isUsableItem() {
		return false;
	}

	@Override
	public boolean isUsableSkill() {
		return false;
	}

	@Override
	public boolean isFishingZone(int x, int y) {
		return false;
	}

	@Override
	public boolean isExistDoor(int x, int y) {
		return false;
	}

	@Override
	public String toString(Point pt) {
		return "null";
	}

	@Override
	public boolean isNull() {
		return true;
	}

	@Override
	public CTileMap copyMap(int id){
		return null;
	}
	@Override
	public void setId(int mapId) {

	}

	@Override
	public int getBaseMapId() {
		return 0;
	}

	@Override
	public int getTestTile(int x, int y) {
		return 0;
	}

	@Override
	public CMap set_isUnderwater(boolean isUnderwater) {
		return this;
	}

	@Override
	public CMap set_isMarkable(boolean isMarkable) {
		return this;
	}

	@Override
	public CMap set_isTeleportable(boolean isTeleportable) {
		return this;
	}

	@Override
	public CMap set_isEscapable(boolean isEscapable) {
		return this;
	}

	@Override
	public CMap set_isUseResurrection(boolean isUseResurrection) {
		return this;
	}

	@Override
	public CMap set_isUsePainwand(boolean isUsePainwand) {
		return this;
	}

	@Override
	public CMap set_isEnabledDeathPenalty(boolean isEnabledDeathPenalty) {
		return this;
	}

	@Override
	public CMap set_isTakePets(boolean isTakePets) {
		return this;
	}

	@Override
	public CMap set_isRecallPets(boolean isRecallPets) {
		return this;
	}

	@Override
	public CMap set_isUsableItem(boolean isUsableItem) {
		return this;
	}

	@Override
	public CMap set_isUsableSkill(boolean isUsableSkill) {
		return this;
	}

	@Override
	public CMap set_isRuler(boolean isRuler) {
		return this;
	}

}
