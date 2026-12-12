package l1j.server.server.model.Attendance;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceBonusGroup;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacketWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ATTENDANCE_BONUS_GROUP_INFO;

/** Reward definitions and their pre-encoded packets share one publication point. */
public final class VipAttendanceDB {
    private VipAttendanceDB() {}

    private record Catalog(List<AttendanceBonusGroup> days, ProtoPacketWriter.Raw packet) {
        Catalog(SC_ATTENDANCE_BONUS_GROUP_INFO group) {
            this(List.copyOf(group.get_bonusGroup()), new ProtoPacketWriter.Raw(group.encode()));
        }
    }

    private record Catalogs(Catalog normal, Catalog cafe) {
        Catalog get(AttendanceGroupType type) {
            return switch (type) {
                case NORMAL -> normal;
                case PC_CAFE -> cafe;
            };
        }
    }

    private static volatile Catalogs current = new Catalogs(null, null);

    public static synchronized void load() {
        final var normal = read(AttendanceGroupType.NORMAL, "attendance_item");
        final var cafe = read(AttendanceGroupType.PC_CAFE, "attendance_item_pc");
        // Failed reads or encodes leave both previous catalogs in service.
        current = new Catalogs(new Catalog(normal), new Catalog(cafe));
    }

    private static SC_ATTENDANCE_BONUS_GROUP_INFO read(AttendanceGroupType type, String table) {
        final var days = new ArrayList<AttendanceBonusGroup>(32);
        try (var rows = CDefinitionScript.open(table)) {
            while (rows.next()) days.add(AttendanceBonusGroup.newInstance(rows, days.size() + 1));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load attendance definition " + table, e);
        }
        return new SC_ATTENDANCE_BONUS_GROUP_INFO(type, days);
    }

    /** Compatibility for callers replacing a single group through AttendanceGroupType. */
    public static synchronized void setGroupInfo(AttendanceGroupType type, SC_ATTENDANCE_BONUS_GROUP_INFO group) {
        final Catalog replacement = new Catalog(group);
        current = switch (type) {
            case NORMAL -> new Catalogs(replacement, current.cafe());
            case PC_CAFE -> new Catalogs(current.normal(), replacement);
        };
    }

    public static int getBonusSize(AttendanceGroupType type) {
        final Catalog catalog = current.get(type);
        return catalog == null ? 0 : catalog.days().size();
    }

    public static AttendanceBonusGroup getBonus(AttendanceGroupType type, int index) {
        final Catalog catalog = current.get(type);
        if (catalog == null || index < 0 || index >= catalog.days().size()) return null;
        final AttendanceBonusGroup day = catalog.days().get(index);
        return day.get_attendaceIndex() == index + 1 ? day : null;
    }

    public static void send(L1PcInstance pc, AttendanceGroupType type) {
        send(pc, current.get(type));
    }

    public static void send(L1PcInstance pc) {
        final Catalogs snapshot = current;
        send(pc, snapshot.normal());
        send(pc, snapshot.cafe());
    }

    private static void send(L1PcInstance pc, Catalog catalog) {
        if (catalog != null) pc.sendPackets(catalog.packet(), false);
    }
}
