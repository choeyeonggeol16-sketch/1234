// 지도 내 지정 영역의 속성 변경 정보를 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_BOX_ATTR_CHANGE_NOTI_PACKET extends ProtoPacket {

    public static final class Box {
        private int _sx, _sy, _ex, _ey;

        private Box() {}

        public static Box[] createLineBoxes(int left, int top, int right, int bottom){
            Box[] boxes = new Box[4];

            boxes[0] = of(left, top, right, top + 1);
            boxes[1] = of(right - 1, top, right, bottom);
            boxes[2] = of(left, bottom - 1, right, bottom);
            boxes[3] = of(left, top, left + 1, bottom);
            return boxes;
        }

        public static Box of(int sx, int sy, int ex, int ey){
            Box b = new Box();
            b._sx = sx; b._sy = sy; b._ex = ex; b._ey = ey;
            return b;
        }

        public int get_sx(){ return _sx; }
        public int get_sy(){ return _sy; }
        public int get_ex(){ return _ex; }
        public int get_ey(){ return _ey; }

        void body(ProtoWriter w){
            w.int32(1, _sx)
             .int32(2, _sy)
             .int32(3, _ex)
             .int32(4, _ey);
        }
    }

    private final int _worldNumber;
    private final Box _box;
    private final int _attribute;

    private SC_BOX_ATTR_CHANGE_NOTI_PACKET(int worldNumber, Box box, int attribute){
        _worldNumber = worldNumber;
        _box = box;
        _attribute = attribute;
    }

    public static byte[] createBox(int mapId, Box box, int attribute){
        return new SC_BOX_ATTR_CHANGE_NOTI_PACKET(mapId, box, attribute).encode();
    }

    @Override
    public int msgId() { return ProtoMsg.SC_BOX_ATTR_CHANGE_NOTI_PACKET; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _worldNumber, _box, _attribute);
    }

    public static void writeFields(ProtoWriter w, int _worldNumber, Box _box, int _attribute) {
        w.int32(1, _worldNumber);
        w.msg(2);
        _box.body(w);
        w.end();
        w.int32(3, _attribute);
    }

    public static boolean sendFields(User recipient, int _worldNumber, Box _box, int _attribute) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _worldNumber, _box, _attribute);
    }

    public static boolean sendFields(CUserSocket recipient, int _worldNumber, Box _box, int _attribute) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_BOX_ATTR_CHANGE_NOTI_PACKET, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, _worldNumber, _box, _attribute);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _worldNumber, Box _box, int _attribute) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _worldNumber, _box, _attribute);
        return writer.finishWithTrailer(ProtoMsg.SC_BOX_ATTR_CHANGE_NOTI_PACKET);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int worldNumber, Box box, int attribute) {
        return sendFields(protoRecipient, worldNumber, box, attribute);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int worldNumber, Box box, int attribute) { return sendCtor(protoRecipient, worldNumber, box, attribute); }

    public static boolean sendConstructed(
            User protoRecipient, int worldNumber, Box box, int attribute) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), worldNumber, box, attribute); }

}
