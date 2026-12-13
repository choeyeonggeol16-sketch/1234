// 레이드 개설 조건을 불러오고 요청에 맞는 레이드를 생성한다.
package l1j.server.server.model.world.instance.raid.loader;

import java.util.HashMap;

import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.raid.creator.RaidCreator;

public class RaidCreatorLoader {
    private static volatile RaidCreatorLoader _instance;

    public static RaidCreatorLoader getInstance() {
        RaidCreatorLoader current = _instance;
        if (current != null) return current;
        synchronized (RaidCreatorLoader.class) {
            if (_instance == null) _instance = new RaidCreatorLoader();
            return _instance;
        }
    }

    public static synchronized void release() {
        _instance = null;
    }

    public static synchronized void reload() {
        _instance = new RaidCreatorLoader();
    }

	private HashMap<Integer, RaidCreator> _creatorMaps;
	private RaidCreatorLoader(){
		load();
	}

	private void load(){
		RaidCreator		creator	= null;
		_creatorMaps 				= new HashMap<Integer, RaidCreator>(4);

		try (var rs = CDefinitionScript.open("mjraid_creator_items")) {
			while(rs.next()){
				creator = new RaidCreator();
				if(creator.setInformation(rs))
					_creatorMaps.put(creator.getNeedItemId(), creator);
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load raid definitions", e); }
	}

	public boolean createRaid(User pc, CItem item){
		RaidCreator creator = _creatorMaps.get(item.getItemId());
		if(creator != null){
			int castle_id1 = CCastleLocation.getCastleIdByArea(pc);
			if (castle_id1 != 0) {
				pc.sendPackets("공성지역은 소환이 불가능합니다.");
				return true;
			}
			if (pc.getZoneType() != 1) {
				pc.sendPackets("세이프티존 에서만 사용이 가능합니다.");
				return true;
			}
			creator.create(pc, item);
			return true;
		}
		return false;
	}
}
