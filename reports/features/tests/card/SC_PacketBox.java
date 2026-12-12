package l1j.server.server.model.network.core.sc.packet;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class SC_PacketBox {
    public static boolean send(L1PcInstance pc,int mode,String msg){return log("box "+mode+" "+msg);}
}
