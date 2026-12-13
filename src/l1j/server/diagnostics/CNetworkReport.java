// 네트워크 처리 현황을 집계한다.
package l1j.server.diagnostics;

import l1j.server.Server;

public final class CNetworkReport {
    private CNetworkReport() { }

    public static String ReportPacketBufferUsage() {
        return Server.ReportPacketBufferUsage();
    }
}
