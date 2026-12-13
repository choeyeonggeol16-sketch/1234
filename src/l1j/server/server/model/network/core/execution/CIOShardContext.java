// 현재 스레드가 담당하는 입출력 작업 구역을 추적한다.
package l1j.server.server.model.network.core.execution;

public final class CIOShardContext {

    private static final ThreadLocal<Integer> CURRENT_SHARD =
            new ThreadLocal<>();

    private CIOShardContext() {
    }

    public static int currentShardIndex() {
        final Integer shard =
                CURRENT_SHARD.get();

        return shard != null
                ? shard.intValue()
                : -1;
    }

    public static void enterShard(int shardIndex) {
        if (shardIndex < 0) {
            throw new IllegalArgumentException(
                    "shardIndex < 0");
        }

        CURRENT_SHARD.set(
                Integer.valueOf(shardIndex));
    }

    public static void exitShard() {
        CURRENT_SHARD.remove();
    }

    public static void leaveSharedTurn() {
        CURRENT_SHARD.set(null);
    }
}
