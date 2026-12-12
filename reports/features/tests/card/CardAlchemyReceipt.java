package l1j.server.server.model.item.Card;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class CardAlchemyReceipt {

    public static boolean submit(L1PcInstance pc,Account acc,int cost,int item,int tier,int a,int b,int c,int d,int selected,Runnable done){
        log("receipt "+cost+" "+item+" "+tier+" "+a+" "+b+" "+c+" "+d+" "+selected);
        if(!commit) return false;
        for (int id : new int[]{a,b,c,d}) if (id!=0) acc.setTransformCard(id,acc.getTransformCard(id)-1);
        acc.setInfo_card_a(0);acc.setInfo_card_b(0);acc.setInfo_card_c(0);acc.setInfo_card_d(0);
        log("replay");
        done.run();
        return true;
    }
}
