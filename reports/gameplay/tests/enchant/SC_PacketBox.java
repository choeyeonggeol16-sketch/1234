package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.item.function.EnchantCheck;
public final class SC_PacketBox {
    public static void broadcastGreen(String text) { EnchantCheck.event("green", text); }
}
