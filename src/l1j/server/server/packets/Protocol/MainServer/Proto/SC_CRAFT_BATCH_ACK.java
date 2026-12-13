// 일괄 제작 승인 여부와 거래 번호를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_CRAFT_BATCH_ACK extends ProtoPacket {

    public static final int RP_SUCCESS = 0;
    public static final int RP_FAILURE = 1;

    private final int _eResult;
    private final int _batchTransactionId;

    public SC_CRAFT_BATCH_ACK(int eResult, int batchTransactionId) {
        _eResult = eResult;
        _batchTransactionId = batchTransactionId;
    }

    public static void send(User pc, int eResult, int batchTransactionId) {
        if (pc == null) return;
        SC_CRAFT_BATCH_ACK.sendConstructed(pc, eResult, batchTransactionId);
    }

    @Override
    public int msgId() {
        return ProtoMsg.SC_CRAFT_BATCH_ACK;
    }

    @Override
    protected void body(ProtoWriter w) {
        w.int32(1, _eResult);
        w.int32(2, _batchTransactionId);
    }

    public static void writeFields(ProtoWriter w, int _eResult, int _batchTransactionId) {
        w.int32(1, _eResult);
            w.int32(2, _batchTransactionId);
    }

    public static boolean sendFields(User recipient, int _eResult, int _batchTransactionId) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _eResult, _batchTransactionId);
    }

    public static boolean sendFields(CUserSocket recipient, int _eResult, int _batchTransactionId) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_CRAFT_BATCH_ACK, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _eResult, _batchTransactionId);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _eResult, int _batchTransactionId) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _eResult, _batchTransactionId);
        return writer.finishWithTrailer(ProtoMsg.SC_CRAFT_BATCH_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int eResult, int batchTransactionId) {
        int proto27_eResult = 0;
        int proto27_batchTransactionId = 0;

            proto27_eResult = eResult;
            proto27_batchTransactionId = batchTransactionId;

        return sendFields(protoRecipient, proto27_eResult, proto27_batchTransactionId);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int eResult, int batchTransactionId) { return sendCtor(protoRecipient, eResult, batchTransactionId); }

    public static boolean sendConstructed(
            User protoRecipient, int eResult, int batchTransactionId) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), eResult, batchTransactionId); }

}
