// 완료한 업적 목록을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.CompletedAchievement;

public final class SC_ADD_COMPLETED_ACHIEVEMENT_BATCH extends ProtoPacket {

    public static final class Achievement {
        private final int _achievementId;
        private final long _completedTime;
        private final boolean _getReward;

        public Achievement(int achievementId, long completedTime, boolean getReward) {
            _achievementId = achievementId;
            _completedTime = completedTime;
            _getReward = getReward;
        }

        public static Achievement of(CompletedAchievement a) {
            return new Achievement(a.get_achievement_id(), a.get_completed_time(), a.get_get_reward());
        }

        void body(ProtoWriter w) {
            w.uint32(1, _achievementId);
            w.uint64(2, _completedTime);
            w.bool(3, _getReward);
        }
    }

    private final int _totalPages;
    private final int _currentPage;
    private final List<Achievement> _achievements = new ArrayList<>();

    public SC_ADD_COMPLETED_ACHIEVEMENT_BATCH(int totalPages, int currentPage) {
        _totalPages = totalPages;
        _currentPage = currentPage;
    }

    public SC_ADD_COMPLETED_ACHIEVEMENT_BATCH addAchievement(int achievementId, long completedTime, boolean getReward) {
        _achievements.add(new Achievement(achievementId, completedTime, getReward));
        return this;
    }

    public SC_ADD_COMPLETED_ACHIEVEMENT_BATCH addAchievement(Achievement a) {
        _achievements.add(a);
        return this;
    }

    @Override
    public int msgId() { return ProtoMsg.SC_ADD_COMPLETED_ACHIEVEMENT_BATCH; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _totalPages, _currentPage, _achievements);
    }

    public static void writeFields(ProtoWriter w, int _totalPages, int _currentPage, List<Achievement> _achievements) {
        w.uint32(1, _totalPages);
        w.uint32(2, _currentPage);
        for (Achievement a : _achievements) {
            w.msg(3);
            a.body(w);
            w.end();
        }
    }

    public static boolean sendFields(User recipient, int _totalPages, int _currentPage, List<Achievement> _achievements) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _totalPages, _currentPage, _achievements);
    }

    public static boolean sendFields(CUserSocket recipient, int _totalPages, int _currentPage, List<Achievement> _achievements) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ADD_COMPLETED_ACHIEVEMENT_BATCH, Proto.capacityBound(128L + (_achievements == null ? 0L : 64L * _achievements.size())));
        if (writer == null) return false;
        try {
            writeFields(writer, _totalPages, _currentPage, _achievements);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _totalPages, int _currentPage, List<Achievement> _achievements) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _totalPages, _currentPage, _achievements);
        return writer.finishWithTrailer(ProtoMsg.SC_ADD_COMPLETED_ACHIEVEMENT_BATCH);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int totalPages, int currentPage) {
        int proto4_totalPages = 0;
        int proto4_currentPage = 0;
        List<Achievement> proto4_achievements = new ArrayList<>();

            proto4_totalPages = totalPages;
            proto4_currentPage = currentPage;

        return sendFields(protoRecipient, proto4_totalPages, proto4_currentPage, proto4_achievements);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int totalPages, int currentPage) { return sendCtor(protoRecipient, totalPages, currentPage); }

    public static boolean sendConstructed(
            User protoRecipient, int totalPages, int currentPage) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), totalPages, currentPage); }

}
