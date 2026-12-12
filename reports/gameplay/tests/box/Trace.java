package boxcheck;
import java.util.*;
public final class Trace {
    public static List<String> events = new ArrayList<>();
    public static boolean failFirst;
    public static int roll, drawCount;
    public static void add(String s){ events.add(s); }
    public static void acquired(String msg) {
        add(msg);
        if(failFirst) { failFirst=false; throw new IllegalStateException("injected"); }
    }
}
