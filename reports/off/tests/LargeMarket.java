package l1j.server.server.appcenter;
import java.security.MessageDigest;
import java.util.*;
import static l1j.server.server.appcenter.MarketEquivalence.*;
import l1j.server.server.model.network.thread.CIOThreadCallback;

public final class LargeMarket {
    public static void main(String[] args) throws Exception {
        try {
            digest=MessageDigest.getInstance("SHA-256");
            var sellers=new ArrayList<Merchant>();
            for(int i=0;i<2510;i++) sellers.add(make(51000+i,"상인"+i));
            var npc=npcs(150);
            index.refresh(world,npc);
            var full=index.find("",null,30100);
            check(full.size()==30000 && full.stream().allMatch(m->m.ownerId!=0));
            verify("","",30100);
            checks();
            for (int i=0;i<20;i++){
                var m=sellers.get(i);
                world.removeObject(m);
                index.mark(m.getId());
            }
            index.refresh(world,npc);
            var cut=index.find("",null,30100);
            check(cut.size()==30000 && cut.stream().filter(m->m.ownerId==0).count()==120);
            verify("","",30100);
            checks();
            for(var m:sellers){
                if (world.findObject(m.getId())==m)world.removeObject(m);
                index.mark(m.getId());
            }
            index.refresh(world,List.of());
            check(index.find("",null,1).isEmpty());
            System.out.printf("merchants=2510 rows=%d limit=30000 NPCsAfterClose=120 sha256=%s afterClose=0%n",
                rows,HexFormat.of().formatHex(digest.digest()));
        }finally{CIOThreadCallback.getInstance().shutdown();}
    }
}
