package l1j.server.server.utils;

/** Only the trap subprocess uses this endpoint. No NPCs are created. */
public final class CSpawnUtil {
    public static int calls;
    public static void spawn5(int x,int y,short map,int heading,int npcId,int radius,boolean wand) {
        if(x!=32768 || y!=32768 || map!=0 || heading!=5 || radius!=4 || wand || npcId<7000056 || npcId>7000060)
            throw new AssertionError("unexpected trap spawn");
        ++calls;
    }
}
