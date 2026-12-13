// 휘장 강화 한도를 확인하고 보호 주문서 강화를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

final class InsigniaProtectionScrolls {
    private InsigniaProtectionScrolls() {}

	public static void enchant_insignia(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
        applyInsigniaProtection(pc, scroll, target, options, false);
    }

	public static void enchant_insignia1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
        applyInsigniaProtection(pc, scroll, target, options, true);
    }

    private static void applyInsigniaProtection(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options, boolean guaranteed) {
		if (!SpecialEnchantScrolls.isOwnedScrollTarget(pc, scroll, target)) return;
		int target_enchant = target.getEnchantLevel();
		if (target.getBless() >= 128) {
			SC_ServerMessage.send(pc, 79);
			return;
		}

		if (!AccessoryEnchantCap.canStrengthen(target.getItemId(), target_enchant)) {
			SC_SystemMessage.send(pc, AccessoryEnchantCap.NOTICE);
			return;
		}
		if (target_enchant >= options.setting("Insignia_Level")) {
			pc.sendPackets("휘장은 +" + (options.setting("Insignia_Level")) + (guaranteed ? " 이상 인챈트할 수 없습니다." : " 이상 보호주문서로 인챈트할 수 없습니다."));
			pc.sendPackets("제한해제시 공지 하겠습니다.");
			return;
		}
		ItemReceiptOperations.UseProtectionEnchant(pc, scroll, target,
				guaranteed || GameRandom.isWinning(100, options.legacyRate("Insignia", target_enchant)), !guaranteed);
	}
}
