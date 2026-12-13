// 패키지 보상을 봉인 상태에 맞게 지급하도록 준비한다.
package l1j.server.server.model.item.function;

import java.util.ArrayList;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.utils.CommonUtil;

final class PackageRewardStaging {
    private PackageRewardStaging() {}
	static void stageReward(CInventoryTransaction tx, ArrayList<String> notices, int itemId,
			int count, int enchant, int bless, int attr, boolean identified) {
		stage(tx, notices, itemId, count, enchant, bless, attr, true, true);
	}
	static void stageSealedReward(CInventoryTransaction tx, ArrayList<String> notices, int itemId,
			int count, int enchant, int bless, int attr, boolean identified) {
		stage(tx, notices, itemId, count, enchant, bless, attr, false, false);
	}
	private static void stage(CInventoryTransaction tx, ArrayList<String> notices, int itemId,
			int count, int enchant, int bless, int attr, boolean identified, boolean expiry) {
		CItemConstInfo template = CObjectDB.GetItem(itemId);
		if (template == null || count <= 0) throw new IllegalStateException("Missing box reward: " + itemId);
		CItem reward = new CItem(template, count);
		reward.setId(IdFactory.getInstance().nextId());
		reward.setEnchantLevel(enchant);
		reward.setBless(bless);
		reward.setAttrEnchantLevel(attr);
		reward.setIdentified(identified);
		if (expiry && !reward.isStackable()) CommonUtil.SetTodayDeleteTime(reward, 4320);
		if (tx.grant(reward) == null) throw new IllegalStateException("Unable to stage reward: " + itemId);
		notices.add(reward.getLogName());
	}
}
