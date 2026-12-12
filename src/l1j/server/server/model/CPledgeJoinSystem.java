package l1j.server.server.model;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.function.Consumer;
import java.util.logging.Logger;

import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;

/** Join settings and admission decisions shared by the clan UI and recruitment NPC. */
public final class CPledgeJoinSystem {
    private static final Logger LOG = Logger.getLogger(CPledgeJoinSystem.class.getName());
    private static final CPledgeJoinSystem INSTANCE = new CPledgeJoinSystem();

    private CPledgeJoinSystem() {}

    public static CPledgeJoinSystem Inst() { return INSTANCE; }

    public enum JoinRequest {
        SUBMITTED, WAITING_FOR_APPROVAL, WRONG_PASSWORD, UNAVAILABLE, REJECTED
    }

    /** Only the transaction callback reports a committed direct join.
     * The recruitment NPC supplies no password and cannot enter a protected clan. */
    public JoinRequest RequestPledgeJoin(L1Clan clan, L1PcInstance applicant, String password,
            Consumer<Boolean> result) {
        final L1PcInstance officer = clan.getonline간부();
        final L1Clan.JoinPolicy policy = clan.getJoinPolicy();
        switch (policy.type()) {
            case 1 -> {
                if (officer == null) return JoinRequest.UNAVAILABLE;
                officer.setTempID(applicant.getId());
                SC_MessageYN.send(officer, 97, applicant.getName());
                return JoinRequest.WAITING_FOR_APPROVAL;
            }
            case 2 -> {
                if (policy.password() == null || !policy.password().equalsIgnoreCase(password))
                    return JoinRequest.WRONG_PASSWORD;
            }
            case 0 -> { }
            default -> { return JoinRequest.UNAVAILABLE; }
        }
        return L1ClanJoin.getInstance().ClanJoinUsingPolicy(clan, applicant, policy, result)
                ? JoinRequest.SUBMITTED : JoinRequest.REJECTED;
    }

    static boolean CanJoinDirectly(L1Clan clan, L1Clan.JoinPolicy policy) {
        return clan != null && policy != null && clan.getJoinPolicy() == policy
                && (policy.type() == 0 || (policy.type() == 2 && policy.password() != null));
    }

    /** Run on the transaction's existing connection before checking the account and capacity. */
    static void CheckLockedPledge(Connection con, int clanId, String clanName,
            L1Clan.JoinPolicy expectedPolicy) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clan_name,join_type,join_password FROM clan_data WHERE clan_id=? FOR UPDATE")) {
            ps.setInt(1, clanId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !clanName.equals(rs.getString(1)))
                    throw new SQLException("Clan no longer exists");
                if (expectedPolicy != null && (rs.getInt(2) != expectedPolicy.type()
                        || (expectedPolicy.type() == 2
                            && !expectedPolicy.password().equalsIgnoreCase(rs.getString(3)))))
                    throw new SQLException("Clan admission policy changed");
            }
        }
    }

    public void RequestModifyPledgeInfo(
            L1PcInstance pc, int setting, int type, String password) {
        if (setting < 0 || setting > 1 || type < 0 || type > 2) return;
        final CUserSocket client = pc.getNetConnection();
        final L1Clan clan = pc.getClan();
        final CWorld world = CWorld.getInstance();
        final int session = pc.getSessionStamp();
        if (clan == null || !canEditJoinPolicy(pc, client, session, world, clan)) return;
        final int clanId = clan.getClanId();
        try {
            CacheD.getInstance().submitDbJobOrdered(clanId, () -> {
                if (!canEditJoinPolicy(pc, client, session, world, clan)) return;
                final L1Clan.JoinPolicy committed;
                try {
                    committed = saveJoinPolicy(clan, clanId, setting, type, password);
                } catch (SQLException | RuntimeException failure) {
                    LOG.warning("Clan join settings write failed: " + clanId + " " + failure.getClass().getSimpleName());
                    CIOThreadCallback.getInstance().completeSession(client, () -> {
                        if (canEditJoinPolicy(pc, client, session, world, clan))
                            SC_SystemMessage.send(pc, "혈맹 가입 설정을 저장하지 못했습니다.");
                    });
                    return;
                }
                if (world != CWorld.getInstance() || world.getClan(clanId) != clan || clan.IsDismissed()) return;
                clan.setJoinPolicy(committed);
                AppCenterService.publishClanSettings(clanId, clan.getClanName(), committed.setting(), committed.type());
                CIOThreadCallback.getInstance().completeSession(client, () -> {
                    if (!canEditJoinPolicy(pc, client, session, world, clan)) return;
                    final L1Clan.JoinPolicy current = clan.getJoinPolicy();
                    SC_NewCreateItem.sendSubtypeObjid(pc, SC_NewCreateItem.CLAN_JOIN_SETTING,
                            current.setting(), current.type());
                    SC_ServerMessage.send(pc, 3980);
                });
            });
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "혈맹 가입 설정을 저장하지 못했습니다.");
        }
    }

    private static L1Clan.JoinPolicy saveJoinPolicy(L1Clan clan, int clanId, int setting, int type,
            String password) throws SQLException {
        try {
            return ClanTable.writeJoinPolicy(clanId, setting, type, password);
        } catch (CTransaction.OutcomeUnknownException uncertain) {
            clan.suspendJoinPolicy();
            final L1Clan.JoinPolicy stored;
            try {
                stored = ClanTable.recoverJoinPolicy(clanId);
            } catch (SQLException | RuntimeException failure) {
                uncertain.addSuppressed(failure);
                throw uncertain;
            }
            clan.setJoinPolicy(stored);
            if (stored.setting() != setting || stored.type() != type
                    || (password != null && !password.equals(stored.password()))) throw uncertain;
            return stored;
        }
    }

    private static boolean canEditJoinPolicy(L1PcInstance pc, CUserSocket client, int session,
            CWorld world, L1Clan clan) {
        return pc.isItemTransferSession(client, session) && world == CWorld.getInstance()
                && pc.getClanid() == clan.getClanId() && world.getClan(clan.getClanId()) == clan
                && !clan.IsDismissed() && (pc.isCrown() || pc.getClanRank() == L1Clan.수호);
    }

    public void RequestPledgeInfo(L1PcInstance pc) {
        final L1Clan clan = pc.getClan();
        if (clan == null) return;
        final L1Clan.JoinPolicy policy = clan.getJoinPolicy();
        if (policy.type() < 0) {
            SC_SystemMessage.send(pc, "혈맹 가입 설정을 확인할 수 없습니다.");
            return;
        }
        SC_NewCreateItem.sendSubtypeObjid(pc, SC_NewCreateItem.CLAN_JOIN_SETTING, policy.setting(), policy.type());
    }
}
