package l1j.server.server.model.item.Card.command;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class NeigeMorph {
    private static final int SCROLL = 875640379;
    private NeigeMorph() {}

    static boolean canPay(L1PcInstance pc, boolean classCard) {
        if (!pc.getInventory().HaveItemByClassId(SCROLL, 1)) {
            if (classCard) SC_SystemMessage.send(pc, "변신주문서가 부족합니다.");
            else SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
            return false;
        }
        if (pc.isInvisble()) {
            if (classCard) SC_SystemMessage.send(pc, "지금은 사용할 수 없는 상태입니다.");
            else pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
            return false;
        }
        return true;
    }

    static void owned(L1PcInstance pc, int cardId, int appearance) {
        owned(pc, cardId, appearance, appearance);
    }

    static void owned(L1PcInstance pc, int cardId, int male, int female) {
        if (pc.getAccount().getTransformCard(cardId) != 0 && canPay(pc, false)) {
            applyPaid(pc, male == female || pc.get_sex() == 0 ? male : female);
        }
    }

    static void applyPaid(L1PcInstance pc, int appearance) {
        CTransform.TransformWithCost(pc, appearance, 14_400, TransformType.ITEM_MAGIC, true,
                SCROLL, 1, () -> {
                    SC_SkillSound.send(pc, pc.getId(), 6082);
                    SC_SkillSound.broadcast(pc, pc.getId(), 6082);
                });
    }

    private static void classMorph(L1PcInstance pc, int male, int female) {
        if (!canPay(pc, true)) return;
        int appearance = male == female || pc.get_sex() == 0 ? male : female;
        CTransform.TransformWithCost(pc, appearance, 14_400, TransformType.ITEM_MAGIC, true,
                SCROLL, 1, () -> {
                    long sound = SC_SkillSound.pack(pc.getId(), 6082);
                    SC_SkillSound.sendPacked(pc, sound);
                    SC_SkillSound.broadcastPacked(pc, sound);
                });
    }

    public static void myth(L1PcInstance pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;

        Account acc = pc.getAccount();
        int targetSprite = -1;

        // 클래스별 신화 카드 보유 여부 및 변신 번호 결정
        if (pc.isCrown() && acc.getInfo_class_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 21082 : 21086;
        }
        else if (pc.isKnight() && acc.getInfo_ki_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 19082 : 18942;
        }
        else if (pc.isElf() && acc.getInfo_el_poly() != 0) {
            if (pc.get_sex() == 0) {
                targetSprite = (pc.getCurrentSpriteId() == 21070) ? 21053 : 21070;
            } else {
                targetSprite = (pc.getCurrentSpriteId() == 21066) ? 21049 : 21066;
            }
        }
        else if (pc.isWizard() && acc.getInfo_wi_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 21074 : 21078;
        }
        else if (pc.isDarkelf() && acc.getInfo_da_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 21090 : 21094;
        }
        else if (pc.isWarrior() && acc.getInfo_wa_poly() != 0) {
            targetSprite = 19086; // 전사는 남녀 공통
        }
        else if (pc.isDragonknight() && acc.getInfo_drag_poly() != 0) {
            targetSprite = 19090; // 용기사 남녀 공통
        }
        else if (pc.isBlackwizard() && acc.getInfo_il_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 21132 : 21136;
        }

        //  보유 카드가 없거나 해당 클래스가 아니면 종료
        if (targetSprite != -1) classMorph(pc, targetSprite, targetSprite);
    }

    public static void syarna(L1PcInstance pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;

        Account acc = pc.getAccount();

        // 샤르나 카드 보유 여부 체크 (legend09 = 샤르나)
        if (acc.getlegend09() == 0) return;

        // 변신 불가 클래스 체크 (전사, 용기사, 환술사)
        if (pc.isWarrior() || pc.isDragonknight() || pc.isBlackwizard()) {
            SC_ChatPacket.sendDirect(pc, pc, "\\aG샤르나 변신은 용기사, 전사, 환술사는 불가합니다.");
            return;
        }
        // 클래스 및 성별에 따른 변신 Sprite ID 결정
        int maleSprite = -1;
        int femaleSprite = -1;

        if (pc.isCrown()) {
            maleSprite = 15254; femaleSprite = 15258;
        } else if (pc.isKnight()) {
            maleSprite = 15272; femaleSprite = 15276;
        } else if (pc.isElf()) {
            maleSprite = 15280; femaleSprite = 15284;
        } else if (pc.isWizard()) {
            maleSprite = 15296; femaleSprite = 15300;
        } else if (pc.isDarkelf()) {
            maleSprite = 15288; femaleSprite = 15292;
        }

        // 해당 사항 없는 경우 종료
        if (maleSprite != -1) classMorph(pc, maleSprite, femaleSprite);
    }
}
