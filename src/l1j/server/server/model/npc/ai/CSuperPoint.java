package l1j.server.server.model.npc.ai;

/** Read-only cyclic path shared by every visit to this named spawn. */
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

    // Lazy, owner-local. Interrupted patrols remember only a numeric cursor.
    // Neither an old script generation nor an NPC is retained by this object.
    public static final class MoveSuperPointContext {
        public long generation;
        public long resumeAt;
        public int index;
        public int blocked;
    }
}
