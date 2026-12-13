package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.Instance.User;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

/**
 * SC_ACHIEVEMENT_TELEPORT_ACk — 도감(업적) 텔레포트 결과
 * wire: [1]=result enum(varint), [2]=achievement_id uint32
 */
public final class SC_ACHIEVEMENT_TELEPORT_ACk extends ProtoPacket {

    public enum eResultCode {
        TELEPORT_SUCCESS(0),
        TELEPORT_FAIL(1),
        TELEPORT_FAIL_NOT_ENOUGH_ADENA(2),
        TELEPORT_FAIL_WRONG_LOCATION(3);

        private final int value;
        eResultCode(int val) { value = val; }
        public int toInt() { return value; }

        public static eResultCode fromInt(int i) {
            return decodeTeleportResult(i, TELEPORT_SUCCESS, TELEPORT_FAIL,
                    TELEPORT_FAIL_NOT_ENOUGH_ADENA, TELEPORT_FAIL_WRONG_LOCATION);
        }
    }

    static <T extends Enum<T>> T decodeTeleportResult(int code, T success, T failure, T insufficientFunds, T wrongLocation) {
        return switch (code) {
            case 0 -> success;
            case 1 -> failure;
            case 2 -> insufficientFunds;
            case 3 -> wrongLocation;
            default -> null;
        };
    }

    private final int _result;          // 와이어는 int로 나가니까 enum → int로 보관
    private final int _achievementId;

    public SC_ACHIEVEMENT_TELEPORT_ACk(eResultCode result, int achievementId) {
        _result = result != null ? result.toInt() : 0;   // 구 fromInt null 방어 계승
        _achievementId = achievementId;
    }

    public static void send(User pc, int achievementId, eResultCode result) {
        SC_ACHIEVEMENT_TELEPORT_ACk.sendConstructed(pc, result, achievementId);
    }

    @Override
    public int msgId() { return ProtoMsg.SC_ACHIEVEMENT_TELEPORT_ACk; }

    
    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _result, _achievementId);
    }


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, int _result, int _achievementId) {
        w.enumV(1, _result);
        w.uint32(2, _achievementId);
    }

    public static boolean sendFields(User recipient, int _result, int _achievementId) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _result, _achievementId);
    }

    public static boolean sendFields(CUserSocket recipient, int _result, int _achievementId) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ACHIEVEMENT_TELEPORT_ACk, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _result, _achievementId);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _result, int _achievementId) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _result, _achievementId);
        return writer.finishWithTrailer(ProtoMsg.SC_ACHIEVEMENT_TELEPORT_ACk);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, eResultCode result, int achievementId) {
        return sendFields(protoRecipient, result != null ? result.toInt() : 0, achievementId);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, eResultCode result, int achievementId) { return sendCtor(protoRecipient, result, achievementId); }

    public static boolean sendConstructed(
            User protoRecipient, eResultCode result, int achievementId) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), result, achievementId); }

}
