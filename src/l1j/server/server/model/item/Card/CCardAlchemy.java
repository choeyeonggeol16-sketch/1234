package l1j.server.server.model.item.Card;

import l1j.server.Config;
import l1j.server.server.Account;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.Card.CCardFusion.Face;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_DisplayEffect;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.DelaySender;
import l1j.server.server.utils.MessageUtil;

import static l1j.server.server.model.item.Card.CCardFusion.*;

/** Validate and draw before the receipt. Publish effects only after inventory replay. */
public final class CCardAlchemy {
    private CCardAlchemy() {}

    // Draws follow the historical reward order, independently of the client's icon order.
    private static final int[] HERO_DRAWS = {
        1, 19, 20, 21, 22, 23, 24, 11, 35, 36, 14, 17, 16, 28, 29, 30, 8, 9,
        4, 5, 6, 7, 10, 12, 13, 31, 26, 32, 27, 2, 33, 3, 15, 18, 34, 25
    };
    // Legend failure draws only the first 23. Hero success has 13 extra weighted slots.
    private static final int[] LEGEND_DRAWS = {
        101, 102, 103, 104, 105, 106, 107, 108, 109, 121, 110, 111, 112, 113, 122, 114,
        115, 116, 117, 118, 119, 123, 120,
        103, 105, 106, 107, 108, 109, 121, 110, 111, 112, 113, 122, 114
    };
    // On failed myth synthesis the first and last draws both award 211, and the tenth awards 201.
    private static final int[] MYTH_FAILURE = {211, 202, 203, 204, 205, 206, 207, 208, 209, 201, 211};
    static final Face UNIQUE = new Face(2856, 875640295, "[유일]지배자 기르타스");

    public static boolean synthesize(L1PcInstance pc, CCardFusion grade) {
        if (pc == null || pc.getAccount() == null) return false;
        Account acc = pc.getAccount();
        int a = acc.getInfo_card_a();
        int b = acc.getInfo_card_b();
        int c = grade == LEGEND ? 0 : acc.getInfo_card_c();
        int d = grade == LEGEND ? 0 : acc.getInfo_card_d();
        if (!validSelection(acc, grade, a, b, c, d)) {
            SC_SystemMessage.send(pc, grade == HERO ? "합성에 필요한 카드가 부족하거나 올바르지 않습니다."
                    : "합성에 필요한 카드가 부족합니다.");
            return false;
        }
        if (!pc.getInventory().HaveItemByClassId(40308, grade.cost())) {
            SC_SystemMessage.send(pc, "합성에 필요한 아데나가 부족합니다.");
            return false;
        }
        if (!AreaBasedRule.isRawSafetyTile(pc)) {
            SC_SystemMessage.send(pc, "안전한 지역에서만 사용할 수 있습니다.");
            return false;
        }

        final int chance;
        final int roll;
        if (grade == MYTH) {
            chance = Config.sole_per + (pc.신화합성확률증가 ? Config.sole_per_potion : 0);
            roll = GameRandom.nextInt(100) + 1;
        } else {
            roll = GameRandom.nextInt(100) + 1;
            chance = grade == HERO ? Config.legend_per + (pc.영웅합성확률증가 ? Config.legend_per_potion : 0)
                    : Config.myth_per + (pc.전설합성확률증가 ? Config.myth_per_potion : 0);
        }
        boolean success = roll <= chance;
        Face result = draw(pc, grade, success);
        return CardAlchemyReceipt.submit(pc, acc, grade.cost(), result.itemId(), grade.tier,
                a, b, c, d, grade == LEGEND ? 2 : 4,
                () -> committed(pc, grade, result, chance, roll, success));
    }

    private static boolean validSelection(Account acc, CCardFusion grade, int a, int b, int c, int d) {
        if (grade == LEGEND) {
            return a != b && CTransformCardDB.allowsFusion(a, grade.tier) && CTransformCardDB.allowsFusion(b, grade.tier)
                    && acc.getTransformCard(a) > 1 && acc.getTransformCard(b) > 1;
        }
        if (grade == HERO) {
            if (!spareHero(acc, a) || !spareHero(acc, b) || !spareHero(acc, c) || !spareHero(acc, d)) return false;
        } else {
            if (!CTransformCardDB.allowsFusion(a, grade.tier) || !CTransformCardDB.allowsFusion(b, grade.tier)
                    || !CTransformCardDB.allowsFusion(c, grade.tier) || !CTransformCardDB.allowsFusion(d, grade.tier)
                    || acc.getTransformCard(a) <= 1 || acc.getTransformCard(b) <= 1
                    || acc.getTransformCard(c) <= 1 || acc.getTransformCard(d) <= 1) return false;
        }
        return a != b && a != c && a != d && b != c && b != d && c != d;
    }

    private static boolean spareHero(Account acc, int id) {
        return CTransformCardDB.allowsFusion(id, HERO.tier) && acc.getTransformCard(id) > 1;
    }

    private static Face draw(L1PcInstance pc, CCardFusion grade, boolean success) {
        return switch (grade) {
            case HERO -> {
                int index = GameRandom.nextInt(36);
                yield success ? LEGEND.face(LEGEND_DRAWS[index], 0) : HERO.face(HERO_DRAWS[index], 0);
            }
            case LEGEND -> {
                if (!success) yield LEGEND.face(LEGEND_DRAWS[GameRandom.nextInt(23)], 0);
                int sex = pc.get_sex();
                yield MYTH.face(201 + GameRandom.nextInt(11), sex);
            }
            case MYTH -> {
                int index = GameRandom.nextInt(11); // success consumes the second draw as well
                int sex = pc.get_sex();
                yield success ? UNIQUE : MYTH.face(MYTH_FAILURE[index], sex);
            }
        };
    }

    private static void committed(L1PcInstance pc, CCardFusion grade, Face result,
                                  int chance, int roll, boolean success) {
        // A send failure must not restore the consumed bonus.
        switch (grade) {
            case HERO -> pc.영웅합성확률증가 = false;
            case LEGEND -> pc.전설합성확률증가 = false;
            case MYTH -> pc.신화합성확률증가 = false;
        }
        if (pc.isGm()) SC_SystemMessage.send(pc,
                (grade == MYTH ? "신화 합성 확률: " : "합성 확률: ") + chance + "% (주사위: " + roll + ")");
        if (grade == MYTH && success) {
            SC_SkillSound.send(pc, pc.getId(), 21175);
            SC_DisplayEffect.send(pc, 4);
            CWorldWork.scheduleRequired(UNIQUE_BROADCAST, 2300L);
        } else {
            SC_SkillSound.send(pc, pc.getId(), 21128);
            if (grade == HERO && !success) {
                SC_DisplayEffect.send(pc, 20);
                failureSound(pc);
            } else if (grade == HERO) {
                effects(pc, 1, 21);
            } else if (grade == LEGEND && !success) {
                effects(pc, 21, 1);
            } else {
                effects(pc, 7, 22);
            }
            if (success) broadcast(result, grade == LEGEND);
        }

        grade.showResult(pc, result);
        String message = result.name() + " 카드를 획득하였습니다.";
        if (grade == HERO) {
            SC_ChatPacket.sendDirect(pc, pc, message, 1);
            SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, (success ? "\\aF" : "\\aG") + message);
            return;
        }
        if (grade == LEGEND) {
            SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, (success ? "\\aH" : "\\aF") + message);
        } else if (success) {
            DelaySender.sendGreen(pc, message, 2300L);
        } else {
            failureSound(pc);
            SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, message);
        }
        SC_ChatPacket.sendDirect(pc, pc, message, 1);
    }

    private static void effects(L1PcInstance pc, int first, int second) {
        SC_DisplayEffect.send(pc, first);
        SC_DisplayEffect.send(pc, second);
    }

    private static void failureSound(L1PcInstance pc) {
        SC_SkillSound.send(pc, pc.getId(), 7976);
        SC_SkillSound.broadcast(pc, pc.getId(), 7976);
    }

    private static final Runnable UNIQUE_BROADCAST = () -> broadcast(UNIQUE, false);

    private static void broadcast(Face result, boolean compact) {
        String prefix = "어느 아덴 용사 님께서 " + result.name();
        String msg = prefix + " 카드 합성에 성공하였습니다.";
        MessageUtil.toAllPlayers(msg);
        MessageUtil.greenMessageToAllPlayers(compact ? prefix + "카드 합성에 성공하였습니다." : msg);
    }
}
