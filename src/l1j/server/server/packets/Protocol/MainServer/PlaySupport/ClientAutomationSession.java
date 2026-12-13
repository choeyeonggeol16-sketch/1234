// 사용자별 자동 사냥의 실행 상태와 남은 시간을 관리한다.
package l1j.server.server.packets.Protocol.MainServer.PlaySupport;

public record ClientAutomationSession(int mode, int playerStamp, int mapId,
        long deadlineNanos, int quotaCharId, long quotaDayStartMs, long quotaToken, long quotaExpiresMs, long quotaNextResetMs) {
    public static final ClientAutomationSession SERVER = new ClientAutomationSession(0, 0, 0, 0L);

    public ClientAutomationSession(int mode, int playerStamp, int mapId, long deadlineNanos) {
        this(mode, playerStamp, mapId, deadlineNanos, 0, 0L, 0L, 0L, 0L);
    }

    public ClientAutomationSession(int mode, int playerStamp, int mapId, long deadlineNanos,
            int quotaCharId, long quotaDayStartMs, long quotaToken) {
        this(mode, playerStamp, mapId, deadlineNanos, quotaCharId, quotaDayStartMs, quotaToken, 0L, 0L);
    }

    public boolean clientDriven() { return this != SERVER; }

    public int remainingSeconds(long nowNanos) {
        long remaining = deadlineNanos - nowNanos;
        return remaining <= 0L ? 0 : (int) ((remaining + 999_999_999L) / 1_000_000_000L);
    }
}
