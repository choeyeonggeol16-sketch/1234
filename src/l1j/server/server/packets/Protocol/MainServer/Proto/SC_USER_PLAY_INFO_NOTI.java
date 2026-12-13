// 던전별 남은 이용 시간을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.instance.dungeon.time.DungeonTimeInformation;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeInformationLoader;
import l1j.server.server.model.world.instance.dungeon.time.progress.DungeonTimeProgress;

public final class SC_USER_PLAY_INFO_NOTI extends ProtoPacket {

    private static final class MapTimeLimitInfo {
        final int serial;
        final byte[] description;
        final int remained;
        final int stay;

        MapTimeLimitInfo(int serial, byte[] description, int remained, int stay) {
            this.serial = serial;
            this.description = description;
            this.remained = remained;
            this.stay = stay;
        }
    }

    private final List<MapTimeLimitInfo> _infos;

    private SC_USER_PLAY_INFO_NOTI(List<MapTimeLimitInfo> infos) {
        _infos = infos;
    }

    @Override
    public int msgId() {
        return ProtoMsg.SC_USER_PLAY_INFO_NOTI;
    }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _infos);
    }

    public static void send(User pc) {
        ArrayList<MapTimeLimitInfo> list = new ArrayList<>();
        for (DungeonTimeInformation dtInfo : DungeonTimeInformationLoader.getInstance().get_enumerator()) {
            if (dtInfo == null || !dtInfo.get_is_presentation()) {
                continue;
            }
            byte[] desc;
            try {
                desc = dtInfo.get_description().getBytes("MS949");
            } catch (UnsupportedEncodingException e) {
                continue;
            }

            DungeonTimeProgress<?> progress = pc.get_progress(dtInfo);
            int remained = (progress == null) ? dtInfo.get_amount_seconds() : progress.get_remain_seconds();

            list.add(new MapTimeLimitInfo(dtInfo.get_serial_id(), desc, remained, dtInfo.get_amount_seconds()));
        }
        SC_USER_PLAY_INFO_NOTI.sendConstructed(pc, list);
    }

    public static void writeFields(ProtoWriter w, List<MapTimeLimitInfo> _infos) {
        for (MapTimeLimitInfo info : _infos) {
            w.msg(1)
             .uint32(1, info.serial)
             .bytes(2, info.description)
             .uint32(3, info.remained)
             .uint32(4, info.stay)
             .end();
        }
    }

    public static boolean sendFields(User recipient, List<MapTimeLimitInfo> _infos) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _infos);
    }

    public static boolean sendFields(CUserSocket recipient, List<MapTimeLimitInfo> _infos) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_USER_PLAY_INFO_NOTI, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, _infos);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(List<MapTimeLimitInfo> _infos) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _infos);
        return writer.finishWithTrailer(ProtoMsg.SC_USER_PLAY_INFO_NOTI);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, List<MapTimeLimitInfo> infos) {
        List<MapTimeLimitInfo> proto101_infos = null;

            proto101_infos = infos;

        return sendFields(protoRecipient, proto101_infos);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, List<MapTimeLimitInfo> infos) { return sendCtor(protoRecipient, infos); }

    public static boolean sendConstructed(User protoRecipient, List<MapTimeLimitInfo> infos) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), infos); }

}
