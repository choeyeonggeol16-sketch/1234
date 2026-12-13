// 장신구 축복 주문서의 대상과 성공 여부를 판정한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isAccessoryEnchantTarget;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;

final class AccessoryBlessingScrollEffects {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private AccessoryBlessingScrollEffects() {}

    static void 악세인챈(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        applyAccessoryBlessing(pc, scroll, target, options, false);
    }

    static void 악세인챈100(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        applyAccessoryBlessing(pc, scroll, target, options, true);
    }

    private static void applyAccessoryBlessing(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options, boolean guaranteed) {
        if (!isOwnedScrollTarget(pc, scroll, target)) return;
        if (target.getBless() >= 128) {
            pc.sendPackets("봉인된 아이템에는 사용할 수 없습니다.");
            return;
        }
        if (!isAccessoryEnchantTarget(target)) {
            pc.sendPackets("반지,목걸이에만 강화가 가능합니다.");
            return;
        }
        if (target.isEquipped()) {
            SC_ServerMessage.send(pc, 4302);
            return;
        }
        if (target.get_bless_level() == 5) {
            pc.sendPackets("더 이상 강화는 불가능합니다.");
            return;
        }
        final boolean rollWon = GameRandom.nextInt(100) < options.setting(guaranteed ? "악세축복3단" : "악세축복1단");
        final boolean success = guaranteed || rollWon;
        final int nextLevel = guaranteed && rollWon ? 8 : 7;
        final String name = target.getLogName();
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                        CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (!tx.debit(scroll, 1)) return;
            if (success) tx.change(target, image -> {
                image.setBless(0);
                image.set_bless_level(nextLevel);
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc, "악세 강화 주문서 저장에 실패했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                ItemActionCompletion.finishCommittedConsumable(pc, scroll);
                try {
                    pc.sendPackets(name + (success
                                            ? (nextLevel == 8 ? "\\aL에 축복의 기운 2단계가 스며듭니다." : "\\aL에 축복의 기운 1단계가 스며듭니다.")
                                            : "\\fH에 축복의 기운이 스며들지 못했습니다."));
                } catch (RuntimeException notificationFailure) {
                    ITEM_USE2_LOG.log(Level.WARNING, "Special enchant post-commit notification failed", notificationFailure);
                }
                try {
                    if (success) SC_SkillSound.send(pc, pc.getId(), 8857);
                } catch (RuntimeException notificationFailure) {
                    ITEM_USE2_LOG.log(Level.WARNING, "Special enchant post-commit notification failed", notificationFailure);
                }
            });
        } catch (RuntimeException failure) {
            ITEM_USE2_LOG.log(Level.WARNING,
                    (guaranteed ? "Accessory enchant 100 prepare failed: " : "Accessory enchant prepare failed: ") + pc.getId(), failure);
            SC_SystemMessage.send(pc, "악세 강화 주문서를 처리하지 못했습니다.");
        }
    }
}
