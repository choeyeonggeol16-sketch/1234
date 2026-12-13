// 수신한 프로토콜 메시지를 종류별 처리기로 전달한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CS_COMPANION_NAME_CHANGE_REQ;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CS_COMPANION_SKILL_ENCHANT_REQ;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CS_COMPANION_SKILL_NEXT_TIER_OPEN_REQ;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CS_COMPANION_STAT_INCREASE_REQ;
import l1j.server.server.packets.Protocol.MainServer.Companion.Proto.CS_COMPANION_TM_COMMAND_REQ;
import l1j.server.server.packets.Protocol.MainServer.Indun.Proto.GludioDungeonPackets;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PlaySupport2019;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;

public final class CSProto {

    private static final Logger LOGGER = Logger.getLogger(CSProto.class.getName());
    private static final int HEADER_SIZE = 5;
    private static final int DENSE_LIMIT = 0x0800;

    private CSProto() {}

    @FunctionalInterface
    public interface FrameHandler {
        void handle(CUserSocket client, ProtoReader in) throws Exception;
    }

    @FunctionalInterface
    public interface RawFrameHandler {
        void handle(CUserSocket client, byte[] buf, int bodyPos, int bodyLen) throws Exception;
    }

    private static final class HandlerEntry {
        private final RawFrameHandler raw;
        private final FrameHandler reader;

        private HandlerEntry(RawFrameHandler raw, FrameHandler reader) {
            this.raw = raw;
            this.reader = reader;
        }

        static HandlerEntry raw(RawFrameHandler handler) {
            if (handler == null) throw new NullPointerException("handler");
            return new HandlerEntry(handler, null);
        }

        static HandlerEntry reader(FrameHandler handler) {
            if (handler == null) throw new NullPointerException("handler");
            return new HandlerEntry(null, handler);
        }

        boolean isRaw() { return raw != null; }

        void handle(CUserSocket client, byte[] bytes, int bodyPos, int bodyLen) throws Exception {
            if (raw != null) {
                raw.handle(client, bytes, bodyPos, bodyLen);
                return;
            }
            reader.handle(client, new ProtoReader(bytes, bodyPos, bodyLen));
        }
    }

    private static final class Table {
        private final HandlerEntry[] dense = new HandlerEntry[DENSE_LIMIT];
        private final ConcurrentHashMap<Integer, HandlerEntry> overflow = new ConcurrentHashMap<>(8);

        void putRaw(int msgId, RawFrameHandler handler) { put(msgId, HandlerEntry.raw(handler)); }
        void putReader(int msgId, FrameHandler handler) { put(msgId, HandlerEntry.reader(handler)); }

        private void put(int msgId, HandlerEntry entry) {
            if (msgId < 0) throw new IllegalArgumentException("[CSProto] negative msgId");

            if (msgId < dense.length) {
                if (dense[msgId] != null) throw failDuplicate(msgId);
                dense[msgId] = entry;
                return;
            }

            if (overflow.putIfAbsent(msgId, entry) != null) {
                throw failDuplicate(msgId);
            }
        }

        HandlerEntry get(int msgId) {
            if (msgId < 0) return null;
            if (msgId < dense.length) return dense[msgId];
            return overflow.get(msgId);
        }

        private IllegalStateException failDuplicate(int msgId) {
            return new IllegalStateException(String.format("[CSProto] duplicate handler msgId=0x%04X", msgId));
        }
    }

    private static final Table TABLE = build();

    private static Table build() {
        final Table t = new Table();

        t.putRaw(ProtoMsg.CS_START_PLAY_SUPPORT_REQ,
                PlaySupport2019::handleStartPlaySupportRequest);
        t.putRaw(ProtoMsg.CS_FINISH_PLAY_SUPPORT_REQ,
                PlaySupport2019::handleFinishPlaySupportRequest);
        t.putRaw(ProtoMsg.CS_PSS_TIME_CHECK_REQ,
                PlaySupport2019::handlePssTimeCheckRequest);
        t.putRaw(ProtoMsg.CS_CHANGE_PLAY_SUPPORT_SETTING_REQ,
                PlaySupport2019::handleChangePlaySupportSettingRequest);
        t.putRaw(PlaySupportWindow.REGISTER_START,
                PlaySupportWindow::registerStart);
        t.putRaw(PlaySupportWindow.REGISTER_COMMIT,
                PlaySupportWindow::registerCommit);
        for (int value = 0; value < 256; value++) {
            final int octet = value;
            t.putRaw(PlaySupportWindow.REGISTER_BYTE | octet,
                    (client, data, offset, length) ->
                        PlaySupportWindow.registerByte(client, octet, data, offset, length));
        }

        final int[] gludioMessages = {
            GludioDungeonPackets.CS_ARENACO_BYPASS_INDUN_ROOM_LIST_REQ, GludioDungeonPackets.CS_ARENACO_BYPASS_INDUN_ROOM_INFO_REQ,
            GludioDungeonPackets.CS_ARENACO_CREATE_INDUN_ROOM_REQ, GludioDungeonPackets.CS_ARENACO_BYPASS_CHANGE_INDUN_ROOM_PROPERTY_REQ,
            GludioDungeonPackets.CS_ARENACO_ENTER_INDUN_ROOM_REQ, GludioDungeonPackets.CS_ARENACO_BYPASS_CHANGE_INDUN_READY_ENTER_REQ,
            GludioDungeonPackets.CS_ARENACO_BYPASS_INDUN_GAME_START_REQ, GludioDungeonPackets.CS_ARENACO_INVITE_INDUN_ROOM_REQ,
            GludioDungeonPackets.CS_ARENACO_BYPASS_INDUN_NOTI_REQ, GludioDungeonPackets.CS_ARENACO_EXIT_INDUN_ROOM_REQ,
            GludioDungeonPackets.CS_ARENACO_BYPASS_INDUN_KICK_REQ
        };
        for (int msg : gludioMessages) {
            final int id = msg;
            t.putReader(id, (client, reader) -> GludioDungeonPackets.handleRequest(client, reader, id));
        }

        t.putRaw(ProtoMsg.CS_USER_PLAY_INFO_REQ, (c, buf, pos, len) -> CS_USER_PLAY_INFO_REQ.handleRequest(c));

        t.putReader(ProtoMsg.CS_CLIENT_VERSION_INFO, CS_CLIENT_VERSION_INFO::handleRequest);
        t.putReader(ProtoMsg.CS_PARTY_CONTROL_REQ, CS_PARTY_CONTROL_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_MY_RANKING_REQ, CS_MY_RANKING_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_TOP_RANKER_REQ, CS_TOP_RANKER_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_ALCHEMY_DESIGN_REQ, CS_ALCHEMY_DESIGN_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_ALCHEMY_MAKE_REQ, CS_ALCHEMY_MAKE_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_ATTENDANCE_BONUS_REQUEST_EXTEND, CS_ATTENDANCE_BONUS_REQUEST_EXTEND::handleRequest);
        t.putReader(ProtoMsg.CS_ATTENDANCE_REWARD_REQ, CS_ATTENDANCE_REWARD_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_CRAFT_LIST_ALL_REQ, CS_CRAFT_LIST_ALL_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_CRAFT_ID_LIST_REQ, CS_CRAFT_ID_LIST_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_CRAFT_MAKE_REQ, CS_CRAFT_MAKE_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_CRAFT_BATCH_REQ, CS_CRAFT_BATCH_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_MONSTER_BOOK_V2_REWARD_REQ, CS_MONSTER_BOOK_V2_REWARD_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_MONSTER_BOOK_V2_TELEPORT_REQ, CS_MONSTER_BOOK_V2_TELEPORT_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_ACHIEVEMENT_TELEPORT_REQ, CS_ACHIEVEMENT_TELEPORT_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPLETED_ACHIEVEMENT_REWARD_REQ, CS_COMPLETED_ACHIEVEMENT_REWARD_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPANION_NAME_CHANGE_REQ, CS_COMPANION_NAME_CHANGE_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPANION_STAT_INCREASE_REQ, CS_COMPANION_STAT_INCREASE_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPANION_TM_COMMAND_REQ, CS_COMPANION_TM_COMMAND_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPANION_SKILL_NEXT_TIER_OPEN_REQ, CS_COMPANION_SKILL_NEXT_TIER_OPEN_REQ::handleRequest);
        t.putReader(ProtoMsg.CS_COMPANION_SKILL_ENCHANT_REQ, CS_COMPANION_SKILL_ENCHANT_REQ::handleRequest);

        return t;
    }

    public static void processFrame(CUserSocket client, byte[] bytes, int pos, int msgId, int len) {
        if (client == null || bytes == null) return;

        if (pos < 0 || pos > bytes.length - HEADER_SIZE) return;
        if (len < 0) return;

        final int available = bytes.length - pos - HEADER_SIZE;
        if (len > available) return;

        final HandlerEntry handler = TABLE.get(msgId);
        if (handler == null) return;
        if (msgId != ProtoMsg.CS_CLIENT_VERSION_INFO && !client.ownsReadyGameSession()) return;

        try {
            handler.handle(client, bytes, pos + HEADER_SIZE, len);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, String.format(
                    "[CSProto] handler failure msgId=0x%04X owner=%s raw=%s",
                    msgId, owner(client), handler.isRaw()), e);
        }
    }

    public static boolean isRoutable(int msgId) {
        return TABLE.get(msgId) != null;
    }

    private static String owner(CUserSocket client) {
        if (client == null) return "null";
        try {
            return client.getActiveChar() != null ? client.getActiveChar().getName() : client.getIp();
        } catch (Throwable ignored) {
            return "?";
        }
    }
}
