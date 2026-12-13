package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.Instance.User;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

/**
 * SC_MONSTER_BOOK_V2_TELEPORT_ACK (0x0330) — 도감 주간퀘스트 텔레포트 결과.
 * 와이어: deck_index(f1, varint), card_index(f2, varint), result(f3, enum)
 * eResultCode는 0/1/2/3 체계 — REWARD_ACK(1/112~115)와 체계가 달라 공용 재사용 불가, 자체 중첩.
 */
public final class SC_MONSTER_BOOK_V2_TELEPORT_ACK extends ProtoPacket {

    public enum eResultCode {
        TELEPORT_SUCCESS(0),
        TELEPORT_FAIL(1),
        TELEPORT_FAIL_NOT_ENOUGH_ADENA(2),
        TELEPORT_FAIL_WRONG_LOCATION(3);

        private final int value;
        eResultCode(int val) { value = val; }
        public int toInt() { return value; }

        public static eResultCode fromInt(int i) {
            return SC_ACHIEVEMENT_TELEPORT_ACk.decodeTeleportResult(i, TELEPORT_SUCCESS, TELEPORT_FAIL,
                    TELEPORT_FAIL_NOT_ENOUGH_ADENA, TELEPORT_FAIL_WRONG_LOCATION);
        }

        /**
         * 구 SC_ACHIEVEMENT_TELEPORT_ACk.eResultCode.modulation() 계승.
         * 도감 텔레포트 결과코드 → V2 텔레포트 결과코드 (매핑값 구와 1:1 동일)
         */
        public static eResultCode from(SC_ACHIEVEMENT_TELEPORT_ACk.eResultCode r) {
            return r == null ? TELEPORT_FAIL : fromInt(r.toInt());
        }
    }

    private int _deckIndex;
    private int _cardIndex;
    private eResultCode _result;

    private SC_MONSTER_BOOK_V2_TELEPORT_ACK() {}

    public static SC_MONSTER_BOOK_V2_TELEPORT_ACK newInstance() {
        return new SC_MONSTER_BOOK_V2_TELEPORT_ACK();
    }

    public static SC_MONSTER_BOOK_V2_TELEPORT_ACK newInstance(int deckIndex, int cardIndex, eResultCode result) {
        final SC_MONSTER_BOOK_V2_TELEPORT_ACK p = newInstance();
        p.set_deck_index(deckIndex);
        p.set_card_index(cardIndex);
        p.set_result(result);
        return p;
    }

    public static void send(User pc, int deckIndex, int cardIndex, eResultCode resultCode) {
        if (pc == null) return;
        SC_MONSTER_BOOK_V2_TELEPORT_ACK.sendNewInstance(pc, deckIndex, cardIndex, resultCode);
    }

    public int get_deck_index()             { return _deckIndex; }
    public void set_deck_index(int val)     { _deckIndex = val; }
    public int get_card_index()             { return _cardIndex; }
    public void set_card_index(int val)     { _cardIndex = val; }
    public eResultCode get_result()         { return _result; }
    public void set_result(eResultCode val) { _result = val; }

    @Override
    public int msgId() { return ProtoMsg.SC_MONSTER_BOOK_V2_TELEPORT_ACK; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _deckIndex, _cardIndex, _result);
    }


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, int _deckIndex, int _cardIndex, eResultCode _result) {
        w.uint32(1, _deckIndex);
        w.uint32(2, _cardIndex);
        if (_result != null) w.enumV(3, _result.toInt());
    }

    public static boolean sendFields(User recipient, int _deckIndex, int _cardIndex, eResultCode _result) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _deckIndex, _cardIndex, _result);
    }

    public static boolean sendFields(CUserSocket recipient, int _deckIndex, int _cardIndex, eResultCode _result) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_MONSTER_BOOK_V2_TELEPORT_ACK, Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _deckIndex, _cardIndex, _result);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _deckIndex, int _cardIndex, eResultCode _result) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _deckIndex, _cardIndex, _result);
        return writer.finishWithTrailer(ProtoMsg.SC_MONSTER_BOOK_V2_TELEPORT_ACK);
    }

    private static boolean sendCtor(CUserSocket protoRecipient) {
        return sendFields(protoRecipient, 0, 0, null);
    }

    public static boolean sendNewInstance(CUserSocket protoRecipient) {
        return sendCtor(protoRecipient);
    }

    public static boolean sendNewInstance(User protoRecipient) {
        return sendNewInstance(protoRecipient == null ? null : protoRecipient.getNetConnection());
    }

    public static boolean sendNewInstance(CUserSocket protoRecipient, int deckIndex, int cardIndex, eResultCode result) {
        return sendFields(protoRecipient, deckIndex, cardIndex, result);
    }

    public static boolean sendNewInstance(User protoRecipient, int deckIndex, int cardIndex, eResultCode result) {
        return sendNewInstance(protoRecipient == null ? null : protoRecipient.getNetConnection(), deckIndex, cardIndex, result);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient) { return sendCtor(protoRecipient); }

    public static boolean sendConstructed(User protoRecipient) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection()); }

}
