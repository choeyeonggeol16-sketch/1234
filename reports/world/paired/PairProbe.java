package l1j.server.server.model;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.function.IntSupplier;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.map.CWorldMap;
import static l1j.server.server.model.WorldLoadCheck.*;

/** One worker per build. The driver runs one timed block at a time. */
public final class PairProbe {
    static void run() throws Exception {
        terrain=CWorldMap.getInstance().getMap((short)0);
        var grid=new LocalWorldMap();
        var users=new ArrayList<User>(512);
        for(int i=0;i<16384;i++)
            grid.enterSilently(object(new CWorldObject(),i+1,X+(i%128-64)*8,X+(i/128-64)*8));
        var origin=object(new CWorldObject(),50000,X,X);
        for(int n=0;n<128;n++) {
            int x=(n%16-8)*64+3, y=(n/16-4)*128+3;
            grid.enterSilently(object(new User(),20000+n,X+x,X+y));
        }
        for(int i=0;i<384;i++) {
            int x=(i%7-3)*7, y=((i/7)%7-3)*7;
            grid.enterSilently(object(new User(),30000+i,X+x,X+y));
        }
        var walker=object(new User(),60000,X+197,X+196);
        grid.enterSilently(walker);
        int[] step={0};
        IntSupplier move=()->{
            synchronized(walker) {
                int x=X+197+((++step[0]&1)<<3);
                grid.movePcSilently(walker,x,X+196,terrain);
                return walker.getX();
            }
        };
        var mixed=new LocalWorldMap();
        var objects=new ArrayList<CWorldObject>(1600);
        var pc=object(new User(),700000,X,X);
        mixed.enterSilently(pc);
        for(int i=0;i<1536;i++) {
            CWorldObject o=switch(i%4) {
                case 0 -> new User();
                case 1 -> new CItem();
                default -> new CWorldObject();
            };
            mixed.enterSilently(object(o,110000+i,X+(i<512?0:8),X));
        }
        IntSupplier[] jobs={
            ()->{grid.collectVisiblePlayers(origin,-1,users);return users.size();},
            move,
            ()->{move.getAsInt();grid.collectVisiblePlayers(walker,-1,users);return users.size();},
            ()->{mixed.queryNearby(pc,0,objects);return objects.size();},
            ()->{mixed.queryNearby(pc,10,objects);return objects.size();},
            ()->mixed.collectMoveBroadcastPlayers(pc,users)?users.size():-1
        };
        int[] counts={2000,12000,8000,1000,350,1000};
        var input=new BufferedReader(new InputStreamReader(System.in));
        check(meter.isThreadCpuTimeEnabled());
        System.out.println("READY");
        for(String line;(line=input.readLine())!=null;) {
            int op=Integer.parseInt(line), n=counts[op];
            IntSupplier job=jobs[op];
            long sum=0;
            long started=meter.getCurrentThreadCpuTime();
            for(int i=0;i<n;i++) sum+=job.getAsInt();
            long elapsed=meter.getCurrentThreadCpuTime()-started;
            sink=sum;
            System.out.println("BLOCK "+op+" "+sum+" "+elapsed/n);
        }
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
