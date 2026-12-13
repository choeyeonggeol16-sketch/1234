// 출석 보상 그룹 정보를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;

import l1j.server.server.model.Attendance.VipAttendanceDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceBonusGroup;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType;

public final class SC_ATTENDANCE_BONUS_GROUP_INFO extends ProtoPacket {

    private final AttendanceGroupType _groupType;
    private final ArrayList<AttendanceBonusGroup> _bonusGroup;

    public SC_ATTENDANCE_BONUS_GROUP_INFO(AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup){
        _groupType = groupType;
        _bonusGroup = bonusGroup;
    }

    public static void send(User pc){
        VipAttendanceDB.send(pc);
    }

    public static synchronized void load() {
        VipAttendanceDB.load();
    }

    public AttendanceGroupType get_groupType(){ return _groupType; }

    public ArrayList<AttendanceBonusGroup> get_bonusGroup(){ return _bonusGroup; }
    public void add_bonusGroup(AttendanceBonusGroup val){
        _bonusGroup.add(val);
    }

    @Override
    public int msgId() { return ProtoMsg.SC_ATTENDANCE_BONUS_GROUP_INFO; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _groupType, _bonusGroup);
    }

    public static void writeFields(ProtoWriter w, AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
        w.int32(1, _groupType.toInt());
        for(AttendanceBonusGroup val : _bonusGroup){
            w.msg(2);
            val.writeTo(w);
            w.end();
        }
    }

    public static boolean sendFields(User recipient, AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _groupType, _bonusGroup);
    }

    public static boolean sendFields(CUserSocket recipient, AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ATTENDANCE_BONUS_GROUP_INFO, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, _groupType, _bonusGroup);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _groupType, _bonusGroup);
        return writer.finishWithTrailer(ProtoMsg.SC_ATTENDANCE_BONUS_GROUP_INFO);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup) {
        AttendanceGroupType proto13_groupType = null;
        ArrayList<AttendanceBonusGroup> proto13_bonusGroup = null;

            proto13_groupType = groupType;
            proto13_bonusGroup = bonusGroup;

        return sendFields(protoRecipient, proto13_groupType, proto13_bonusGroup);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup) { return sendCtor(protoRecipient, groupType, bonusGroup); }

    public static boolean sendConstructed(User protoRecipient, AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), groupType, bonusGroup); }

}
