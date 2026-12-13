// 투견 강화 아이템으로 전투 피해 수치를 조정한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.arena.dogfight.instance.CDogFightFighter;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;

public final class DogFightEnhancementItems {
    private DogFightEnhancementItems() {}
	public static void 투견조작(User pc, int targetId, CItem item) {
		SC_AttackPacket.send(pc.getNetConnection(), pc, 0, ActionCodes.ACTION_Wand);
		SC_AttackPacket.broadcast(pc, 0, ActionCodes.ACTION_Wand);
		CWorldObject target = CWorld.getInstance().findObject(targetId);

		if (target != null && target instanceof CDogFightFighter) {

			((CDogFightFighter)target).set_min_damage(((CDogFightFighter)target).get_min_damage() + Config.투견최소랜덤데미지);
			((CDogFightFighter)target).set_max_damage(((CDogFightFighter)target).get_max_damage() + Config.투견최대랜덤데미지);
			((CDogFightFighter)target).set_attackdelay_reduce(((CDogFightFighter)target).get_attackdelay_reduce() + Config.투견공속);
			SC_ChatPacket.sendDirect(pc, pc, "해당 투견의 [공격력: 최소범위 +"+Config.투견최소랜덤데미지+" / 최대범위 +"+Config.투견최대랜덤데미지+"] [공속: "+Config.투견공속+"] 증가하였습니다");

			pc.getInventory().updateItem(item, CUserInventory.COL_CHARGE_COUNT);
		} else {
			SC_ChatPacket.sendDirect(pc, pc, "투견에만 사용가능합니다.");
		}
	}
}
