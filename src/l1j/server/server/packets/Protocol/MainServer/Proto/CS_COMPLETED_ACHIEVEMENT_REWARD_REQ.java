package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.monsterbook.MonsterBookRewardDB;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoReader;

/**
 * CS_COMPLETED_ACHIEVEMENT_REWARD_REQ
 *
 * 도감 업적 보상 수령 요청
 *
 * wire:
 * [1] achievement_id uint32
 * [2] optional_reward_indexes repeated uint32
 *
 * 중요:
 * 클라이언트가 보내온 achievement_id만 믿고 보상 단계를 결정하지 않는다.
 *
 * 실제 현재 단계는:
 *
 *     UserCard.current_achievement_level
 *
 * 을 기준으로 판단한다.
 *
 * currentLevel:
 * 0 = 1단계
 * 1 = 2단계
 * 2 = 3단계
 *
 * 실제 수령 가능한 achievement id:
 *
 *     bqsInfo.getAchievementId() + currentLevel
 *
 */
public final class CS_COMPLETED_ACHIEVEMENT_REWARD_REQ {

    private CS_COMPLETED_ACHIEVEMENT_REWARD_REQ() {
    }

    public static void handleRequest(CUserSocket client, ProtoReader r) {

        // =========================================================
        // 패킷 파싱
        // =========================================================

        int achievementId = 0;
        boolean hasAchievementId = false;

        List<Integer> optionalRewardIndexes = null;

        try {

            while (!r.isAtEnd()) {

                final int tag = r.tag();

                switch (tag) {

                // field 1 : achievement_id
                case (1 << 3) | 0:
                    achievementId = r.varint32();
                    hasAchievementId = true;
                    break;

                // field 2 : repeated uint32 - unpacked
                case (2 << 3) | 0:
                    if (optionalRewardIndexes == null) {
                        optionalRewardIndexes = new ArrayList<>();
                    }

                    optionalRewardIndexes.add(r.varint32());
                    break;

                // field 2 : repeated uint32 - packed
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


        // =========================================================
        // required 검사
        // =========================================================

        if (!hasAchievementId) {
            return;
        }


        // =========================================================
        // 캐릭터
        // =========================================================

        final L1PcInstance pc = client.getActiveChar();

        if (pc == null) {
            return;
        }


        MonsterBookRewardDB.ClaimReward(pc, achievementId);
    }
}
