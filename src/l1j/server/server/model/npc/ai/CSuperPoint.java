// NPC가 따라갈 경로의 경유지 정보와 순서를 담는다.
package l1j.server.server.model.npc.ai;

public final class CSuperPoint {
    public record SuperPointNode(int x, int y, int delay, int socialNumber, String message) {}

    private final SuperPointNode[] points;
    private final int mapId;
    private final long generation;

    CSuperPoint(SuperPointNode[] points, int mapId, long generation) {
        this.points = points;
        this.mapId = mapId;
        this.generation = generation;
    }

    public SuperPointNode GetPath(int index) { return points[index]; }
    public int Size() { return points.length; }
    public long Generation() { return generation; }
    int MapId() { return mapId; }

    public static final class MoveSuperPointContext {
        public long generation;
        public long resumeAt;
        public int index;
        public int blocked;
    }
}
