// 캐릭터에게 보상 아이템을 지급하고 수량을 알린다.
package l1j.server.server.model.item.reward;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.User;
import l1j.server.server.templates.CItemConstInfo;

public class ItemReward extends AbstractReward{
	public static ItemReward newInstance(){
		return new ItemReward();
	}

	private ItemReward(){}

	@Override
	public void do_reward(User pc) {
		int item_id = get_reward_asset_id();
		int item_amount = get_reward_amount();
		CItemConstInfo item = CObjectDB.GetItem(item_id);
		pc.sendPackets(String.format("아이템 %s을(를) %d개 보상받았습니다.", item.getName(), item_amount));
		if(!item.isStackable() && item_amount > 1){
			for(int i=item_amount - 1; i>=0; --i)
				pc.getInventory().CreateOrAddItem(item_id, 1);
		}else{
			pc.getInventory().CreateOrAddItem(item_id, item_amount);
		}
	}
}
