// 작업 스레드마다 경로 탐색기를 하나씩 만들어 재사용한다.
package l1j.server.server.model.npc.ai;

import l1j.server.server.model.ai.core.PathFinder;

public class AstarProvider {

    private static final ThreadLocal<PathFinder> ASTAR_THREAD_LOCAL = ThreadLocal.withInitial(() -> new PathFinder());

    public static PathFinder get() {
        return ASTAR_THREAD_LOCAL.get();
    }
}
