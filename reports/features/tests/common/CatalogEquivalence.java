package l1j.server.server.model.world.trap;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Supplier;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.network.core.cs.packet.CS_GiveItem;

public class CatalogEquivalence {
    static boolean updated;
    static final Map<String,String> exceptions=Map.of(
        "L1Merchant","CShopKeeper","L1NpcShop","CMerchant","L1Npc","CNPC","L1Doll","CMagicDoll",
        "L1Pc","User","MJL1Tower","CMJTower","MJMessenger","CMJMessenger","Messenger","CMessenger");
    static String name(String original){
        var base=original.endsWith("Instance") ? original.substring(0,original.length()-8) : original;
        return exceptions.getOrDefault(base,base.startsWith("L1") ? "C"+base.substring(2):base);
    }
    static String hash(SortedMap<Integer,String> types)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(types.toString().getBytes(StandardCharsets.UTF_8)));
    }
    static void check(boolean condition,String issue){if(!condition)throw new AssertionError(issue);}
    static Class<?> template;
    static Method warehouse,direct,give;
    static boolean raw(Object npc,String impl)throws Exception{
        if(updated){
            try{direct.invoke(null,npc);return true;}
            catch(InvocationTargetException failure){if(failure.getCause() instanceof IllegalArgumentException)return false;throw failure;}
        }
        try{
            var cl=Class.forName("l1j.server.server.model.Instance."+impl+"Instance",false,template.getClassLoader());
            cl.getConstructor(template);
            return CObjectDB.class.getMethod("CreateNPC",int.class).getReturnType().isAssignableFrom(cl);
        }catch(ReflectiveOperationException missing){return false;}
    }
    static void npc()throws Exception{
        template=CObjectDB.class.getMethod("GetNPC",int.class).getReturnType();
        give=CS_GiveItem.class.getDeclaredMethod("isNpcItemReceivable",template);give.setAccessible(true);
        if(updated){
            warehouse=CObjectDB.class.getMethod("IsWarehouseNPC",template);
            direct=CObjectDB.class.getMethod("DirectNPCConstructor",template);
        }
        var all=new TreeMap<Integer,String>();
        var kinds=new TreeMap<String,Integer>();
        int gifts=0,dwarfs=0,constructors=0,merchants=0,shops=0;
        try(var rows=CDefinitionScript.open("npc")){
            while(rows.next()){
                int id=rows.getInt("npcid");
                String impl=rows.getString("impl");
                var n=CObjectDB.GetNPC(id);
                check(n!=null && impl.equals(n.getImpl()),"missing template "+id);
                int type=n.getCreationType();
                String normalized=name(impl);
                Integer prior=kinds.putIfAbsent(normalized,type);
                check(prior==null || prior==type,"type collision "+normalized);
                boolean accepted=(boolean)give.invoke(null,n);
                boolean dwarf=updated?(boolean)warehouse.invoke(null,n):"L1Dwarf".equalsIgnoreCase(impl);
                boolean raw=raw(n,impl);
                if(accepted)gifts++;
                if(dwarf)dwarfs++;
                if(raw)constructors++;
                if(type==2)merchants++;
                if(type==9)shops++;
                all.put(id,normalized+"/"+type+"/"+accepted+"/"+dwarf+"/"+raw+"/"+CObjectDB.CreatesMonster(n));
            }
        }
        check(all.size()==5000 && merchants==1259 && shops==64 && dwarfs==59,"catalog totals");
        System.out.println("npc="+all.size()+" roles="+kinds.size()+" shopKeepers="+merchants+" merchants="+shops+" warehouse="+dwarfs+" gifts="+gifts+" direct="+constructors);
        System.out.println("npcIdToRole="+hash(all));
        String[] old={"L1Monster","L1Merchant","L1Npc","L1Teleporter","L1Housekeeper","L1FieldObject","L1Guard","L1Effect",
          "L1NpcShop","L1Dwarf","L1CastleGuard","L1People","L1Door","L1Board","L1Furniture","L1Signboard","L1Scarecrow","L1Tower",
          "L1Quest","L1Cata","L1Guardian","L1RaidPortal","L1RaidDoor","L1Crown","L1AuctionBoard","L1TowerFromLfc","L1Request",
          "L1NpcCashShop","L1MobTrap","Messenger","L1Doppelganger","L1Doll","L1Support","L1Summon","L1Companion","L1Follower",
          "L1ClanJoin","L1Manager","L1Trap","L1Pc","L1Item","L1Pet","L1EventTower","MJL1Tower","MJMessenger","L1EventCrown",
          "L1EventTower1","L1EventCrown1","L1MJRaidPoison","L1MagicScarecrow"};
        for(int i=0;i<old.length;i++){
            int expected=i==25?-1:i<31?i+1:i<42?-1:1;
            check(CObjectDB.ResolveNPCType(old[i])==expected && CObjectDB.ResolveNPCType(old[i]+"Instance")==expected,"legacy alias "+old[i]);
            if(updated)check(CObjectDB.ResolveNPCType(name(old[i]))==expected,"new alias "+old[i]);
        }
        check(CObjectDB.ResolveNPCType(null)==0 && CObjectDB.ResolveNPCType("NOT_AN_NPC")==1,"unknown type handling");
        System.out.println("legacyShortAndLong="+old.length*2+" nullAndUnknown=2");
        var n=CObjectDB.GetNPC(13).clone();
        String[] selected={"L1Monster","L1Npc","L1Dwarf","L1FieldObject","L1Furniture","L1Merchant","L1NpcShop","L1Door","L1Teleporter","L1AuctionBoard"};
        for(String candidate:selected){
            n.setImpl(updated ? name(candidate) : candidate);
            var instance=CObjectDB.CreateNPC(n);
            check(instance!=null && name(instance.getClass().getSimpleName()).equals(name(candidate)),"factory "+candidate);
            if(updated && raw(n,n.getImpl())){
                var result=((Supplier<?>)direct.invoke(null,n)).get();
                check(result.getClass()==instance.getClass(),"direct class mismatch "+candidate);
            }
        }
        n.set_doppel(true);
        n.setImpl(updated?"CMonster":"L1Monster");
        check(CObjectDB.CreateNPC(n).getClass().getSimpleName().equals("CDoppelganger"),"doppelganger path");
        if(updated)check(name(((Supplier<?>)direct.invoke(null,n)).get().getClass().getSimpleName()).equals("CMonster"),"direct monster");
        n.setImpl("unsupported-custom");
        check(!raw(n,n.getImpl()) && name(CObjectDB.CreateNPC(n).getClass().getSimpleName()).equals("CMonster"),"fallback");
        System.out.println("instantiatedRoles="+selected.length+" specialMonster=1 unknownFallback=1");
    }
    static void traps()throws Exception{
        for(int id:new int[]{482,483,5140}){
            L1WorldMap.getInstance().addMap(new L1V1Map(id,new byte[256][256],32600,32650,
                false,true,true,true,true,true,true,true,true,true,true,false));
        }
        var method=CWorldTrapDB.class.getDeclaredMethod("createEffect",CWorldTrapInfo.class);method.setAccessible(true);
        var all=new TreeMap<Integer,String>();
        var kinds=new TreeSet<String>();
        try(var rows=CDefinitionScript.open("trap")){
            while(rows.next()){
                var info=CWorldTrapInfo.read(rows,rows.getInt("id"));
                var effect=(CTrap)method.invoke(null,info);
                var kind=name(effect.getClass().getSimpleName());
                check(kind.equals(name(info.type())) && effect.getId()==info.id() && effect.getGfxId()==info.gfxId() && effect.isDetectionable()==info.detectable(),"trap "+info);
                kinds.add(kind);
                all.put(info.id(),kind+"/"+info.gfxId()+"/"+info.detectable());
            }
        }
        check(all.size()==83 && kinds.size()==7,"trap totals");
        System.out.println("traps="+all.size()+" kinds="+kinds.size()+" trapIdToRole="+hash(all));
        for(String role:new String[]{"L1DamageTrap","L1HealingTrap","L1PetRaceTrap","L1PoisonTrap","L1MonsterTrap","L1TeleportTrap","L1SkillTrap","UnknownTrap"}){
            var bad=new CWorldTrapInfo(1,updated?name(role):role,1,false,0,-1,0,"bad",-1,0,0,0,0,0,0,9999,0,-1);
            try{method.invoke(null,bad);throw new AssertionError("accepted invalid "+role);}
            catch(InvocationTargetException err){check(err.getCause() instanceof IllegalArgumentException,"unexpected rejection "+err);}
        }
        System.out.println("invalidTrapsRejected=8");
    }
    public static void main(String[] args)throws Exception{
        updated=!args[0].equals("before");
        CompanionClassInfo.do_load();
        npc();traps();
    }
}
