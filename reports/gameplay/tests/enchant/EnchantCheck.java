package l1j.server.server.model.item.function;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.logging.*;
import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.enchant.*;
import l1j.server.server.templates.L1Armor;

public final class EnchantCheck {
    static final List<String> events = new ArrayList<>();
    static String broken;
    static int levels, conversions;
    static final boolean[] bools = {true,false};
    static final class Player extends L1PcInstance {
        @Override public void sendPackets(String message) { event("direct",message); }
        @Override public void send_effect(int effect) { event("effect",String.valueOf(effect)); }
    }
    public static void event(String channel, String message) {
        events.add(channel+"="+message);
        if (channel.equals(broken)) throw new IllegalStateException("recorded failure");
    }
    static void require(boolean b) { if (!b) throw new AssertionError(events.toString()); }
    static void level(Player pc, MessageDigest digest) {
        L1Armor template = new L1Armor();
        template.set_safeenchant(99);
        L1ItemInstance item = new L1ItemInstance(template,1);
        for (boolean enabled : bools)
        for (boolean identified : bools)
        for (int type : new int[]{1,2})
        for (int current : new int[]{0,1,9,10,11})
        for (int delta : new int[]{-1,0,1,2})
        for (String name : new String[]{"  가  ","갑옷","활(특별)","shield"})
        for (String fault : new String[]{"","chat","green"}) {
            broken=fault;
            events.clear();
            template.setType2(type);
            template.setName(name);
            item.setIdentified(identified);
            item.setEnchantLevel(current);
            Config.MASTERENCHANTMESS = enabled;
            EnchantmentOutcomeEffects.SuccessEnchantCommitted(pc,item,null,delta);
            int i=0;
            if (type==2) require(events.get(i++).equals("status="));
            if (enabled && current>=10) {
                String prefix = "어느 아덴 용사 님께서 +"+(current-delta)+" "+name+" ";
                require(events.get(i++).equals("chat="+prefix+"\\fH인챈트에 성공하였습니다."));
                require(events.get(i++).equals("green="+prefix+"\\f2인챈트에 성공하였습니다."));
            }
            if (delta>0 && current!=delta) require(events.get(i++).startsWith("self="));
            require(i==events.size());
            digest.update((events+"\n").getBytes(StandardCharsets.UTF_8));
            levels++;
        }
    }
    static void conversion(Player pc, MessageDigest digest) throws Exception {
        var method=ItemEnchanter.class.getDeclaredMethod("enchant",L1PcInstance.class,
                L1ItemInstance.class,L1ItemInstance.class,ItemEnchantee.class);
        method.setAccessible(true);
        var scroll=new L1ItemInstance(Objects.requireNonNull(CObjectDB.GetItem(40005)),1);
        var target=new L1ItemInstance(Objects.requireNonNull(CObjectDB.GetItem(40010)),1);
        for (boolean enabled : bools)
        for (boolean announce : bools)
        for (boolean guarantee : bools)
        for (boolean wins : bools)
        for (String format : new String[]{null,"%s 강화 성공 100%%"})
        for (String fault : new String[]{"","green","chat"}) {
            events.clear();
            broken=fault;
            Config.MASTERENCHANTMESS=enabled;
            pc._Blessleaf=guarantee;
            var recipe=new ItemEnchantee(1,40010,1,40005,1,21,24,wins?1000000:0,announce);
            var handler=new ItemEnchanter(1,40005,1,0,format,"%s 강화 실패");
            method.invoke(handler,pc,scroll,target,recipe);
            require(events.isEmpty() && L1InventoryTransaction.pending!=null);
            boolean success = guarantee || wins;
            boolean failed=false;
            try { L1InventoryTransaction.pending.run(); }
            catch (IllegalStateException ex) { failed=true; }
            require(failed==(success && announce && format!=null && !fault.isEmpty()));
            require(!pc._Blessleaf);
            var expected=new ArrayList<String>();
            if (!success) expected.add("direct="+target.getName()+" 강화 실패");
            else if (format!=null) {
                String msg=String.format(format,target.getName());
                if (announce) {
                    String text="어느 아덴 용사 님께서 "+msg;
                    expected.add("green="+text);
                    if (!fault.equals("green")) expected.add("chat="+text);
                }
                if (!failed) expected.add("direct="+msg);
            }
            if (!failed) expected.add("effect="+(success ? 21 : 24));
            require(events.equals(expected));
            digest.update((events+"\n").getBytes(StandardCharsets.UTF_8));
            conversions++;
        }
    }
    public static void main(String[] args) throws Exception {
        Logger.getLogger("").setLevel(Level.OFF);
        CompanionClassInfo.do_load();
        var pc = new Player();
        var digest = MessageDigest.getInstance("SHA-256");
        level(pc,digest);
        conversion(pc,digest);
        System.out.println("PASS levels="+levels+" conversions="+conversions+" sha256="+HexFormat.of().formatHex(digest.digest()));
    }
}
