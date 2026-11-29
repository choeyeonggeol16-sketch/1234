package l1j.server.server.model;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1PcInstance;

public final class ChatBroadcastMembershipRegression {
    public static void main(String[] args) throws Exception {
        Config.MAX_CHAT_PT = 4;
        simultaneousInvitesKeepOneMembership();
        readOnlyMuteChecksDoNotRetainEntries();
        System.out.println("PASS chat broadcast membership and mute cache regression");
    }

    private static void simultaneousInvitesKeepOneMembership() throws Exception {
        final var firstLeader = player(1);
        final var secondLeader = player(2);
        final var invited = player(3);
        try (var workers = Executors.newFixedThreadPool(2)) {
            for (int attempt = 0; attempt < 128; attempt++) {
                final var first = new L1ChatParty();
                final var second = new L1ChatParty();
                first.addMember(firstLeader);
                second.addMember(secondLeader);
                final var start = new CyclicBarrier(2);
                final var firstInvite = workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    first.addMember(firstLeader, invited);
                    return null;
                });
                final var secondInvite = workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    second.addMember(secondLeader, invited);
                    return null;
                });
                firstInvite.get(5, TimeUnit.SECONDS);
                secondInvite.get(5, TimeUnit.SECONDS);
                require(first.isMember(invited) != second.isMember(invited), "invite belongs to exactly one party");
                require(invited.getChatParty() == (first.isMember(invited) ? first : second), "player points to the winner");
                first.leaveMember(firstLeader);
                second.leaveMember(secondLeader);
                require(firstLeader.getChatParty() == null && secondLeader.getChatParty() == null
                        && invited.getChatParty() == null, "all references cleared on leader departure");
                first.addMember(firstLeader, invited);
                require(invited.getChatParty() == null, "an expired invitation cannot revive a dissolved party");
            }
        }
    }

    private static void readOnlyMuteChecksDoNotRetainEntries() {
        final var pc = player(1);
        for (int id = 10_000; id < 15_000; id++) {
            require(!pc.IsInBlockList(L1ExcludingList.CHAT, id, "sender"), "empty recipient has no mute entries");
        }
        require(pc.getBlockList() == null, "audience checks allocate no empty list");
        pc.AddBlockList(new L1ExcludingList.Entry(L1ExcludingList.CHAT, 0, "Sender"));
        final var letter = new L1ExcludingList.Entry(L1ExcludingList.LETTER, 22, "BeforeRename");
        pc.AddBlockList(letter);
        require(pc.IsInBlockList(L1ExcludingList.CHAT, 5, "sENder"), "legacy case-folded chat mute");
        require(!pc.IsInBlockList(L1ExcludingList.LETTER, 5, "sender"), "chat mute does not affect mail");
        require(pc.IsInBlockList(L1ExcludingList.LETTER, 22, "NewName"), "stable ID survives rename");
        require(!pc.IsInBlockList(L1ExcludingList.LETTER, 23, "BeforeRename"), "renamed name can be reused");
        pc.DeleteBlockList(pc.getBlockList(), letter);
        require(!pc.IsInBlockList(L1ExcludingList.LETTER, 22, "NewName"), "delete the stable ID");
    }

    private static L1PcInstance player(int id) {
        final var player = new L1PcInstance();
        player.setId(id);
        player.setName("chat-player-" + id);
        return player;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
