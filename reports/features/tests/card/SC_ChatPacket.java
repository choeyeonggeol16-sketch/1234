package l1j.server.server.model.network.core.sc.packet;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class SC_ChatPacket {

    public static boolean sendDirect(L1PcInstance pc,L1PcInstance t,String msg){return log("direct "+msg);}
    public static boolean sendDirect(L1PcInstance pc,L1PcInstance t,String msg,int mode){return log("direct"+mode+" "+msg);}
}
