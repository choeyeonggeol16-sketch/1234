package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.Stream.ProtoInputStream;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputSFList;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftEvent;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.*;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.eMonsterBookV2RewardGrade;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.SC_COMPANION_NAME_CHANGE_ACK;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
import java.security.*;
import java.nio.*;
import java.lang.reflect.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputItem;
import l1j.server.server.packets.Protocol.MainServer.Proto.Ranker.Ranker;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ALCHEMY_DESIGN_ACK.*;

public final class PacketCheck {
    static final ByteBuffer buf=ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN);
    static final Assemble out=new Assemble();
    static final Map<String,Integer> counts=new TreeMap<>();
    static MessageDigest digest;
    static int bytes;
    static <T> T build(Class<T> cls) throws Exception {
        var ctor=cls.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
    static Field cached(String name)throws Exception{
        Field f=SC_ALCHEMY_DESIGN_ACK.class.getDeclaredField(name);
        f.setAccessible(true);return f;
    }
    static void add(String name, byte[] frame){
        counts.merge(name,1,Integer::sum);bytes+=frame.length;
        digest.update((byte)(frame.length>>>8));digest.update((byte)frame.length);digest.update(frame);
    }
    static void check(ProtoPacket p,byte[] fields){
        var frame=p.encode();
        if (!Arrays.equals(frame,fields)) throw new AssertionError(p+" fields");
        buf.clear();
        out.armExternal(buf,0,buf.capacity());out.reset(p.getClass());
        try {
            p.writeTo(out,true);
            if(out.position()!=frame.length || !Arrays.equals(frame,0,frame.length,buf.array(),0,out.position()))
                throw new AssertionError(p+" direct "+out.position()+"/"+frame.length);
            out.detach();buf.clear();out.armExternal(buf,0,buf.capacity());out.reset(p.getClass());p.writeTo(out,false);
            if(out.position()!=frame.length-2 || !Arrays.equals(frame,0,frame.length-2,buf.array(),0,out.position()))
                throw new AssertionError(p+" no-trailer "+out.position()+"/"+frame.length);
        }finally{out.detach();}
        add(p.getClass().getSimpleName(),frame);
    }
    static final class Slots extends L1PcInstance {
        final List<Integer> first=new ArrayList<>(Arrays.asList(0,null,-7,128,16384,Integer.MAX_VALUE));
        public int getSlotNumber(){return 17;}
        public List<Integer> getSlotItems(int slotNum){return slotNum==0?first:Arrays.asList(null,null);}
    }
    static void slots(){
        Slots pc=new Slots();
        SC_SLOT_CHANGE before=SC_SLOT_CHANGE.create(32,pc);
        pc.first.clear();
        check(before,SC_SLOT_CHANGE.encodeFields(17,new int[]{0,-7,128,16384,Integer.MAX_VALUE},new int[0],true,true));
        check(SC_SLOT_CHANGE.create(32,pc),SC_SLOT_CHANGE.encodeFields(17,new int[0],new int[0],true,true));
        for(int type:new int[]{32,-1,0}){
            check(SC_SLOT_CHANGE.create(type,(L1PcInstance)null),SC_SLOT_CHANGE.encodeFields(0,null,null,true,false));
            for(int slot:new int[]{-1,0,7,128,Integer.MAX_VALUE})
                check(SC_SLOT_CHANGE.create(type,slot),SC_SLOT_CHANGE.encodeFields(slot,null,null,false,type==32));
        }
    }
    static void maps(){
        for(int n:new int[]{-1,0,1,3,4,9,Integer.MAX_VALUE}){
            for(String[] texts:new String[][]{null,{},{"글자",null,"","n".repeat(150)}}){
                for(int[] prices:new int[][]{null,{}, {-3,0,128,30000}, {1,2}}){
                    check(SC_MAP_TELEPORT_INFO_NOTI.create(92345,texts,prices,n),
                        SC_MAP_TELEPORT_INFO_NOTI.encodeFields(92345,Math.max(0,n),
                           texts==null?new String[0]:texts,prices==null?new int[0]:prices));
                }
            }
        }
    }
    static void crafts(){
        CraftOutputItem item=new CraftOutputItem();
        item.set_nameId(40308);item.set_count(Integer.MAX_VALUE);item.set_slot(4);item.set_enchant(-12);
        item.set_bless(128);item.set_elementalType(93);item.set_elementalLevel(127);item.set_iconId(6384);
        item.set_systemDesc(-3);item.set_broadcastDesc(900);item.set_desc("아이템 한글");item.set_url("k".repeat(150));
        item.set_extraDesc(new byte[]{4,6,8});item.set_inheritEnchantFrom(42);item.set_inheritElementalEnchantFrom(133);
        item.set_eventId(7);
        for(int result:new int[]{0,1,128,-17}) for(var i:new CraftOutputItem[]{null,new CraftOutputItem(),item})
            check(new SC_CRAFT_MAKE_ACK(result,i),SC_CRAFT_MAKE_ACK.encodeFields(result,i));
    }
    static boolean bit(int mask,int bit){return (mask&(1<<bit))!=0;}
    static void ranks(){
        Ranker a=Ranker.newInstance();
        a.set_name("랭킹");a.set_class(4);a.set_rank(5);a.set_previous_rank(10);a.set_score(128);a.set_uid(103);
        Ranker b=Ranker.newInstance();b.set_name("클래스");b.set_rank(6);
        for(int m=0;m<64;m++) for(int f=0;f<16;f++){
            var r=SC_TOP_RANKER_NOTI.newInstance();
            r.set_objectId(180);r.set_exp(260);r.set_class(9);
            if(bit(m,0))r.set_total_ranker(a);
            if(bit(m,1))r.set_class_ranker(b);
            if(bit(m,2))r.set_almost_upper_total(bit(f,0));
            if(bit(m,3))r.set_almost_lower_total(bit(f,1));
            if(bit(m,4))r.set_almost_upper_class(bit(f,2));
            if(bit(m,5))r.set_almost_lower_class(bit(f,3));
            check(r,SC_TOP_RANKER_NOTI.encodeFields(180,null,260,9,a,b,bit(f,0),bit(f,1),bit(f,2),bit(f,3),
                    bit(m,0),bit(m,1),bit(m,2),bit(m,3),bit(m,4),bit(m,5)));
        }
    }
    static void alchemy()throws Exception {
        var inputs=new LinkedList<InputList>();var outputs=new LinkedList<OutputList>();var recipes=new LinkedList<Alchemy>();
        for(int j=0;j<2;j++){
            var i=build(InputList.class);i.set_id(j+12);
            var o=build(OutputList.class);o.set_id(100+j);
            var it=build(Item.class);it.set_name_id(331+j);it.set_icon(2048+j);i.add_item(it);o.add_item(it);
            var al=build(Alchemy.class);al.set_id(8000+j);
            var ai=build(Alchemy.Input.class);ai.set_slot_number(j);ai.set_input_list_id(i.get_id());
            ai.set_is_hyper(j==0);ai.set_is_required(j==1);al.add_inputs(ai);
            var ao=build(Alchemy.Output.class);ao.set_output_list_id(o.get_id());ao.add_filled_slots(j);
            var nested=build(Alchemy.Output.class);nested.set_output_list_id(777);ao.add_hyper_outputs(nested);al.add_outputs(ao);
            inputs.add(i);outputs.add(o);recipes.add(al);
        }
        for(int mask=0;mask<16;mask++)for(ResultCode code:ResultCode.values()){
            var p=build(SC_ALCHEMY_DESIGN_ACK.class);
            if(bit(mask,0)) p.set_result_code(code);
            if(bit(mask,1)) p.set_inputLists(inputs);
            if(bit(mask,2)) p.set_outputLists(outputs);
            if(bit(mask,3)) p.set_alchemies(recipes);
            check(p,SC_ALCHEMY_DESIGN_ACK.encodeFields(code,inputs,outputs,recipes,bit(mask,0),bit(mask,1),bit(mask,2),bit(mask,3)));
        }
        var p=build(SC_ALCHEMY_DESIGN_ACK.class);
        p.set_inputLists(inputs);p.set_outputLists(outputs);p.set_alchemies(recipes);
        cached("_instance").set(null,p);
        SC_ALCHEMY_DESIGN_ACK.reloadedAlchemyCaches();
        SC_ALCHEMY_DESIGN_ACK.reloadedAlchemySameCaches();
        List<?> frames=(List<?>)cached("_alchemyCaches").get(null);
        if(frames.size()!=4)throw new AssertionError();
        for(Object bytes:frames)add("cache",(byte[])bytes);
        add("cache",(byte[])cached("_alchemySameCache").get(null));
    }
    static <T> T construct(Class<T> type,Object... fields)throws Exception{
        for (var ctor:type.getDeclaredConstructors()){
            if (ctor.getParameterCount()!=fields.length)continue;
            ctor.setAccessible(true);
            return type.cast(ctor.newInstance(fields));
        }
        throw new NoSuchMethodException(type.getName());
    }
    static void viaFields(ProtoPacket packet,Object... fields)throws Exception{
        Method m=Arrays.stream(packet.getClass().getMethods()).filter(x->x.getName().equals("encodeFields")).findFirst().orElseThrow();
        check(packet,(byte[])m.invoke(null,fields));
    }
    static void more()throws Exception{
        Ranker r=Ranker.newInstance();
        r.set_name("랭커");r.set_class(6);r.set_uid(128);r.set_rank(17);r.set_previous_rank(2);
        r.set_score(32800);r.set_rating(3);r.set_class_rating(7);
        for(int m=0;m<8;m++){
            long v=Long.MAX_VALUE;
            var ack=SC_TOP_RANKER_ACK.newInstance().set_result_code(m);
            if(bit(m,0))ack.set_version(v);
            if(bit(m,1))ack.set_class_id(4).set_total_page(999).set_current_page(3);
            if(bit(m,2))ack.add_rankers(r).add_rankers(Ranker.newInstance());
            viaFields(ack,m,v,4,999,3,bit(m,0),bit(m,1),ack.get_rankers());
        }
        viaFields(SC_MY_RANKING_ACK.notService(),2,0L,0,0,0,0,false);
        viaFields(SC_MY_RANKING_ACK.noChange(),1,0L,0,0,0,0,false);
        for(long v:new long[]{Long.MIN_VALUE,-1L,0L,128L,Long.MAX_VALUE})
            viaFields(SC_MY_RANKING_ACK.success(15,127,65535,9,v),0,v,15,127,65535,9,true);
        Class<?> it=Class.forName(SC_ALCHEMY_MAKE_ACK.class.getName()+"$OutputItem");
        LinkedList<Object> full=new LinkedList<>();
        full.add(construct(it,40308,524,0));full.add(construct(it,180003,333,255));
        for(var c:SC_ALCHEMY_MAKE_ACK.ResultCode.values())for(Object items:new Object[]{null,new LinkedList<>(),full}){
            viaFields(construct(SC_ALCHEMY_MAKE_ACK.class,c,items),c,items);
        }
        var grades=new ArrayList<>(List.of(eMonsterBookV2RewardGrade.values()));grades.add(null);
        var codes=new ArrayList<>(List.of(SC_MONSTER_BOOK_V2_REWARD_ACK.eResultCode.values()));codes.add(null);
        for(var g:grades)for(var c:codes)for(boolean exp:new boolean[]{false,true}){
            var p=SC_MONSTER_BOOK_V2_REWARD_ACK.newInstance();
            p.set_deck_index(301);p.set_grade(g);p.set_result(c);if(exp)p.set_reward_exp_amount(-1);
            viaFields(p,301,g,c,-1,exp);
        }
        Class<?> info=Class.forName(SC_USER_PLAY_INFO_NOTI.class.getName()+"$MapTimeLimitInfo");
        var mapRows=new ArrayList<Object>();
        var progress=new SC_ADD_CRITERIA_PROGRESS_BATCH(500,9);
        var done=new SC_ADD_COMPLETED_ACHIEVEMENT_BATCH(7,3);
        var rows=new ArrayList<SC_ADD_COMPLETED_ACHIEVEMENT_BATCH.Achievement>();
        var pRows=new ArrayList<SC_ADD_CRITERIA_PROGRESS_BATCH.Progress>();
        var group=new ArrayList<AttendanceBonusGroup>();
        for(int i=0;i<16;i++){
            viaFields(construct(SC_USER_PLAY_INFO_NOTI.class,mapRows),mapRows);
            viaFields(progress,500,9,pRows);
            viaFields(done,7,3,rows);
            for(var g:AttendanceGroupType.values())viaFields(new SC_ATTENDANCE_BONUS_GROUP_INFO(g,group),g,group);
            viaFields(construct(SC_ATTENDANCE_BONUS_INFO_EXTEND.class,3,86400,i,21,2),3,86400,i,21,2);
            mapRows.add(construct(info,30+i,("시간 "+i).getBytes("MS949"),-1,602));
            progress.addProgress(i,Long.MAX_VALUE-i);
            pRows.add(new SC_ADD_CRITERIA_PROGRESS_BATCH.Progress(i,Long.MAX_VALUE-i));
            rows.add(new SC_ADD_COMPLETED_ACHIEVEMENT_BATCH.Achievement(64+i,(long)i*65536,bit(i,0)));
            done.addAchievement(rows.getLast());
            group.add(new AttendanceBonusGroup());
        }
        var results=new ArrayList<>(List.of(SC_COMPANION_NAME_CHANGE_ACK.eResult.values()));results.add(null);
        for(byte[] bytes:new byte[][]{null,{},new byte[]{0,-1,7},new byte[192]}){
            viaFields(construct(SC_DOLL_ON_OFF.class,127,128,1000,bytes),127,128,1000,bytes);
            for(var c:results){
                var p=SC_COMPANION_NAME_CHANGE_ACK.newInstance();p.set_result(c);p.set_new_name(bytes);viaFields(p,c,bytes);
            }
            for(boolean b:new boolean[]{false,true}){
                for(String s:new String[]{null,"","알림", "A".repeat(180)})
                    viaFields(construct(SC_NOTIFICATION_MESSAGE.class,3,s,bytes,77,2048,b),3,s,bytes,77,2048,b);
                viaFields(construct(SC_REST_EXP_INFO_NOTI.class,817,-5,127,128,b),817,-5,127,128,b);
            }
        }
    }
    static byte[] encodeBody(java.util.function.Consumer<ProtoWriter> write) {
        try (ProtoWriter w=ProtoWriter.borrow()) {
            write.accept(w);
            return w.bodyBytes();
        }
    }
    static void recipeLists() throws Exception {
        for (int n : new int[]{0,1,3,16}) {
            var in=build(InputList.class);
            var out=build(OutputList.class);
            var craft=new CraftOutputSFList();
            var event=new CraftEvent();
            if (n>0) { in.set_id(8);out.set_id(8); }
            for(int i=0;i<n;i++) {
                var item=build(Item.class);
                item.set_name_id(i%3);
                item.set_icon(300+i);
                in.add_item(item);out.add_item(item);
                var v=new CraftOutputItem();
                v.set_nameId(300+i);v.set_count(i+1);
                craft.add_outputItem(v);craft.add_outputProbItem(v);
                event.add_outputItem(v);event.add_outputProbItem(v);
            }
            craft.add_event(event);
            byte[] a=encodeBody(in::writeTo),b=encodeBody(out::writeTo);
            var i=InputList.fromBinary(ProtoInputStream.newInstance(a));
            var o=OutputList.fromBinary(ProtoInputStream.newInstance(b));
            if (!Arrays.equals(a,b)||!Arrays.equals(a,encodeBody(i::writeTo))
                || !Arrays.equals(b,encodeBody(o::writeTo))) throw new AssertionError("alchemy list");
            if (n>0 && (!i.isInInput(0)||i.get_item(0).get_icon()!=o.get_item().get(0).get_icon()))
                throw new AssertionError("lookup");
            add("alchemyLists",a);
            byte[] frame=encodeBody(craft::writeTo);
            var parsed=CraftOutputSFList.parse(ProtoInputStream.newInstance(frame));
            if (!Arrays.equals(frame,encodeBody(parsed::writeTo))) throw new AssertionError("craft list");
            add("craftLists",frame);
        }
    }
    public static void main(String[] args)throws Exception {
        digest=MessageDigest.getInstance("SHA-256");
        CWorld.getInstance();CompanionClassInfo.do_load();
        slots();maps();crafts();ranks();alchemy();more();
        if(counts.size()!=19)throw new AssertionError(counts);
        recipeLists();
        System.out.println("PASS frames="+counts.values().stream().mapToInt(v->v).sum());
        System.out.println("PASS "+counts+" bytes="+bytes+" SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
}
