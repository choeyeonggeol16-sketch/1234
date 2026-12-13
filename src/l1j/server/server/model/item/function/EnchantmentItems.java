// 장비 속성 및 장신구 종류별 강화 요청을 처리한다.
package l1j.server.server.model.item.function;

import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class EnchantmentItems {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private EnchantmentItems() {}
	public static void AttrEnchant(User pc, CItem scroll, CItem weapon,
			CEnchantOptionDB options) {
		AttributeEnchantScrollEffects.AttrEnchant(pc, scroll, weapon, options);
	}

	public static void enchant_insignia(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		InsigniaProtectionScrolls.enchant_insignia(pc, scroll, target, options);
	}

	public static void enchant_should(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		ShoulderProtectionScrolls.enchant_should(pc, scroll, target, options);
	}

	public static void enchant_sentence(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		EmblemProtectionScrolls.enchant_sentence(pc, scroll, target, options);
	}

	public static void enchant_roomtis(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		RoomtisProtectionScrolls.enchant_roomtis(pc, scroll, target, options);
	}

	public static void enchant_snapper(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		SnapperProtectionScrolls.enchant_snapper(pc, scroll, target, options);
	}

	public static void enchant_insignia1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		InsigniaProtectionScrolls.enchant_insignia1(pc, scroll, target, options);
	}

	public static void enchant_sentence1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		EmblemProtectionScrolls.enchant_sentence1(pc, scroll, target, options);
	}

	public static void enchant_roomtis1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		RoomtisProtectionScrolls.enchant_roomtis1(pc, scroll, target, options);
	}

	public static void enchant_snapper1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
		SnapperProtectionScrolls.enchant_snapper1(pc, scroll, target, options);
	}

	public static void SuccessEnchant(User pc, CItem item, CUserSocket client, int i) {
        EnchantmentOutcomeEffects.SuccessEnchant(pc, item, client, i);
    }

	public static void FailureEnchant(User pc, CItem item, CUserSocket client) {
        EnchantmentOutcomeEffects.FailureEnchant(pc, item, client);
    }

}
