package l1j.server.server.model.world.cleanup;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.shared.CObjectType;

public class MapCleanerFilterFactory {
	
	public static MapCleanerFilter createDefaultFilter(){
		int flg = CObjectType.SUMMON | CObjectType.DOLL;
		return new MapCleanerFilter(){
			@Override
			public boolean isFilter(CWorldObject obj){
				if(obj == null || obj.instanceOf(flg) || CInstantZoneManager.isPlayerCompanion(obj))
					return true;
				
				if(obj.instanceOf(CObjectType.PC)){
					User pc = (User)obj;
					if(!pc.isDead())
						//원본 pc.TeleportToLocation(33445, 32794, 4, pc.getHeading(), 169, true, false, true);
						pc.TeleportToLocation(33055, 32748, 4, pc.getHeading(), 169, true, false, true);
					return true;
				}
				return false;
			}
		};
	}
	
	public static MapCleanerFilter createBattleHunterFilter(){
		int flg = CObjectType.SUMMON | CObjectType.DOLL;
		return new MapCleanerFilter(){
			@Override
			public boolean isFilter(CWorldObject obj){
				if(obj == null || obj.instanceOf(flg) || CInstantZoneManager.isPlayerCompanion(obj))
					return true;
				
				return false;
			}
		};
	}
}
