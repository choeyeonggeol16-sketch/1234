package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Attendance.VipAttendanceDB;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import java.util.ArrayList;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceBonusGroup;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

/**
 * SC_ATTENDANCE_BONUS_GROUP_INFO (0x0224) — 출석 보상 그룹 정보
 *  1 group_type enum [required]
 *  2 bonus_group repeated AttendanceBonusGroup (도메인 오브젝트, DB 로드)
 *
 * NORMAL/PC_CAFE 두 그룹 — VipAttendanceDB에서 각 그룹을 한 번 인코딩하고 공유
 */
public final class SC_ATTENDANCE_BONUS_GROUP_INFO extends ProtoPacket {

    private final AttendanceGroupType _groupType;
    private final ArrayList<AttendanceBonusGroup> _bonusGroup;

    public SC_ATTENDANCE_BONUS_GROUP_INFO(AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup){
        _groupType = groupType;
        _bonusGroup = bonusGroup;
    }

    /** — 두 그룹 모두 전송 */
    public static void send(L1PcInstance pc){
        VipAttendanceDB.send(pc);
    }

    public static synchronized void load() {
        VipAttendanceDB.load();
    }

    // ────────────── setter/getter (AttendanceGroupType이 참조) ──────────────

    public AttendanceGroupType get_groupType(){ return _groupType; }

    public ArrayList<AttendanceBonusGroup> get_bonusGroup(){ return _bonusGroup; }
    public void add_bonusGroup(AttendanceBonusGroup val){
        _bonusGroup.add(val);
    }

    // ────────────── 직렬화 ──────────────

    @Override
    public int msgId() { return ProtoMsg.SC_ATTENDANCE_BONUS_GROUP_INFO; }

    @Override
    protected void body(ProtoWriter w) {
        w.int32(1, _groupType.toInt());
        for(AttendanceBonusGroup val : _bonusGroup){
            w.msg(2);
            val.writeTo(w);      // 도메인 오브젝트가 스스로 직렬화
            w.end();
        }
    }


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
        w.int32(1, _groupType.toInt());
            for (AttendanceBonusGroup val : _bonusGroup) {
                w.msg(2);
                val.writeTo(w);
                w.end();
            }
    }

    public static boolean sendFields(L1PcInstance recipient, AttendanceGroupType _groupType, ArrayList<AttendanceBonusGroup> _bonusGroup) {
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

    public static boolean sendConstructed(L1PcInstance protoRecipient, AttendanceGroupType groupType, ArrayList<AttendanceBonusGroup> bonusGroup) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), groupType, bonusGroup); }

}
