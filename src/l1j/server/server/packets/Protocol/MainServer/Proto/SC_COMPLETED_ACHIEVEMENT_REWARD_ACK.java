// 완료한 업적의 보상 수령 결과를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_COMPLETED_ACHIEVEMENT_REWARD_ACK extends ProtoPacket {

    public enum eResultCode {
        REQUEST_REWARD_SUCCESS(0),
        REQUEST_REWARD_FAIL(1),
        REQUEST_REWARD_FAIL_ALREADY_GET_REWARD(2),
        REQUEST_REWARD_FAIL_NOT_COMPLETED(3);

        private final int value;
        eResultCode(int val) { value = val; }
        public int toInt() { return value; }

        public static eResultCode fromInt(int i) {
            switch (i) {
            case 0: return REQUEST_REWARD_SUCCESS;
            case 1: return REQUEST_REWARD_FAIL;
            case 2: return REQUEST_REWARD_FAIL_ALREADY_GET_REWARD;
            case 3: return REQUEST_REWARD_FAIL_NOT_COMPLETED;
            default: return null;
            }
        }
    }

    private final int _result;
    private final int _achievementId;

    public SC_COMPLETED_ACHIEVEMENT_REWARD_ACK(eResultCode result, int achievementId) {
        _result = result != null ? result.toInt() : 0;
        _achievementId = achievementId;
    }

    public static void send(User pc, int achievementId, eResultCode result) {
        SC_COMPLETED_ACHIEVEMENT_REWARD_ACK.sendConstructed(pc, result, achievementId);
    }

    @Override
    public int msgId() { return ProtoMsg.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK; }

    @Override
    protected void body(ProtoWriter w) {
        w.enumV(1, _result);
        w.uint32(2, _achievementId);
    }

    public static void writeFields(ProtoWriter w, int _result, int _achievementId) {
        w.enumV(1, _result);
            w.uint32(2, _achievementId);
    }

    public static boolean sendFields(User recipient, int _result, int _achievementId) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _result, _achievementId);
    }

    public static boolean sendFields(CUserSocket recipient, int _result, int _achievementId) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK, Proto.capacityBound(1024L));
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
        return writer.finishWithTrailer(ProtoMsg.SC_COMPLETED_ACHIEVEMENT_REWARD_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, eResultCode result, int achievementId) {
        int proto26_result = 0;
        int proto26_achievementId = 0;

            proto26_result = result != null ? result.toInt() : 0;
            proto26_achievementId = achievementId;

        return sendFields(protoRecipient, proto26_result, proto26_achievementId);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, eResultCode result, int achievementId) { return sendCtor(protoRecipient, result, achievementId); }

    public static boolean sendConstructed(
            User protoRecipient, eResultCode result, int achievementId) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), result, achievementId); }

}
