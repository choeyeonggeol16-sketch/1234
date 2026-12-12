package cardtest;
import java.util.*;
public final class Trace {
    public static List<String> events = new ArrayList<>();
    public static boolean safe,commit;
    public static int dice,draw;
    public static boolean log(String s){ events.add(s); return true; }
}
