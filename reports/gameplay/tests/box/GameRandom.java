package l1j.server.server.shared;
import boxcheck.Trace;
public final class GameRandom {
    public static int nextInt(int bound) {
        int value = Trace.roll % bound;
        Trace.drawCount++;
        Trace.add("draw:"+bound+":"+value);
        return value;
    }
}
