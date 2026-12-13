// 경주 게시판의 출전 선수와 상태를 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.charset.Charset;

import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.event.bugrace.CBugRace;

public final class SC_RaceBoard {
    private static final Charset MS949 = Charset.forName("MS949");
    private SC_RaceBoard() {}

    public static boolean send(User pc, int number, boolean isViewedGm) {
        return pc != null && send(pc.getNetConnection(), number, isViewedGm);
    }

    public static boolean send(CUserSocket client, int number, boolean isViewedGm) {
        if (client == null || !client.isConnected()) return false;
        final CUserSocket connection = client;
        if (connection == null || !connection.isClientConnected()) return false;
        final CBugRace.LaneState[] lanes = CBugRace.getInstance().GetLaneStates();
        final String[] columns = new String[15];
        int wireSize = 17;
        for (int i = 0; i < 5; i++) {
            final CBugRace.LaneState lane = lanes[i];
            final String name = lane.name() == null ? "NoData" : lane.name();
            final String condition = lane.condition() == null ? "대기중" : lane.condition();
            final String winRateStr = Double.toString(lane.shownWinRate()) + "%";
            final int index = i * 3;
            if (isViewedGm) {
                columns[index] = String.format("%s/%s/%.2f%%/%.2f배/%d", name, condition, lane.winRate(), lane.odds(), lane.moveSpeed());
                columns[index + 1] = "";
                columns[index + 2] = "";
            } else {
                columns[index] = name;
                columns[index + 1] = condition;
                columns[index + 2] = winRateStr;
            }
            for (int j = index; j < index + 3; j++)
                wireSize += columns[j].getBytes(MS949).length + 1;
        }
        final CIOFrame frame = connection.beginDirectFrame(wireSize);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            buffer.writeC(Opcodes.S_HYPERTEXT);
            buffer.writeD(number);
            buffer.writeS("maeno4");
            buffer.writeC(0);
            buffer.writeH(15);
            for (String column : columns) buffer.writeS(column);
            committed = connection.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) connection.abortDirectFrame(frame);
        }
    }
}
