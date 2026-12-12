package l1j.server.server.utils;
import boxcheck.Trace;
public final class MessageUtil {
    public static void toAllPlayers(String msg){ Trace.add("players:"+msg); }
    public static void greenMessageToAllPlayers(String msg){ Trace.add("playersGreen:"+msg); }
}
