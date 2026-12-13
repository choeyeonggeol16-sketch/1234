// 아이템 제작 결과를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.CraftOutputItem;
import l1j.server.server.packets.Protocol.MainServer.Proto.Craft.eCraftMakeReqResultType;

public final class SC_CRAFT_MAKE_ACK extends ProtoPacket {

    private final int _eResult;
    private final CraftOutputItem _item;

    public SC_CRAFT_MAKE_ACK(int eResult, CraftOutputItem item) {
        _eResult = eResult;
        _item = item;
    }

    public static void send(User pc, eCraftMakeReqResultType eResult, CraftOutputItem item) {
        if (pc == null) return;
        SC_CRAFT_MAKE_ACK.sendConstructed(pc, eResult.toInt(), item);
    }

    @Override
    public int msgId() {
        return ProtoMsg.SC_CRAFT_MAKE_ACK;
    }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _eResult, _item);
    }

    public static void writeFields(ProtoWriter w, int _eResult, CraftOutputItem _item) {
        w.int32(1, _eResult);

        if (_item != null) {
            w.msg(2);
            w.int32(1, _item.get_nameId());
            w.int32(2, _item.get_count());
            w.int32(3, _item.get_slot());
            w.int32(4, _item.get_enchant());
            w.int32(5, _item.get_bless());
            w.int32(6, _item.get_elementalType());
            w.int32(7, _item.get_elementalLevel());
            w.string(8, _item.get_desc());
            w.int32(9, _item.get_systemDesc());
            w.int32(10, _item.get_broadcastDesc());
            w.int32(11, _item.get_iconId());
            w.string(12, _item.get_url());
            w.end();
        }
    }

    public static boolean sendFields(User recipient, int _eResult, CraftOutputItem _item) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _eResult, _item);
    }

    public static boolean sendFields(CUserSocket recipient, int _eResult, CraftOutputItem _item) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_CRAFT_MAKE_ACK, Proto.capacityBound(1024L + (_item == null || _item.get_desc() == null ? 0L : 2L * _item.get_desc().length()) + (_item == null || _item.get_url() == null ? 0L : 2L * _item.get_url().length())));
        if (writer == null) return false;
        try {
            writeFields(writer, _eResult, _item);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _eResult, CraftOutputItem _item) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _eResult, _item);
        return writer.finishWithTrailer(ProtoMsg.SC_CRAFT_MAKE_ACK);
    }

    public static boolean sendConstructed(CUserSocket protoRecipient, int eResult, CraftOutputItem item) {
        return sendFields(protoRecipient, eResult, item);
    }

    public static boolean sendConstructed(User protoRecipient, int eResult, CraftOutputItem item) {
        return sendFields(protoRecipient, eResult, item);
    }
}
