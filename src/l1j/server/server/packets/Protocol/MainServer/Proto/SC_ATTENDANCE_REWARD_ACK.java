// 출석 보상 수령 결과를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.UserAttendanceState;

public final class SC_ATTENDANCE_REWARD_ACK extends ProtoPacket {

    private final int _attendanceId;
    private final int _groupId;
    private final UserAttendanceState _status;

    public SC_ATTENDANCE_REWARD_ACK(int attendanceId, int groupId, UserAttendanceState status) {
        _attendanceId = attendanceId;
        _groupId = groupId;
        _status = status;
    }

    @Override
    public int msgId() {
        return ProtoMsg.SC_ATTENDANCE_REWARD_ACK;
    }

    @Override
    protected void body(ProtoWriter w) {
        w.int32(1, _attendanceId);
        w.int32(2, _groupId);
        w.enumV(3, _status.toInt());
    }

    public static void writeFields(ProtoWriter w, int _attendanceId, int _groupId, UserAttendanceState _status) {
        w.int32(1, _attendanceId);
            w.int32(2, _groupId);
            w.enumV(3, _status.toInt());
    }

    public static boolean sendFields(User recipient, int _attendanceId, int _groupId, UserAttendanceState _status) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _attendanceId, _groupId, _status);
    }

    public static boolean sendFields(CUserSocket recipient, int _attendanceId, int _groupId, UserAttendanceState _status) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ATTENDANCE_REWARD_ACK, 32);
        if (writer == null) return false;
        try {
            writeFields(writer, _attendanceId, _groupId, _status);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _attendanceId, int _groupId, UserAttendanceState _status) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _attendanceId, _groupId, _status);
        return writer.finishWithTrailer(ProtoMsg.SC_ATTENDANCE_REWARD_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int attendanceId, int groupId, UserAttendanceState status) {
        int proto16_attendanceId = 0;
        int proto16_groupId = 0;
        UserAttendanceState proto16_status = null;

            proto16_attendanceId = attendanceId;
            proto16_groupId = groupId;
            proto16_status = status;

        return sendFields(protoRecipient, proto16_attendanceId, proto16_groupId, proto16_status);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int attendanceId, int groupId, UserAttendanceState status) { return sendCtor(protoRecipient, attendanceId, groupId, status); }

    public static boolean sendConstructed(
            User protoRecipient, int attendanceId, int groupId, UserAttendanceState status) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), attendanceId, groupId, status); }

}
