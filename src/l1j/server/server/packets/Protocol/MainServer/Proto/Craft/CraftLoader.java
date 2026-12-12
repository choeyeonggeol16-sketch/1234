package l1j.server.server.packets.Protocol.MainServer.Proto.Craft;

import l1j.server.server.packets.Protocol.MainServer.Proto.CRecipeDB;

/** Existing entry point for callers that load the pack's craftinfo.dat. */
public final class CraftLoader {
    private CraftLoader() {}

    public static void load() {
        CRecipeDB.reload();
    }
}
