package l1j.server.server.model.network.core.sc.packet;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.function.EnchantCheck;
public final class SC_OwnCharStatus {
    public static boolean send(L1PcInstance pc) { EnchantCheck.event("status", ""); return true; }
}
