// 순위 게시판에 표시할 데이터를 구성한다.
package l1j.server.server.model.network.core.sc.packet;

import java.util.Calendar;
import java.util.TimeZone;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

import l1j.server.Config;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class RankingBoardPacket {
    private RankingBoardPacket() {}

    static String date() {
        final Calendar now = Calendar.getInstance(TimeZone.getTimeZone(Config.TIME_ZONE));
        return digits(now.get(Calendar.YEAR) - 2000) + "/" + digits(now.get(Calendar.MONTH) + 1)
                + "/" + digits(now.get(Calendar.DATE));
    }

    private static String digits(int value) {
        return value < 10 ? "0" + value : Integer.toString(value);
    }

    static <T> boolean writeTo(CUserSocket client, T packet, ToIntFunction<T> length,
            BiConsumer<T, Assemble> write) {
        if (client == null || !client.isConnected() || !client.isClientConnected()) return false;
        final var frame = client.beginDirectFrame(length.applyAsInt(packet));
        if (frame == null) return false;
        boolean committed = false;
        try {
            write.accept(packet, frame.buffer());
            committed = client.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) client.abortDirectFrame(frame);
        }
    }
}
