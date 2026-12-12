package l1j.server.server.model.network.core.cs.packet;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.ClanTable.PledgeMember;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI;
import l1j.server.server.model.network.core.sc.packet.SC_EinhasadClanBuff;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_Pledge;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;

public final class CS_WhoPledge {
    private static final Logger LOG = Logger.getLogger(CS_WhoPledge.class.getName());
    private static final int MEMBERS_PER_PAGE = 90;
    private static final int MAX_PAGES = 3;
    private static final int MAX_SHARED_REQUESTS = 16;

    private CS_WhoPledge() {}

    public static void handle(CUserSocket client) {
        final L1PcInstance pc = client == null ? null : client.getActiveChar();
        if (pc == null || pc.isGhost()) return;
        final int clanId = pc.getClanid();
        if (clanId <= 0) {
            SC_ServerMessage.send(pc, 1064);
            return;
        }
        final CWorld world = CWorld.getInstance();
        final L1Clan clan = world.getClan(clanId);
        if (clan == null || clan.IsDismissed()) return;

        SC_Pledge.sendAnnounce(pc, clan);
        if (clan.GetDbMemberCount() == 0) return;
        requestRoster(world, clan, new RosterRequest(client, pc, pc.getSessionStamp(), false, true));
    }

    private record RosterRequest(CUserSocket client, L1PcInstance pc, int session,
                                 boolean requireOfflineRows, boolean canRefresh) {
        boolean isCurrent(CWorld world, L1Clan clan) {
            return canReply(client, pc, session, world, clan, clan.getClanId());
        }
    }

    private static void requestRoster(CWorld world, L1Clan clan, RosterRequest request) {
        try {
            CacheD.getInstance().submitDbReadOrdered(clan.getClanId(),
                    new RosterRead(world, clan, request));
        } catch (RuntimeException failure) {
            sendFailure(request.pc());
        }
    }

    private static final class RosterRead implements CacheD.OrderedRead {
        private final CWorld world;
        private final L1Clan clan;
        private final RosterRequest first;
        private ArrayList<RosterRequest> additional;

        RosterRead(CWorld world, L1Clan clan, RosterRequest first) {
            this.world = world;
            this.clan = clan;
            this.first = first;
        }

        @Override
        public boolean tryJoin(CacheD.OrderedRead next) {
            if (!(next instanceof RosterRead other) || world != other.world || clan != other.clan)
                return false;
            if (additional == null) additional = new ArrayList<>(4);
            if (additional.size() == MAX_SHARED_REQUESTS - 1) return false;
            additional.add(other.first);
            return true;
        }

        private boolean needsRows(RosterRequest request, boolean allOnlineCandidates) {
            return (!allOnlineCandidates || request.requireOfflineRows()) && request.isCurrent(world, clan);
        }

        @Override
        public void run() {
            final int clanId = clan.getClanId();
            final long revision = clan.getRosterRevision();
            final long onlineRevision = world.getOnlineClanCandidateRevision(clanId);
            final boolean allOnlineCandidates =
                    world.getOnlineClanCandidateCount(clanId) >= clan.GetDbMemberCount();
            boolean readOffline = needsRows(first, allOnlineCandidates);
            if (!readOffline && additional != null) {
                for (RosterRequest request : additional) {
                    if (needsRows(request, allOnlineCandidates)) {
                        readOffline = true;
                        break;
                    }
                }
            }

            TIntObjectMap<PledgeMember> rows = null;
            boolean failed = false;
            if (readOffline) {
                try {
                    rows = ClanTable.readPledgeMembers(clanId);
                } catch (SQLException | RuntimeException failure) {
                    LOG.log(Level.WARNING, "Pledge roster read failed: " + clanId, failure);
                    failed = true;
                }
            }

            complete(first, allOnlineCandidates, rows, failed, revision, onlineRevision);
            if (additional != null) {
                for (RosterRequest request : additional) {
                    complete(request, allOnlineCandidates, rows, failed, revision, onlineRevision);
                }
            }
        }

        private void complete(RosterRequest request, boolean allOnlineCandidates,
                TIntObjectMap<PledgeMember> rows, boolean failed, long revision, long onlineRevision) {
            if (!request.isCurrent(world, clan)) return;
            final boolean needsRows = !allOnlineCandidates || request.requireOfflineRows();
            final TIntObjectMap<PledgeMember> selectedRows = needsRows ? rows : null;
            CIOThreadCallback.getInstance().completeSession(request.client(), () -> {
                if (!request.isCurrent(world, clan)) return;
                if (needsRows && (failed || selectedRows == null)) {
                    sendFailure(request.pc());
                    return;
                }
                if (sendRoster(request.pc(), world, clan, selectedRows, revision, onlineRevision)) return;
                if (selectedRows == null) {
                    // A member may have disconnected before the CIO completion.
                    requestRoster(world, clan, new RosterRequest(
                            request.client(), request.pc(), request.session(), true, request.canRefresh()));
                } else if (request.canRefresh()) {
                    requestRoster(world, clan, new RosterRequest(
                            request.client(), request.pc(), request.session(), false, false));
                } else {
                    sendFailure(request.pc());
                }
            });
        }
    }

    private static void sendFailure(L1PcInstance pc) {
        SC_SystemMessage.send(pc, "혈맹원 목록을 불러오지 못했습니다.");
    }

    private static boolean canReply(CUserSocket client, L1PcInstance pc, int session,
            CWorld world, L1Clan clan, int clanId) {
        return world == CWorld.getInstance() && world.getClan(clanId) == clan && !clan.IsDismissed()
                && client.isCurrentCharacter(pc) && pc.getSessionStamp() == session
                && !pc.isLogoutStarted() && !pc.isGhost() && pc.getClanid() == clanId;
    }

    private static boolean isCurrentProjection(CWorld world, L1Clan clan, long revision, long onlineRevision) {
        return clan.getRosterRevision() == revision
                && world.getOnlineClanCandidateRevision(clan.getClanId()) == onlineRevision;
    }

    private static boolean sendRoster(L1PcInstance viewer, CWorld world, L1Clan clan,
            TIntObjectMap<PledgeMember> rows, long revision, long onlineRevision) {
        if (rows != null && !isCurrentProjection(world, clan, revision, onlineRevision)) return false;
        final var roster = clan.getClanMemberSnapshot();
        final var members = new SC_Pledge.Members(roster.size());
        final var names = new ObjectOpenHashSet<String>(roster.size());
        final int[] pageStarts = new int[MAX_PAGES + 1];
        int pageCount = 0;
        for (L1Clan.ClanMember member : roster) {
            final String name = member.name;
            if (!names.add(name)) continue;
            final int page = Math.min((names.size() - 1) / MEMBERS_PER_PAGE, MAX_PAGES - 1);
            if (name == null) continue;
            while (pageCount <= page) pageStarts[pageCount++] = members.size();
            if (world.findObject(member.memberId) instanceof L1PcInstance online && clan.isOnlineMember(online)) {
                final int rank = online.getClanRank();
                members.add(online.getName(),
                        rank == 0 && "MJBOT".equals(online.getAccountName()) ? 7 : rank,
                        ExpTable.getLevelByExp(online.getExp()), online.getClanMemberNotes(), online.getType());
            } else {
                if (rows == null) return false;
                final PledgeMember row = rows.get(member.memberId);
                if (row != null) members.add(row.name(), row.rank(), row.level(), row.notes(), row.type());
            }
        }
        if (rows != null && !isCurrentProjection(world, clan, revision, onlineRevision)) return false;
        if (pageCount == 0) return true;
        pageStarts[pageCount] = members.size();
        for (int page = 0; page < pageCount; page++) {
            SC_Pledge.sendMembers(viewer, pageCount, page, members, pageStarts[page], pageStarts[page + 1]);
        }
        SC_ActionUI.send(viewer, clan.getClanName(), viewer.getClanRank());
        SC_PacketBox.send(viewer, SC_PacketBox.HTML_PLEDGE_ONLINE_MEMBERS, clan.getOnlineClanMember());
        SC_Pledge.sendBless(viewer, clan, clan.getBless());
        SC_EinhasadClanBuff.send(viewer, viewer);
        return true;
    }
}
