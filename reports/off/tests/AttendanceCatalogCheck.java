import java.lang.reflect.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.network.packet.CServerPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceBonusGroup;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacketWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_BONUS_GROUP_INFO;
import static l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType.*;

public class AttendanceCatalogCheck {
    static final String NORMAL_KEY="rkern.definition.attendance_item", CAFE_KEY=NORMAL_KEY+"_pc";
    static final Path dir=Path.of(".");
    static final String header="@columns\tid\titem_id\titem_name\tcount\n@keys\tid\n";
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static final class Capture extends L1PcInstance {
        final ArrayList<CServerPacket> sent=new ArrayList<>();
        Runnable afterFirst;
        @Override public void sendPackets(CServerPacket packet, boolean clear) {
            check(!clear && packet instanceof ProtoPacketWriter.Raw,"unexpected packet");
            sent.add(packet);
            if (sent.size()==1 && afterFirst!=null) afterFirst.run();
        }
        byte[] bytes(int n) throws Exception {
            var field = ProtoPacketWriter.Raw.class.getDeclaredField("_data");
            field.setAccessible(true);
            return (byte[])field.get(sent.get(n));
        }
        void sendPair(Runnable hook) {
            sent.clear();
            afterFirst=hook;
            SC_ATTENDANCE_BONUS_GROUP_INFO.send(this);
            afterFirst=null;
        }
    }
    static void defaults() {
        System.clearProperty(NORMAL_KEY);
        System.clearProperty(CAFE_KEY);
    }
    static void custom() {
        System.setProperty(NORMAL_KEY, dir.resolve("normal.tsv").toString());
        System.setProperty(CAFE_KEY, dir.resolve("cafe.tsv").toString());
    }
    static void verifyGroup(AttendanceGroupType group,Path script,byte[] bytes) throws Exception {
        List<String> rows=Files.readAllLines(script).stream().filter(s->s.matches("[0-9]+\\t.*")).toList();
        check(group.getBonusSize()==rows.size(),"days "+group+" "+rows.size()+" got "+group.getBonusSize());
        check(group.getBonus(-1)==null && group.getBonus(rows.size())==null,"index range");
        var days=new ArrayList<AttendanceBonusGroup>();
        for (int i=0;i<rows.size();i++) {
            var row=rows.get(i).split("\t");
            var day=group.getBonus(i);
            check(day.get_attendaceIndex()==i+1,"day index");
            check(day.get_bonuses().size()==1,"bonus count");
            var reward=day.get_bonuses().getFirst();
            check(reward.get_itemId()==Integer.parseInt(row[1]) && reward.get_itemCount()==Integer.parseInt(row[3]),"reward order");
            days.add(day);
        }
        check(Arrays.equals(bytes,SC_ATTENDANCE_BONUS_GROUP_INFO.encodeFields(group, days)), "generated encoding");
        System.out.printf("%s days=%d bytes=%d SHA256=%s%n",group,rows.size(),bytes.length,
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }
    static List<CServerPacket> snapshot(Capture pc, String tag, String build, Path normal, Path cafe) throws Exception {
        pc.sendPair(null);
        check(pc.sent.size()==2, "send count");
        List<CServerPacket> packets=List.copyOf(pc.sent);
        for (var group:AttendanceGroupType.values()) {
            byte[] bytes=pc.bytes(group.toInt());
            verifyGroup(group,group==NORMAL?normal:cafe,bytes);
            Files.write(dir.resolve(build+"-"+tag+"-"+group+".bin"),bytes);
        }
        pc.sent.clear();
        NORMAL.send(pc); PC_CAFE.send(pc);
        check(pc.sent.equals(packets),"raw cache identity");
        return packets;
    }
    static void invalidReload(Capture pc, String property, List<CServerPacket> expected) {
        custom();
        System.setProperty(property,dir.resolve("bad.tsv").toString());
        try {
            SC_ATTENDANCE_BONUS_GROUP_INFO.load();
            throw new AssertionError("invalid reload succeeded");
        } catch (IllegalStateException expectedFailure) {
            check(expectedFailure.getMessage().contains(property.substring(property.lastIndexOf('.')+1)),"definition label");
        }
        pc.sendPair(null);
        check(pc.sent.equals(expected),"partial reload");
    }
    public static void main(String[] args) throws Exception {
        String build=args[0];
        defaults();
        Files.writeString(dir.resolve("normal.tsv"),header+"9\t708\tA\t3\n4\t800112\tB\t17\n");
        Files.writeString(dir.resolve("cafe.tsv"),header+"4\t800112\tC\t23\n");
        Files.writeString(dir.resolve("bad.tsv"),header+"1\t708\tC\toops\n");
        CompanionClassInfo.do_load();
        Capture pc=new Capture();
        check(AttendanceGroupType.values().length==2 && NORMAL.toInt()==0 && PC_CAFE.toInt()==1 &&
              NORMAL.toCheckSum()==1 && PC_CAFE.toCheckSum()==2 && NORMAL.isCheckSum(3) && !PC_CAFE.isCheckSum(1)
              && fromInt(0)==NORMAL && fromInt(1)==PC_CAFE && fromInt(2)==null, "groups");
        pc.sendPair(null);
        check(pc.sent.isEmpty() && NORMAL.getBonusSize()==0 && PC_CAFE.getBonus(0)==null,"before load");
        SC_ATTENDANCE_BONUS_GROUP_INFO.load();
        var before=snapshot(pc,"default",build,Path.of(System.getProperty("test.src"),"script/definitions/attendance_item.tsv"),Path.of(System.getProperty("test.src"),"script/definitions/attendance_item_pc.tsv"));
        var normalFirst=NORMAL.getBonus(0);
        var cafeFirst=PC_CAFE.getBonus(0);
        invalidReload(pc, NORMAL_KEY,before);
        invalidReload(pc, CAFE_KEY,before);
        check(normalFirst==NORMAL.getBonus(0) && cafeFirst==PC_CAFE.getBonus(0),"day objects replaced on failure");
        System.out.println("invalid normal and invalid cafe reloads kept both catalogs");
        custom();
        pc.sendPair(SC_ATTENDANCE_BONUS_GROUP_INFO::load);
        List<CServerPacket> during=List.copyOf(pc.sent);
        var after=snapshot(pc,"custom",build,dir.resolve("normal.tsv"),dir.resolve("cafe.tsv"));
        check(during.get(0)==before.get(0), "unexpected first group");
        boolean coherent=during.get(1)==before.get(1);
        check(build.equals("before") ? during.get(1)==after.get(1) : coherent, "reload between sends");
        System.out.println("reloaded between sends: "+(coherent?"old normal + old cafe":"old normal + new cafe"));
        var ctor=SC_ATTENDANCE_BONUS_GROUP_INFO.class.getDeclaredConstructor(AttendanceGroupType.class,ArrayList.class);
        ctor.setAccessible(true);
        var days = new ArrayList<AttendanceBonusGroup>();
        days.add(normalFirst);
        NORMAL.setGroupInfo(ctor.newInstance(NORMAL,days));
        days.clear();
        pc.sendPair(null);
        check(NORMAL.getBonusSize()==1 && NORMAL.getBonus(0)==normalFirst && pc.sent.get(1)==after.get(1),"single-group compatibility");
        defaults();
        SC_ATTENDANCE_BONUS_GROUP_INFO.load();
        pc.sendPair(null);
        for (var g:AttendanceGroupType.values()) check(Arrays.equals(pc.bytes(g.toInt()), Files.readAllBytes(dir.resolve(build+"-default-"+g+".bin"))),"restored defaults");
        System.out.println("single-group API + restored defaults OK");
    }
}
