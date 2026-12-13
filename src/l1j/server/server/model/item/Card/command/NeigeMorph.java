// 변신 카드 보유 여부와 주문서 비용을 확인하고 변신을 적용한다.
package l1j.server.server.model.item.Card.command;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class NeigeMorph {
    private static final int SCROLL = 875640379;
    private NeigeMorph() {}

    static boolean canPay(User pc, boolean classCard) {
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

    static void owned(User pc, int cardId, int appearance) {
        owned(pc, cardId, appearance, appearance);
    }

    static void owned(User pc, int cardId, int male, int female) {
        if (pc.getAccount().getTransformCard(cardId) != 0 && canPay(pc, false)) {
            applyPaid(pc, male == female || pc.get_sex() == 0 ? male : female);
        }
    }

    static void applyPaid(User pc, int appearance) {
        CTransform.TransformWithCost(pc, appearance, 14_400, TransformType.ITEM_MAGIC, true,
                SCROLL, 1, () -> {
                    SC_SkillSound.send(pc, pc.getId(), 6082);
                    SC_SkillSound.broadcast(pc, pc.getId(), 6082);
                });
    }

    private static void classMorph(User pc, int male, int female) {
        if (!canPay(pc, true)) return;
        int appearance = male == female || pc.get_sex() == 0 ? male : female;
        CTransform.TransformWithCost(pc, appearance, 14_400, TransformType.ITEM_MAGIC, true,
                SCROLL, 1, () -> {
                    long sound = SC_SkillSound.pack(pc.getId(), 6082);
                    SC_SkillSound.sendPacked(pc, sound);
                    SC_SkillSound.broadcastPacked(pc, sound);
                });
    }

    public static void myth(User pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;

        Account acc = pc.getAccount();
        int targetSprite = -1;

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
            targetSprite = 19086;
        }
        else if (pc.isDragonknight() && acc.getInfo_drag_poly() != 0) {
            targetSprite = 19090;
        }
        else if (pc.isBlackwizard() && acc.getInfo_il_poly() != 0) {
            targetSprite = (pc.get_sex() == 0) ? 21132 : 21136;
        }

        if (targetSprite != -1) classMorph(pc, targetSprite, targetSprite);
    }

    public static void syarna(User pc) {
        if (pc == null || pc.isDead() || pc.getAccount() == null) return;

        Account acc = pc.getAccount();

        if (acc.getlegend09() == 0) return;

        if (pc.isWarrior() || pc.isDragonknight() || pc.isBlackwizard()) {
            SC_ChatPacket.sendDirect(pc, pc, "\\aG샤르나 변신은 용기사, 전사, 환술사는 불가합니다.");
            return;
        }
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

        if (maleSprite != -1) classMorph(pc, maleSprite, femaleSprite);
    }
}
