// 몬스터 도감의 전체 진행 상황을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;

public final class SC_MONSTER_BOOK_V2_INFO_NOTI extends ProtoPacket {

    private MonsterBookV2Info _info;

    private SC_MONSTER_BOOK_V2_INFO_NOTI() {}

    public static SC_MONSTER_BOOK_V2_INFO_NOTI newInstance() {
        return new SC_MONSTER_BOOK_V2_INFO_NOTI();
    }

    public static void send(User pc, MonsterBookV2Info info) {
        if (pc == null || info == null) return;
        sendFields(pc, info);
    }

    public MonsterBookV2Info get_info()          { return _info; }
    public void set_info(MonsterBookV2Info val)  { _info = val; }

    @Override
    public int msgId() { return ProtoMsg.SC_MONSTER_BOOK_V2_INFO_NOTI; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _info);
    }

    public static void writeFields(ProtoWriter w, MonsterBookV2Info _info) {
        if (_info == null) return;
        w.msg(1);
        _info.saveBody(w);
        w.end();
    }

    public static boolean sendFields(User recipient, MonsterBookV2Info _info) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _info);
    }

    public static boolean sendFields(CUserSocket recipient, MonsterBookV2Info _info) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_MONSTER_BOOK_V2_INFO_NOTI, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, _info);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(MonsterBookV2Info _info) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _info);
        return writer.finishWithTrailer(ProtoMsg.SC_MONSTER_BOOK_V2_INFO_NOTI);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        return sendFields(protoRecipient, null);
    }

    public static boolean sendNewInstance(CUserSocket protoRecipient) {
        return sendCtor(protoRecipient);
    }

    public static boolean sendNewInstance(User protoRecipient) {
        return sendNewInstance(protoRecipient == null ? null : protoRecipient.getNetConnection());
    }
    public static boolean sendConstructed(CUserSocket protoRecipient) { return sendCtor(protoRecipient); }

    public static boolean sendConstructed(User protoRecipient) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection()); }

}
