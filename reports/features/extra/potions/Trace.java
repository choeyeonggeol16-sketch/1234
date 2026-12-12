package test;
import java.util.*;
public final class Trace {
    public static final List<String> log=new ArrayList<>();
    public static boolean fail;
    public static boolean emit(String event) {
        log.add(event);
        if(fail)throw new IllegalStateException("injected");
        return true;
    }
}
