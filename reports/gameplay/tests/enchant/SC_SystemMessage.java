package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.function.EnchantCheck;
public final class SC_SystemMessage {
    public static void broadcast(String text) { EnchantCheck.event("chat", text); }
    public static boolean send(L1PcInstance pc, String text) { EnchantCheck.event("self", text); return true; }
}
