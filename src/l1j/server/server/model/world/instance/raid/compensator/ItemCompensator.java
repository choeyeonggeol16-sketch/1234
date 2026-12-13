// 설정된 확률에 따라 레이드 보상 아이템을 지정 위치 주변에 떨어뜨린다.
package l1j.server.server.model.world.instance.raid.compensator;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.shared.GameRandom;

public class ItemCompensator implements CompensatorElement{

	private int	_itemid;
	private int	_count;
	private int _rate;

	public ItemCompensator(int itemid, int count, int rate){
		_itemid = itemid;
		_count	= count;
		_rate	= rate;
	}

	@Override
	public void compensate(Object obj) {
		if(_itemid < 0 || _count <= 0)
			return;

		if(GameRandom.nextInt(100) + 1 > _rate)
			return;

		try{
			int[] arr 	= (int[])obj;
			int mid		= arr[0];
			int x		= arr[1];
			int y		= arr[2];
			int xi		= 1;
			int yi		= 1;
			if(GameRandom.nextBoolean())
				xi = -1;
			if(GameRandom.nextBoolean())
				yi = -1;

            var template = CObjectDB.GetItem(_itemid);
            if (template == null) {
                System.out.println("레이드 보상 아이템을 찾을 수 없습니다. ID " + _itemid);
                return;
            }
            var location = new CLocation(x + GameRandom.nextInt(3) * xi, y + GameRandom.nextInt(3) * yi, mid);
            CGroundInventory.dropRaidReward(location, template, _count);
		}catch(Exception e){
			e.printStackTrace();
		}
	}
}
