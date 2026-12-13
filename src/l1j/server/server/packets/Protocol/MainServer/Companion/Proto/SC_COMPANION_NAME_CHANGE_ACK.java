// 펫 이름 변경 결과를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Companion.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.utils.GameUtils;

public final class SC_COMPANION_NAME_CHANGE_ACK extends ProtoPacket {

    public enum eResult {
        Success(0),
        SameNameExisted(1),
        SystemError(2);

        private final int value;
        eResult(int val) { value = val; }
        public int toInt() { return value; }

        public static eResult fromInt(int i) {
            switch (i) {
            case 0: return Success;
            case 1: return SameNameExisted;
            case 2: return SystemError;
            default: return null;
            }
        }
    }

    private eResult _result;
    private byte[] _newName;

    private SC_COMPANION_NAME_CHANGE_ACK() {}

    public static SC_COMPANION_NAME_CHANGE_ACK newInstance() {
        return new SC_COMPANION_NAME_CHANGE_ACK();
    }

    public static void send(CUserSocket clnt, eResult result, String newName) {
        byte[] buff = null;
        if (!GameUtils.isNullOrEmpty(newName)) {
            try {
                buff = newName.getBytes("MS949");
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        send_bytes(clnt, result, buff);
    }

    public static void send_bytes(CUserSocket clnt, eResult result, byte[] newName) {
        if (clnt == null || result == null) return;
        eResult ackWire_result = null;
        byte[] ackWire_newName = null;

        { ackWire_result = result; }
        if (newName != null) {
            { ackWire_newName = newName; }
        }
        SC_COMPANION_NAME_CHANGE_ACK.sendFields(clnt.getActiveChar(), ackWire_result, ackWire_newName);
    }

    public eResult get_result()             { return _result; }
    public void set_result(eResult val)     { _result = val; }
    public boolean has_result()             { return _result != null; }
    public byte[] get_new_name()            { return _newName; }
    public void set_new_name(byte[] val)    { _newName = val; }
    public boolean has_new_name()           { return _newName != null; }

    @Override
    public int msgId() { return ProtoMsg.SC_COMPANION_NAME_CHANGE_ACK; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _result, _newName);
    }

    public static void writeFields(ProtoWriter w, eResult _result, byte[] _newName) {
        if (_result != null) {
            w.enumV(1, _result.toInt());
        }
        if (_newName != null) {
            w.bytes(2, _newName);
        }
    }

    public static boolean sendFields(User recipient, eResult _result, byte[] _newName) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _result, _newName);
    }

    public static boolean sendFields(CUserSocket recipient, eResult _result, byte[] _newName) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_COMPANION_NAME_CHANGE_ACK, Proto.capacityBound(1024L + (_newName == null ? 0L : _newName.length)));
        if (writer == null) return false;
        try {
            writeFields(writer, _result, _newName);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(eResult _result, byte[] _newName) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _result, _newName);
        return writer.finishWithTrailer(ProtoMsg.SC_COMPANION_NAME_CHANGE_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        eResult proto22_result = null;
        byte[] proto22_newName = null;

        return sendFields(protoRecipient, proto22_result, proto22_newName);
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
