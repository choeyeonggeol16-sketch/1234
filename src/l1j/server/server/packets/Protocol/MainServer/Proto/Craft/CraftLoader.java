// 제작 데이터를 읽어 항목별로 등록한다.
package l1j.server.server.packets.Protocol.MainServer.Proto.Craft;

import l1j.server.server.packets.Protocol.MainServer.Proto.CRecipeDB;

public final class CraftLoader {
    private CraftLoader() {}

    public static void load() {
        CRecipeDB.reload();
    }
}
