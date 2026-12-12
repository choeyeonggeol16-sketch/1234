package l1j.server;

import java.io.IOException;
import java.util.Map;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1V1Map;

public abstract class MapReader {
    public abstract Map<Integer,L1Map> read() throws IOException;
    public abstract L1Map read(int id) throws IOException;
    public static MapReader getDefaultReader() {
        return new MapReader() {
            public Map<Integer,L1Map> read() { return Map.of(0, read(0)); }
            public L1Map read(int id) {
                return new L1V1Map(id, new byte[64][64], 32736, 32736,
                    false,true,true,true,true,true,true,true,true,true,true,false);
            }
        };
    }
}
