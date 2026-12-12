package l1j.server.server.model.network.core.sc.packet;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class SC_NPCTalkReturn {

    public static boolean send(L1PcInstance pc,int id,String html){ return log("talk "+html); }
    public static boolean send(L1PcInstance pc,int id,String html,String[] args){ return log("talk "+html+" "+Arrays.toString(args)); }
    public static boolean sendList(L1PcInstance pc,int id,String html,List<String> args){
        return log("list "+html+" "+args.size()+" "+args);
    }
}
