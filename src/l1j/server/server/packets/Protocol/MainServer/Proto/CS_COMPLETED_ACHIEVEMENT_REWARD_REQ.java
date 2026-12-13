// 완료한 업적의 보상 수령 요청을 처리한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.monsterbook.MonsterBookRewardDB;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_COMPLETED_ACHIEVEMENT_REWARD_REQ {

    private CS_COMPLETED_ACHIEVEMENT_REWARD_REQ() {
    }

    public static void handleRequest(CUserSocket client, ProtoReader r) {

        int achievementId = 0;
        boolean hasAchievementId = false;

        List<Integer> optionalRewardIndexes = null;

        try {

            while (!r.isAtEnd()) {

                final int tag = r.tag();

                switch (tag) {

                case (1 << 3) | 0:
                    achievementId = r.varint32();
                    hasAchievementId = true;
                    break;

                case (2 << 3) | 0:
                    if (optionalRewardIndexes == null) {
                        optionalRewardIndexes = new ArrayList<>();
                    }

                    optionalRewardIndexes.add(r.varint32());
                    break;

                case (2 << 3) | 2: {

                    ProtoReader sub = r.subReader();

                    while (!sub.isAtEnd()) {

                        if (optionalRewardIndexes == null) {
                            optionalRewardIndexes = new ArrayList<>();
                        }

                        optionalRewardIndexes.add(
                                sub.varint32()
                        );
                    }

                    break;
                }

                default:
                    r.skip(tag & 7);
                    break;
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
            return;
        }

        if (!hasAchievementId) {
            return;
        }

        final User pc = client.getActiveChar();

        if (pc == null) {
            return;
        }

        MonsterBookRewardDB.ClaimReward(pc, achievementId);
    }
}
