// 펫 기술 강화 결과를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Companion.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public final class SC_COMPANION_SKILL_ENCHANT_ACK extends ProtoPacket {

    public enum eResult {
        SUCCESS(0),
        FAIL(1),
        NOTHING(2);

        private final int value;
        eResult(int val) { value = val; }
        public int toInt() { return value; }

        public static eResult fromInt(int i) {
            switch (i) {
            case 0: return SUCCESS;
            case 1: return FAIL;
            case 2: return NOTHING;
            default: return null;
            }
        }
    }

    private int _skillId;
    private eResult _result;

    private SC_COMPANION_SKILL_ENCHANT_ACK() {}

    public static SC_COMPANION_SKILL_ENCHANT_ACK newInstance() {
        return new SC_COMPANION_SKILL_ENCHANT_ACK();
    }

    public static void send(User pc, int skillId, eResult result) {
        if (pc == null || result == null) return;
        int ackWire_skillId = 0;
        eResult ackWire_result = null;

        { ackWire_skillId = skillId; }
        { ackWire_result = result; }
        SC_COMPANION_SKILL_ENCHANT_ACK.sendFields(pc, ackWire_skillId, ackWire_result);
    }

    public int get_skill_id()              { return _skillId; }
    public void set_skill_id(int val)      { _skillId = val; }
    public boolean has_skill_id()          { return true; }
    public eResult get_result()            { return _result; }
    public void set_result(eResult val)    { _result = val; }
    public boolean has_result()            { return _result != null; }

    @Override
    public int msgId() { return ProtoMsg.SC_COMPANION_SKILL_ENCHANT_ACK; }

    @Override
    protected void body(ProtoWriter w) {
        w.uint32(1, _skillId);
        if (_result != null)
            w.enumV(2, _result.toInt());
    }

    public static void writeFields(ProtoWriter w, int _skillId, eResult _result) {
        w.uint32(1, _skillId);
            if (_result != null) w.enumV(2, _result.toInt());
    }

    public static boolean sendFields(User recipient, int _skillId, eResult _result) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _skillId, _result);
    }

    public static boolean sendFields(CUserSocket recipient, int _skillId, eResult _result) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_COMPANION_SKILL_ENCHANT_ACK, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _skillId, _result);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _skillId, eResult _result) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _skillId, _result);
        return writer.finishWithTrailer(ProtoMsg.SC_COMPANION_SKILL_ENCHANT_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        int proto23_skillId = 0;
        eResult proto23_result = null;

        return sendFields(protoRecipient, proto23_skillId, proto23_result);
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
