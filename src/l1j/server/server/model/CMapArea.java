// 지도의 특정 영역에 좌표가 포함되는지 판정한다.
package l1j.server.server.model;

import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.types.Rectangle;

public class CMapArea extends Rectangle {

    private volatile CMap _map;
    private short _mapId;

    public CMapArea(int left, int top, int right, int bottom, int mapId) {
        super(left, top, right, bottom);
        _mapId = (short) mapId;
        _map = null;
    }

    public int getMapId() {
        return _mapId;
    }

    public void setMapId(int mapId) {
        _mapId = (short) mapId;
        _map = null;
    }

    public CMap getMap() {
        CMap m = _map;
        if (m == null || m.getId() != _mapId) {
            m = CWorldMap.getInstance().getMap(_mapId);
            _map = m;
        }
        return m;
    }

    public void setMap(CMap map) {
        _map = map;
        _mapId = (map != null) ? (short) map.getId() : 0;
    }

    public boolean contains(int x, int y, int mapId) {
        if ((short) mapId != _mapId) return false;
        return super.contains(x, y);
    }

    public boolean contains(CLocation loc) {
        if (loc == null) return false;
        if (loc.getMapId() != _mapId) return false;
        return super.contains(loc);
    }
}
