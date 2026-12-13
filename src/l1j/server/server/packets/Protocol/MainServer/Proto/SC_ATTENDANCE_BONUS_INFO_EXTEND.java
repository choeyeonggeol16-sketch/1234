// 추가 출석 보상 정보를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Attendance.AttendanceLoadManager;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Attend.AttendanceGroupType;

public final class SC_ATTENDANCE_BONUS_INFO_EXTEND extends ProtoPacket {

    private static byte[] _cached;

    private final int _checkInterval;
    private final int _resetPeriod;
    private final int _dailyMaxCount;
    private final int _weekendMaxCount;
    private final int _totalBonusGroupCount;

    private SC_ATTENDANCE_BONUS_INFO_EXTEND(int checkInterval, int resetPeriod,
            int dailyMaxCount, int weekendMaxCount, int totalBonusGroupCount) {
        _checkInterval = checkInterval;
        _resetPeriod = resetPeriod;
        _dailyMaxCount = dailyMaxCount;
        _weekendMaxCount = weekendMaxCount;
        _totalBonusGroupCount = totalBonusGroupCount;
    }

    public static void load(){
        final var settings = AttendanceLoadManager.settings();
        _cached = new SC_ATTENDANCE_BONUS_INFO_EXTEND(
                settings.checkInterval(),
                settings.resetSeconds(),
                settings.dailyMax() + 1,
                settings.weekendMax(),
                AttendanceGroupType.values().length
                ).encode();
    }

    public static void send(User pc){
        Proto.sendRaw(pc, _cached);
    }

    @Override
    public int msgId() { return ProtoMsg.SC_ATTENDANCE_BONUS_INFO_EXTEND; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _checkInterval, _resetPeriod, _dailyMaxCount, _weekendMaxCount, _totalBonusGroupCount);
    }

    public static void writeFields(ProtoWriter w, int _checkInterval, int _resetPeriod, int _dailyMaxCount, int _weekendMaxCount, int _totalBonusGroupCount) {
        w.int32(1, _checkInterval)
         .int32(2, _resetPeriod)
         .int32(3, _dailyMaxCount)
         .int32(4, _weekendMaxCount)
         .int32(5, _totalBonusGroupCount);
    }

    public static boolean sendFields(
            User recipient, int _checkInterval, int _resetPeriod, int _dailyMaxCount, int _weekendMaxCount,
            int _totalBonusGroupCount) {
        return sendFields(
                recipient == null ? null : recipient.getNetConnection(), _checkInterval, _resetPeriod, _dailyMaxCount,
                _weekendMaxCount, _totalBonusGroupCount);
    }

    public static boolean sendFields(
            CUserSocket recipient, int _checkInterval, int _resetPeriod, int _dailyMaxCount, int _weekendMaxCount,
            int _totalBonusGroupCount) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ATTENDANCE_BONUS_INFO_EXTEND, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _checkInterval, _resetPeriod, _dailyMaxCount, _weekendMaxCount, _totalBonusGroupCount);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _checkInterval, int _resetPeriod, int _dailyMaxCount, int _weekendMaxCount, int _totalBonusGroupCount) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _checkInterval, _resetPeriod, _dailyMaxCount, _weekendMaxCount, _totalBonusGroupCount);
        return writer.finishWithTrailer(ProtoMsg.SC_ATTENDANCE_BONUS_INFO_EXTEND);
    }

    private static boolean sendCtor(
            CUserSocket protoRecipient, int checkInterval, int resetPeriod, int dailyMaxCount, int weekendMaxCount,
            int totalBonusGroupCount) {
        int proto14_checkInterval = 0;
        int proto14_resetPeriod = 0;
        int proto14_dailyMaxCount = 0;
        int proto14_weekendMaxCount = 0;
        int proto14_totalBonusGroupCount = 0;

            proto14_checkInterval = checkInterval;
            proto14_resetPeriod = resetPeriod;
            proto14_dailyMaxCount = dailyMaxCount;
            proto14_weekendMaxCount = weekendMaxCount;
            proto14_totalBonusGroupCount = totalBonusGroupCount;

        return sendFields(
                protoRecipient, proto14_checkInterval, proto14_resetPeriod, proto14_dailyMaxCount, proto14_weekendMaxCount,
                proto14_totalBonusGroupCount);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int checkInterval, int resetPeriod, int dailyMaxCount, int weekendMaxCount,
            int totalBonusGroupCount) { return sendCtor(protoRecipient, checkInterval, resetPeriod, dailyMaxCount, weekendMaxCount, totalBonusGroupCount); }

    public static boolean sendConstructed(
            User protoRecipient, int checkInterval, int resetPeriod, int dailyMaxCount, int weekendMaxCount,
            int totalBonusGroupCount) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), checkInterval, resetPeriod, dailyMaxCount, weekendMaxCount, totalBonusGroupCount); }

}
