package l1j.server.server.model.item.function;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import l1j.server.server.model.Instance.*;
import l1j.server.server.templates.L1Item;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.utils.SupplementalItemIds;

public class RouteCheck {
    public static final List<Integer> lookups=new ArrayList<>();
    static final List<String> calls=new ArrayList<>();
    static final Set<String> handlers=new TreeSet<>();
    static CUserSocket client;
    static L1ItemInstance src,dst;
    static L1PcInstance pc;
    static int routes=0;
    public static void hit(String name,Object... values) {
        StringJoiner call=new StringJoiner(",",name+"(",")");
        for(Object a:values) {
            if(a==null)call.add("null");
            else if(a==client)call.add("client");
            else if(a==pc)call.add("pc");
            else if(a==src)call.add("source");
            else if(a==dst)call.add("target");
            else if(a instanceof Integer || a instanceof String)call.add(String.valueOf(a));
            else throw new AssertionError("wrong object identity");
        }
        calls.add(call.toString());
    }
    static L1ItemInstance item(int id,int type) {
        var result=new L1ItemInstance(); result.id=id;
        result.item=new L1Item(); result.item.id=type; return result;
    }
    static void test(PrintWriter out,int id,boolean mapped,int mode) {
        pc=new L1PcInstance(); client=new CUserSocket(); client.pc=pc;
        src=item(300,id); dst=item(301,708); pc.inv.src=src; pc.inv.dst=dst;
        int targetId=301;
        switch(mode) {
            case 0 -> {}
            case 1 -> targetId=0;
            case 2 -> targetId=404;
            case 3 -> targetId=300;
            case 4 -> pc.inv.src=item(src.id,id);
            case 5 -> pc.inv.src=null;
            case 6 -> client.pc=new L1PcInstance();
            case 7 -> src.item=null;
            case 8 -> pc.level=54;
            case 9 -> pc.elixirs=6;
            case 10 -> dst.item=null;
            case 11 -> client=null;
            case 12 -> src=null;
            case 13 -> pc=null;
            default -> throw new AssertionError();
        }
        calls.clear(); lookups.clear();
        SupplementalItemActions.use(client,pc,src,targetId);
        if(calls.size()>1)throw new AssertionError("multiple handlers "+id);
        if(mode==0) {
            if(mapped!=(!calls.isEmpty()))throw new AssertionError("unexpected dispatch "+id+" "+calls);
            if(mapped) {handlers.add(calls.getFirst().split("\\(")[0]);routes++;}
        }
        if(((mode>=4 && mode<=7) || mode>=11) && !calls.isEmpty())throw new AssertionError("ownership "+id);
        out.println(id+" "+mode+" "+lookups+" "+calls);
    }
    public static void main(String[] args)throws Exception {
        var root=Path.of(".");
        Set<Integer> mapped=new TreeSet<>(), ids=new TreeSet<>();
        for(String line:Files.readAllLines(root.resolve("ids.txt"))) {
            int id=Integer.parseInt(line); mapped.add(id); ids.add(id);
            ids.add(id-1); ids.add(id+1);
        }
        var f=SupplementalItemIds.class.getDeclaredField("ITEM_IDS");f.setAccessible(true);
        for(int id:(int[])f.get(null))ids.add(id);
        ids.addAll(List.of(-1,0,1,Integer.MIN_VALUE,Integer.MAX_VALUE));
        try (var out=new PrintWriter(Files.newBufferedWriter(root.resolve(args[0]+".txt")))) {
            for (int id:ids) for(int mode=0;mode<14;mode++) test(out,id,mapped.contains(id),mode);
        }
        System.out.println(args[0]+" mapped="+routes+" terminalCalls="+handlers.size()+" unmatched="+(ids.size()-mapped.size())+
            " ids="+ids.size()+" scenarios=14 cases="+(ids.size()*14));
    }
}
