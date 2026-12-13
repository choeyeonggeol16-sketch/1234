// 경험치 상자와 복구권의 사용 조건을 확인하고 결과를 알린다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.CreatureItemActions.ITEM_USE2_LOG;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

import java.util.logging.Level;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class ExperienceRecoveryConsumables {
    private ExperienceRecoveryConsumables() {}

    static ItemActionResult handleOpenExperienceBox(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        {
            long now = System.currentTimeMillis() / 1000;
            if (pc.getQuizTime() + 1 > now) {
                long sec = (pc.getQuizTime() + 1) - now;
                SC_ChatPacket.sendDirect(pc, pc, sec + "초 후에 가능합니다.");
                return ItemActionResult.STOP;
            }
            UseDurableConsume(pc, item, () -> {
                try {
                    pc.setCurrentMp(pc.getCurrentMp() + 300);
                    try {
                        SC_SystemMessage.send(pc, "당신의 MP가 회복 되었습니다.");
                    } catch (RuntimeException outputFailure) {
                        ITEM_USE2_LOG.log(Level.WARNING,
                                "Experience box notice failed after commit: " + pc.getId(), outputFailure);
                    }
                    try {
                        SC_SkillSound.send(pc, pc.getId(), 190);
                    } catch (RuntimeException outputFailure) {
                        ITEM_USE2_LOG.log(Level.WARNING,
                                "Experience box sound failed after commit: " + pc.getId(), outputFailure);
                    }
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            return ItemActionResult.STOP;
        }
    }

    static ItemActionResult handleRecoveryVoucherNotice(ItemActionContext use) {
        SC_SystemMessage.send(use.player(), "아덴 성당에서 경험치를 무료로 복구할 수 있습니다.");
        return ItemActionResult.COMPLETE;
    }

}
