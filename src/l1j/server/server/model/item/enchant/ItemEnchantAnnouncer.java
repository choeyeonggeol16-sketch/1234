package l1j.server.server.model.item.enchant;

import java.util.function.BiConsumer;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Announcement rules for committed enchantments. Neither path decides the outcome. */
public final class ItemEnchantAnnouncer {
    private static final String PREFIX = "어느 아덴 용사 님께서 ";

    private ItemEnchantAnnouncer() {}

    /** The threshold uses the new level, but the displayed name uses the old level. */
    public static void levelChange(L1ItemInstance item, int previous, int current,
            BiConsumer<String, RuntimeException> onFailure) {
        if (!Config.MASTERENCHANTMESS || current < 10) return;
        final String text = PREFIX + "+" + previous + " " + item.getName() + " ";
        try { SC_SystemMessage.broadcast(text + "\\fH인챈트에 성공하였습니다."); }
        catch (RuntimeException failure) { onFailure.accept("broadcast", failure); }
        try { SC_PacketBox.broadcastGreen(text + "\\f2인챈트에 성공하였습니다."); }
        catch (RuntimeException failure) { onFailure.accept("green broadcast", failure); }
    }

    /** Conversions use the recipe flag alone and send green first, then chat, then personal text. */
    static void conversion(L1PcInstance pc, ItemEnchantee recipe, String format, String targetName) {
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
