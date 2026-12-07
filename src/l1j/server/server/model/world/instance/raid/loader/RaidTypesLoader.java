package l1j.server.server.model.world.instance.raid.loader;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.HashMap;

import l1j.server.server.model.world.instance.raid.RaidType;

/** 레이드 인스턴스의 기본이 되는 레이드 템플릿(RaidType 클래스)를 로드하고 관리하는 클래스 **/
public class RaidTypesLoader {
    private static volatile RaidTypesLoader _instance;

    public static RaidTypesLoader getInstance() {
        RaidTypesLoader current = _instance;
        if (current != null) return current;
        synchronized (RaidTypesLoader.class) {
            if (_instance == null) _instance = new RaidTypesLoader();
            return _instance;
        }
    }

    public static synchronized void release() {
        _instance = null;
    }

    public static synchronized void reload() {
        _instance = new RaidTypesLoader();
    }

	private HashMap<Integer, RaidType> _raidTypes;
	private RaidTypesLoader(){
		load();
	}
	
	private void load(){
		RaidType			type	= null;
		_raidTypes 					= new HashMap<Integer, RaidType>(4);
		
		try (var rs = CDefinitionScript.open("tb_mjraid_types")) {
			while(rs.next()){
				type = new RaidType();
				if(type.setInformation(rs))
					_raidTypes.put(type.getId(), type);
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load raid definitions", e); }
	}
	

	
	public RaidType get(int i){
		return _raidTypes.get(i);
	}
}
