package l1j.server.server.model;

import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.types.Rectangle;

public class CMapArea extends Rectangle {

    // map 객체는 필요할 때만 resolve
    private volatile CMap _map;     // lazy cache
    private short _mapId;

    public CMapArea(int left, int top, int right, int bottom, int mapId) {
        super(left, top, right, bottom);
        _mapId = (short) mapId;
        _map = null; // lazy
    }

    public int getMapId() {
        return _mapId;
    }

    public void setMapId(int mapId) {
        _mapId = (short) mapId;
        _map = null; // invalidate cache
    }

    /** 정말 맵 객체가 필요한 경우만 resolve */
    public CMap getMap() {
        CMap m = _map;
        if (m == null || m.getId() != _mapId) { 
            m = CWorldMap.getInstance().getMap(_mapId);
            _map = m;
        }
        return m;
    }

    /** 기존 호환: map 객체 직접 세팅 */
    public void setMap(CMap map) {
        _map = map;
        _mapId = (map != null) ? (short) map.getId() : 0;
    }

    /** 가장 빠른 형태: CLocation 생성도 안 함 */
    public boolean contains(int x, int y, int mapId) {
        if ((short) mapId != _mapId) return false;
        return super.contains(x, y);
    }

    /** 기존 API 호환 */
    public boolean contains(CLocation loc) {
        if (loc == null) return false;
        if (loc.getMapId() != _mapId) return false;
        return super.contains(loc);
    }
}
