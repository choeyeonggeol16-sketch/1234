// 레이드별 보상 설정을 불러오고 지급 방식을 조회한다.
package l1j.server.server.model.world.instance.raid.loader;

import java.util.ArrayList;
import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.raid.compensator.CompensatorElement;
import l1j.server.server.model.world.instance.raid.compensator.ExpCompensator;
import l1j.server.server.model.world.instance.raid.compensator.GiveItemCompensator;
import l1j.server.server.model.world.instance.raid.compensator.ItemCompensator;

public class RaidCompensatorLoader {
    private static volatile RaidCompensatorLoader _instance;

    public static RaidCompensatorLoader getInstance() {
        RaidCompensatorLoader current = _instance;
        if (current != null) return current;
        synchronized (RaidCompensatorLoader.class) {
            if (_instance == null) _instance = new RaidCompensatorLoader();
            return _instance;
        }
    }

    public static synchronized void release() {
        _instance = null;
    }

    public static synchronized void reload() {
        _instance = new RaidCompensatorLoader();
    }

	private HashMap<Integer, ArrayList<CompensatorElement>> _compensators;
	private RaidCompensatorLoader(){

		CompensatorElement element 			= null;
		String column						= null;
		String type							= null;
		int rid								= 0;
		int col1							= 0;
		int col2							= 0;
		int col3							= 0;
		ArrayList<CompensatorElement> list	= null;
		_compensators						= new HashMap<Integer, ArrayList<CompensatorElement>>();
		try (var rs = CDefinitionScript.open("mjraid_compensators")) {
			while(rs.next()){
				column	= "raidId";
				rid		= rs.getInt(column);

				column	= "type";
				type	= rs.getString(column);

				column	= "col1";
				col1	= rs.getInt(column);

				column	= "col2";
				col2	= rs.getInt(column);

				column	= "col3";
				col3	= rs.getInt(column);
				if(type.equalsIgnoreCase("exp"))
					element = new ExpCompensator(col1);
				else if(type.equalsIgnoreCase("item"))
					element = new ItemCompensator(col1, col2, col3);
				else if(type.equalsIgnoreCase("commonItem"))
					element = new GiveItemCompensator(col1, col2);
				else
					continue;

				list = _compensators.get(rid);
				if(list == null){
					list = new ArrayList<CompensatorElement>();
					_compensators.put(rid, list);
				}
				list.add(element);
			}

		} catch (Exception e) {
            throw new IllegalStateException("Cannot load raid compensator definitions", e);
        }
	}

	public ArrayList<CompensatorElement> get(int i){
		return _compensators.get(i);
	}

}
