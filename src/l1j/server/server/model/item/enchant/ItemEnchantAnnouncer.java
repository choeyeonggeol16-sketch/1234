// 아이템 강화나 변환 성공 결과를 공지한다.
package l1j.server.server.model.item.enchant;

import java.util.function.BiConsumer;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class ItemEnchantAnnouncer {
    private static final String PREFIX = "어느 아덴 용사 님께서 ";

    private ItemEnchantAnnouncer() {}

    public static void levelChange(CItem item, int previous, int current,
            BiConsumer<String, RuntimeException> onFailure) {
        if (!Config.MASTERENCHANTMESS || current < 10) return;
        final String text = PREFIX + "+" + previous + " " + item.getName() + " ";
        try { SC_SystemMessage.broadcast(text + "\\fH인챈트에 성공하였습니다."); }
        catch (RuntimeException failure) { onFailure.accept("broadcast", failure); }
        try { SC_PacketBox.broadcastGreen(text + "\\f2인챈트에 성공하였습니다."); }
        catch (RuntimeException failure) { onFailure.accept("green broadcast", failure); }
    }

    static void conversion(User pc, ItemEnchantee recipe, String format, String targetName) {
        if (format == null) return;
        final String message = String.format(format, targetName);
        if (recipe.broadcast()) {
            final String text = PREFIX + message;
            SC_PacketBox.broadcastGreen(text);
            SC_SystemMessage.broadcast(text);
        }
        pc.sendPackets(message);
    }
}
