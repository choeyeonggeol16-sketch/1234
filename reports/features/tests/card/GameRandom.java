package l1j.server.server.shared;
import static cardtest.Trace.*;
import java.util.*;
import l1j.server.server.Account;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CServerTimer;

public final class GameRandom {

    public static int nextInt(int n){
        int value = (n==100 ? dice : draw) % n;
        log("random "+n+" "+value);
        return value;
    }
    public static void shufflePrefix(int[] values,int size,int count){
        log("shuffle "+count+" "+Arrays.toString(Arrays.copyOf(values,size)));
        for(int i=0;i<count;i++){int j=size-1;int tmp=values[i];values[i]=values[j];values[j]=tmp;}
    }
}
