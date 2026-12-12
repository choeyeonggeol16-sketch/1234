package l1j.server.server.utils;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class DelaySender {
    public static void sendGreen(L1PcInstance pc,String msg,long ms){log("delay "+ms+" "+msg);}
}
