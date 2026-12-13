// NPC 분류와 생성, 상인 배치, 잘못된 정의 재적용을 검사한다.
import gnu.trove.set.TIntSet;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.NpcSpawnTable;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.network.core.cs.packet.CS_GiveItem;
import l1j.server.server.templates.CNPCClassConst;

public final class NpcCheck {
    static void check(boolean ok, Object label) {
        if (!ok) throw new AssertionError(label);
    }
    static String hash(Object data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(data.toString().getBytes(StandardCharsets.UTF_8)));
    }
    static boolean direct(CNPCClassConst n) {
        try {
            CObjectDB.DirectNPCConstructor(n);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
    static void expect(Object npc, String type, Object label) {
        String actual = npc == null ? "null" : npc.getClass().getSimpleName();
        check(type.equals(actual), label + " expected " + type + " got " + actual);
    }
    static String catalog() throws Exception {
        Method give = CS_GiveItem.class.getDeclaredMethod("isNpcItemReceivable", CNPCClassConst.class);
        give.setAccessible(true);
        var roles = new TreeSet<String>();
        var seen = new TreeMap<Integer,String>();
        int gifts=0, warehouses=0, raw=0, keepers=0, merchants=0;
        try (var rows=CDefinitionScript.open("npc")) {
            while (rows.next()) {
                int id=rows.getInt("npcid");
                String impl=rows.getString("impl");
                var n=CObjectDB.GetNPC(id);
                check(n!=null && n.get_npcId()==id && impl.equals(n.getImpl()) && !impl.startsWith("L1"), id);
                roles.add(impl);
                int type=n.getCreationType();
                boolean accepts=(boolean)give.invoke(null,n);
                boolean warehouse=CObjectDB.IsWarehouseNPC(n);
                boolean canCreate=direct(n);
                if (accepts) gifts++;
                if (warehouse) warehouses++;
                if (canCreate) raw++;
                if (type==2) keepers++;
                if (type==9) merchants++;
                check(seen.put(id,impl+"/"+type+"/"+accepts+"/"+warehouse+"/"+canCreate+"/"
                        +CObjectDB.CreatesMonster(n)+"/"+CObjectDB.IsMonsterPrototype(n))==null,id);
            }
        }
        check(seen.size()==5000 && roles.size()==36 && gifts==2993 && warehouses==59
                && raw==4659 && keepers==1259 && merchants==64,"totals");
        return "npc="+seen.size()+" roles="+roles.size()+" gifts="+gifts+" warehouse="+warehouses
                +" direct="+raw+" shopkeepers="+keepers+" merchants="+merchants+" sha256="+hash(seen);
    }
    static void factories(Path current) throws Exception {
        var codes=new TreeMap<String,Integer>();
        for (var impl : Files.readAllLines(current)) codes.put(impl,CObjectDB.ResolveNPCType(impl));
        check(CObjectDB.ResolveNPCType(null)==0 && CObjectDB.ResolveNPCType("unknown")==1,"default");
        System.out.println("PASS current labels="+codes.size()+" sha256="+hash(codes));
        var base=CObjectDB.GetNPC(13).clone();
        for (String type : List.of("CMonster","CNPC","CDwarf","CFieldObject","CFurniture","CShopKeeper",
                "CMerchant","CDoor","CTeleporter","CAuctionBoard","CSignBoard","CControlTower","CNPCCashShop")) {
            base.setImpl(type);
            expect(CObjectDB.CreateNPC(base),type,type);
            if (direct(base)) expect(CObjectDB.DirectNPCConstructor(base).get(),type,type);
        }
        base.set_doppel(true);
        base.setImpl("CMonster");
        expect(CObjectDB.CreateNPC(base),"CDoppelganger","specialized");
        expect(CObjectDB.DirectNPCConstructor(base).get(),"CMonster","direct");
        base.setImpl("unsupported-custom");
        expect(CObjectDB.CreateNPC(base),"CMonster","fallback");
        check(!direct(base),"unknown direct");
        base.setImpl("cdwarf");
        check(CObjectDB.IsWarehouseNPC(base),"case insensitive");
        for (String label : List.of("CPet","CCompanion","CItem","User")) {
            base.setImpl(label);
            check(!direct(base) && base.getCreationType()<0 && CObjectDB.CreateNPC(base)==null,label);
        }
        int towers=0, signs=0, messages=0;
        try (var rows=CDefinitionScript.open("npc")) {
            while (rows.next()) {
                int id=rows.getInt("npcid");
                String impl=rows.getString("impl");
                String type;
                switch (impl) {
                    case "CControlTower" -> { type=impl; towers++; }
                    case "CSignBoard" -> { type=impl; signs++; }
                    case "CMJMessenger" -> { type="CMonster"; messages++; }
                    default -> { continue; }
                }
                expect(CObjectDB.CreateNPC(id),type,id);
            }
        }
        check(towers==8 && signs==17 && messages==2,"ID lookup");
        System.out.println("PASS factory roles=13 doppelganger direct fallback specialContext=4 byId=27");
    }
    static Object get(Object record, String key) throws Exception {
        Method method=record.getClass().getDeclaredMethod(key);
        method.setAccessible(true);
        return method.invoke(record);
    }
    static void spawns() throws Exception {
        Config.ALT_BASETOWN=Config.ALT_GMSHOP=Config.ALT_FISHEVENT=true;
        Config.하이네낚시=0;
        Method read=NpcSpawnTable.class.getDeclaredMethod("readDefinitions",boolean.class);
        read.setAccessible(true);
        var allKeepers=new TreeSet<Integer>();
        for (boolean only : new boolean[]{false,true}) {
            Object rows=read.invoke(null,only);
            var ids=(TIntSet)get(rows,"merchantIds");
            var seen=new TreeMap<Integer,String>();
            for (Object entry : (List<?>)get(rows,"makers")) {
                var maker=(CNpcMaker)entry;
                int id=maker.getId(), npcId=maker.getNpcId();
                boolean keeper=CObjectDB.GetNPC(npcId).getImpl().equalsIgnoreCase("CShopKeeper");
                check(keeper==ids.contains(id) && (!only || keeper),id);
                if (keeper && !only) allKeepers.add(id);
                check(seen.put(id,npcId+"/"+maker.getAmount()+"/"+keeper)==null,id);
            }
            check(!seen.isEmpty() && (!only || allKeepers.equals(seen.keySet())),only);
            var sorted=ids.toArray();
            Arrays.sort(sorted);
            System.out.println("PASS spawn merchantOnly="+only+" makers="+seen.size()+" merchantIDs="
                +ids.size()+" sha256="+hash(seen.toString()+Arrays.toString(sorted)));
        }
    }
    static void removed(Path file, Path invalid, boolean after) throws Exception {
        var template=CObjectDB.GetNPC(13).clone();
        var labels=Files.readAllLines(file);
        check(labels.size()==82,"removed labels");
        for (String impl : labels) {
            template.setImpl("CDwarf");
            int type=template.getCreationType();
            try {
                template.setImpl(impl);
                check(!after,impl);
            } catch (IllegalArgumentException ex) {
                check(after && ex.getMessage().contains(impl) && "CDwarf".equals(template.getImpl())
                       && template.getCreationType()==type,impl);
            }
        }
        var previous=CObjectDB.LoadNPC();
        var first=CObjectDB.GetNPC(1);
        System.setProperty("rkern.definition.npc",invalid.toString());
        try {
            CObjectDB.ReloadNPC();
            check(!after && CObjectDB.GetNPC(1).getCreationType()==2,"old merchant");
        } catch (IllegalArgumentException ex) {
            check(after && ex.getMessage().contains("NPC 1 ") && ex.getMessage().contains("L1Merchant"),ex);
            check(previous==CObjectDB.LoadNPC() && first==CObjectDB.GetNPC(1),"partial publish");
        } finally {
            System.clearProperty("rkern.definition.npc");
        }
        System.out.println("ALIAS "+(after?"rejected=82 invalidReloadRejected priorGenerationKept":"accepted=82 legacyReloadAccepted"));
    }
    public static void main(String[] args) throws Exception {
        if (args[0].equals("startup")) {
            try {
                CObjectDB.LoadNPC();
                throw new AssertionError("loaded an obsolete definition");
            } catch (ExceptionInInitializerError failure) {
                Throwable cause=failure.getCause();
                check(cause instanceof IllegalArgumentException && cause.getMessage().contains("NPC 1 ")
                        && cause.getMessage().contains("L1Merchant"),failure);
                System.out.println("PASS rejected invalid NPC on first load / " + cause.getMessage());
            }
            return;
        }
        CompanionClassInfo.do_load();
        String data=catalog();
        System.out.println("PASS "+data);
        factories(Path.of(args[1]));
        spawns();
        removed(Path.of(args[2]),Path.of(args[3]),args[0].equals("after"));
        var previous=CObjectDB.LoadNPC();
        CObjectDB.ReloadNPC();
        check(CObjectDB.LoadNPC()!=previous && catalog().equals(data),"valid reload");
        System.out.println("PASS valid reload");
    }
}
