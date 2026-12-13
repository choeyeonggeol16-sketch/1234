package l1j.server.diagnostics;

import l1j.server.Server;

/** The live backlog remains available when packet timing is disabled. */
public final class CNetworkReport {
    private CNetworkReport() { }

    public static String ReportPacketBufferUsage() {
        return Server.ReportPacketBufferUsage();
    }
}
