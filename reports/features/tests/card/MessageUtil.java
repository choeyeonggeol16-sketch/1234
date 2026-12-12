package l1j.server.server.utils;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class MessageUtil {

    public static void toAllPlayers(String msg){log("all "+msg);}
    public static void greenMessageToAllPlayers(String msg){log("green "+msg);}
}
