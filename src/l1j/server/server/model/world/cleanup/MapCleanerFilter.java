// 지도를 정리할 때 남겨 둘 객체를 판별하는 기준을 정의한다.
package l1j.server.server.model.world.cleanup;

import l1j.server.server.model.CWorldObject;

public interface MapCleanerFilter {
	public boolean isFilter(CWorldObject obj);
}
