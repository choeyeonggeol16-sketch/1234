// 파티원 표시 변경 정보를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_PARTY_MEMBER_MARK_CHANGE_NOTI extends ProtoPacket {

    private final int _memberId;
    private final int _mark;

    public SC_PARTY_MEMBER_MARK_CHANGE_NOTI(int memberId, int mark) {
        _memberId = memberId;
        _mark = mark;
    }

    @Override
    public int msgId() { return ProtoMsg.SC_PARTY_MEMBER_MARK_CHANGE_NOTI; }

    @Override
    protected void body(ProtoWriter w) {
        w.int32(1, _memberId)
         .int32(2, _mark);
    }

    public static void writeFields(ProtoWriter w, int _memberId, int _mark) {
        w.int32(1, _memberId).int32(2, _mark);
    }

    public static boolean sendFields(User recipient, int _memberId, int _mark) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _memberId, _mark);
    }

    public static boolean sendFields(CUserSocket recipient, int _memberId, int _mark) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_PARTY_MEMBER_MARK_CHANGE_NOTI, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _memberId, _mark);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _memberId, int _mark) {
        try (ProtoWriter writer = ProtoWriter.borrow()) {
            writeFields(writer, _memberId, _mark);
            return writer.finishWithTrailer(ProtoMsg.SC_PARTY_MEMBER_MARK_CHANGE_NOTI);
        }
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int memberId, int mark) {
        int proto51_memberId = 0;
        int proto51_mark = 0;

            proto51_memberId = memberId;
            proto51_mark = mark;

        return sendFields(protoRecipient, proto51_memberId, proto51_mark);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, int memberId, int mark) { return sendCtor(protoRecipient, memberId, mark); }

    public static boolean sendConstructed(
            User protoRecipient, int memberId, int mark) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), memberId, mark); }

}
