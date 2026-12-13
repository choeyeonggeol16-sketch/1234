// 업적 달성 조건별 진행도 목록을 전송한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ADD_CRITERIA_PROGRESS_BATCH extends ProtoPacket {

    public static final class Progress {
        private final int _criteriaId;
        private final long _quantity;

        public Progress(int criteriaId, long quantity) {
            _criteriaId = criteriaId;
            _quantity = quantity;
        }

        void body(ProtoWriter w) {
            w.uint32(1, _criteriaId);
            w.uint64(2, _quantity);
        }
    }

    private final int _totalPages;
    private final int _currentPage;
    private final List<Progress> _progresses = new ArrayList<>();

    public SC_ADD_CRITERIA_PROGRESS_BATCH(int totalPages, int currentPage) {
        _totalPages = totalPages;
        _currentPage = currentPage;
    }

    public SC_ADD_CRITERIA_PROGRESS_BATCH addProgress(int criteriaId, long quantity) {
        _progresses.add(new Progress(criteriaId, quantity));
        return this;
    }

    @Override
    public int msgId() { return ProtoMsg.SC_ADD_CRITERIA_PROGRESS_BATCH; }

    @Override
    protected void body(ProtoWriter w) {
        writeFields(w, _totalPages, _currentPage, _progresses);
    }

    public static void writeFields(ProtoWriter w, int _totalPages, int _currentPage, List<Progress> _progresses) {
        w.uint32(1, _totalPages);
        w.uint32(2, _currentPage);
        for (Progress p : _progresses) {
            w.msg(3);
            p.body(w);
            w.end();
        }
    }

    public static boolean sendFields(User recipient, int _totalPages, int _currentPage, List<Progress> _progresses) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _totalPages, _currentPage, _progresses);
    }

    public static boolean sendFields(CUserSocket recipient, int _totalPages, int _currentPage, List<Progress> _progresses) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_ADD_CRITERIA_PROGRESS_BATCH, Proto.capacityBound(128L + (_progresses == null ? 0L : 64L * _progresses.size())));
        if (writer == null) return false;
        try {
            writeFields(writer, _totalPages, _currentPage, _progresses);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _totalPages, int _currentPage, List<Progress> _progresses) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _totalPages, _currentPage, _progresses);
        return writer.finishWithTrailer(ProtoMsg.SC_ADD_CRITERIA_PROGRESS_BATCH);
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int totalPages, int currentPage) {
        int proto5_totalPages = 0;
        int proto5_currentPage = 0;
        List<Progress> proto5_progresses = new ArrayList<>();

            proto5_totalPages = totalPages;
            proto5_currentPage = currentPage;

        return sendFields(protoRecipient, proto5_totalPages, proto5_currentPage, proto5_progresses);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int totalPages, int currentPage) { return sendCtor(protoRecipient, totalPages, currentPage); }

    public static boolean sendConstructed(
            User protoRecipient, int totalPages, int currentPage) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), totalPages, currentPage); }

}
