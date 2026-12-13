// 폭죽과 알파벳 아이템을 소모하고 축하 효과음을 재생한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

import java.util.logging.Level;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class CelebrationSoundItems {
    private CelebrationSoundItems() {}

    static ItemActionResult fireworks(ItemActionContext use) {
        final int soundid = switch (use.itemId()) {
            case 40136 -> 2046;
            case 40137 -> 2047;
            case 40138 -> 2048;
            case 40139 -> 2040;
            case 40140 -> 2051;
            case 40141 -> 2028;
            case 40142 -> 2036;
            case 40143 -> 2041;
            case 40144 -> 2053;
            case 40145 -> 2029;
            case 40146 -> 2039;
            case 40147 -> 2045;
            case 40148 -> 2043;
            case 40149 -> 2034;
            case 40150 -> 2055;
            case 40151 -> 2032;
            case 40152 -> 2031;
            case 40153 -> 2038;
            case 40154 -> 3198;
            case 40155 -> 2044;
            case 40156 -> 2042;
            case 40157 -> 2035;
            case 40158 -> 2049;
            case 40159 -> 2033;
            case 40160 -> 2030;
            case 40161 -> 2037;
            default -> 3198;
        };
        return consumeSound(use.player(), use.item(), soundid, true);
    }

    static ItemActionResult alphabetSound(ItemActionContext use) {
        return consumeSound(use.player(), use.item(), use.itemId() - 34946, false);
    }

    private static ItemActionResult consumeSound(User pc, CItem item, int soundid, boolean firework) {
        final long sound = SC_SkillSound.pack(pc.getId(), soundid);
        UseDurableConsume(pc, item, () -> {
            try {
                try {
                    SC_SkillSound.sendPacked(pc, sound);
                } catch (RuntimeException outputFailure) {
                    CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                            (firework ? "Committed fireworkSound send failed: " : "Committed alphabetSound send failed: ")
                            + pc.getId(), outputFailure);
                }
                try {
                    SC_SkillSound.broadcastPacked(pc, sound);
                } catch (RuntimeException outputFailure) {
                    CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                            (firework ? "Committed fireworkSound broadcast failed: " : "Committed alphabetSound broadcast failed: ")
                            + pc.getId(), outputFailure);
                }
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
        return ItemActionResult.STOP;
    }
}
