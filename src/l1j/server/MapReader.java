// 지도 지형을 읽는 공통 절차를 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server;

import java.io.IOException;
import java.util.Map;

import l1j.server.server.model.map.CMap;

public abstract class MapReader {
	public abstract Map<Integer, CMap> read() throws IOException;

	public abstract CMap read(int id) throws IOException;

	public static MapReader getDefaultReader() {
		if (Config.CACHE_MAP_FILES) {
			return new CachedMapReader();
		}
		return new TextMapReader();
	}
}
