package l1j.server.server.model.character.transform;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class CTransform {

    public static void TransformWithCost(L1PcInstance pc,int sprite,int time,TransformType type,boolean flag,int id,int num,Runnable done){
        log("transform "+sprite+" "+time+" "+type+" "+flag+" "+id+" "+num);
        if(done!=null) done.run();
    }
}
