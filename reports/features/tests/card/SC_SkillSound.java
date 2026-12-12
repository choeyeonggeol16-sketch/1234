package l1j.server.server.model.network.core.sc.packet;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class SC_SkillSound {

    public static boolean send(L1PcInstance pc,int id,int sound){return log("sound "+id+" "+sound);}
    public static void broadcast(L1Character pc,int id,int sound){log("broadcast "+id+" "+sound);}
    public static long pack(int id,int sound){return ((long)id<<32)|sound;}
    public static void sendPacked(L1Character pc,long sound){log("packed "+sound);}
    public static void broadcastPacked(L1Character pc,long sound){log("bpacked "+sound);}
}
