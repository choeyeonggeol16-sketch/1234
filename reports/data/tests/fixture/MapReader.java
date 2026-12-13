package l1j.server;

import java.io.IOException;
import java.util.Map;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;

public abstract class MapReader {
    public abstract Map<Integer,CMap> read() throws IOException;
    public abstract CMap read(int id) throws IOException;
    public static MapReader getDefaultReader() {
        return new MapReader() {
            public Map<Integer,CMap> read() { return Map.of(0, read(0)); }
            public CMap read(int id) {
                return new CTileMap(id, new byte[64][64], 32736, 32736,
                    false,true,true,true,true,true,true,true,true,true,true,false);
            }
        };
    }
}
