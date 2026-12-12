package l1j.server.server.appcenter;

import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import l1j.server.server.appcenter.AppCenterService.Market;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.shop.PlayerPrivateStore;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;
import l1j.server.server.model.network.thread.CIOThreadCallback;

public final class MarketEquivalence {
    static final CWorld world = CWorld.getInstance();
    static final AppCenterMarketIndex index = new AppCenterMarketIndex();
    static final String[] labels = {"은빛 반지","은빛반지","Golden Ring","GOLDEN ring","빛나는 은빛 반지","치유 물약","사과","Ring A","은빛 반지"};
    static MessageDigest digest;
    static long queries,rows;
    static final class Merchant extends L1PcInstance {
        short map=800;
        final PlayerPrivateStore store=new PlayerPrivateStore();
        @Override public PlayerPrivateStore.State privateStoreState() {
            return store==null ? PlayerPrivateStore.initialState() : store.snapshot();
        }
        @Override public short getMapId(){return map;}
    }
    static void check(boolean value){ if(!value)throw new AssertionError(); }
    static void update(Merchant pc,int revision,boolean display) {
        var sells=new ArrayList<DynamicShopItem>();
        var buys=new ArrayList<DynamicShopItem>();
        for(int i=0;i<18;i++){
            var item=new DynamicShopItem();
            int k=(pc.getId()+i+revision)%labels.length;
            item.itemId=40000+k%5;
            item.invId=1;
            item.name=i==8||i==17?"초과 행":labels[k];
            item.enchant=i%3;
            item.count=(i==1?0:revision+1);
            item.price=(i==13?-1:100+revision+i%2);
            (i<9?sells:buys).add(item);
        }
        pc.store.open(sells,buys,null,display,null);
        index.mark(pc.getId());
    }
    static Merchant make(int id,String name) {
        var m=new Merchant();
        m.setId(id);m.setName(name);m.SetPos(32768,32768);
        world.storeObject(m);check(world.getPlayer(name)==m);update(m,0,false);
        return m;
    }
    static void verify(String term,String type,int limit){
        var values=index.find(term,type,limit);
        queries++;rows+=values.size();
        check(values.size()<=limit);
        digest.update((byte)values.size());
        for(var row:values){
            check(row.low>0 && row.quantity>0 && !row.name.equals("초과 행"));
            check(type==null || type.isEmpty() || type.equals(""+row.type));
            var line=row.name+"|"+row.seller+"|"+row.itemId+"|"+row.iconIndex+"|"+row.ownerId+"|"+row.order+"|"+row.type+"|"+row.enchant+"|"+row.low+"|"+row.high+"|"+row.quantity+"|"+row.x+"|"+row.y+"\n";
            digest.update(line.getBytes(StandardCharsets.UTF_8));
        }
    }
    static void checks(){
        for(String term:new String[]{"반지","은빛 반지","은빛반지","  ","ring","g olden","치유","누락","초과 행"})
            for(String type:new String[]{null,"","0","1","other"})
                for(int n:new int[]{1,21,41,201}) verify(term,type,n);
    }
    static List<Market> npcs(int n) {
        var list=new ArrayList<Market>();
        for(int i=0;i<n;i++)list.add(new Market(labels[i%labels.length],"점포"+(i%10),0,i%2,2,100+i%2,1,32768,32768,1,0,i));
        return list;
    }
    static void run()throws Exception{
        digest=MessageDigest.getInstance("SHA-256");
        var players=new ArrayList<Merchant>();
        for(int i=0;i<130;i++)players.add(make(10000+i,"점포"+i));
        var npc=npcs(117);
        index.refresh(world,List.of());
        check(index.find("",null,5000).size()==130*12);
        checks();
        index.refresh(world,npc);checks();
        for(int k=1;k<=10;k++){
            for(int i=0;i<players.size();i++){
                Merchant m=players.get(i);
                if((i+k)%7==0){m.store.close(null);index.mark(m.getId());}
                else if((i+k)%4==0)update(m,k,i%9==0);
                if(i%3==0){m.map=(short)(k%2==0?800:0);index.mark(m.getId());}
            }
            index.refresh(world,npc);checks();
        }
        Merchant old=players.get(0);
        world.removeObject(old);
        players.set(0,make(old.getId(),"교체상인"));
        index.refresh(world,npc);checks();
        Merchant sanitized=make(20000,"긴상인이름".repeat(8));
        index.refresh(world,npc);checks();
        world.removeObject(sanitized);index.mark(sanitized.getId());
        index.refresh(world,npcs(30050));checks();
        check(index.find("",null,30010).size()==30000);
        for(var pc:players){world.removeObject(pc);index.mark(pc.getId());}
        index.refresh(world,List.of());checks();
        check(index.find("",null,5000).isEmpty());
        System.out.printf("queries=%d rows=%d sha256=%s afterClose=0 cap=30000%n",queries,rows,HexFormat.of().formatHex(digest.digest()));
    }
    public static void main(String[] args)throws Exception{
        try {run();}finally{CIOThreadCallback.getInstance().shutdown();}
    }
}
