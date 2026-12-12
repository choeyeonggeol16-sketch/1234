package l1j.server.server.model.network.core.cs.packet;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.datatables.CPledgeCrestDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_Emblem {

    private static final Logger LOGGER = Logger.getLogger(CS_Emblem.class.getName());

    private static final int EMBLEM_SIZE = CPledgeCrestDB.EMBLEM_SIZE;

    private CS_Emblem() {}

    public static void handle(CUserSocket client, byte[] emblem, int emblemSize) {

        if (client == null || emblem == null || emblemSize != EMBLEM_SIZE || emblem.length < EMBLEM_SIZE) {
            return;
        }

        try {
            final L1PcInstance player = client.getActiveChar();

            if (player == null || player.isGhost()) {
                return;
            }

            final int rank = player.getClanRank();

            // 군주(4) 또는 부군주(10)만 엠블럼 등록 가능
            if (rank != 4 && rank != 10) {
                return;
            }

            final int clanId = player.getClanid();

            if (clanId == 0) {
                return;
            }

            final L1Clan clan = CWorld.getInstance().getClan(clanId);

            if (clan == null) {
                return;
            }

            CPledgeCrestDB.QueueUpload(clan, player.getId(), emblem);

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "UPLOAD_EMBLEM 처리 중 비정상 예외 발생", e);
        }
    }
}