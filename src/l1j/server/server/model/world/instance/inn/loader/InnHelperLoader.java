package l1j.server.server.model.world.instance.inn.loader;

import l1j.server.server.model.item.CDefinitionScript;

import java.io.IOException;
import java.util.HashMap;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.instance.inn.InnHelper;
import l1j.server.server.model.world.instance.inn.InnMapInfo;

public class InnHelperLoader {
	private static InnHelperLoader _instance;
	public static InnHelperLoader getInstance(){
		if(_instance == null)
			_instance = new InnHelperLoader();
		return _instance;
	}
	
	private final HashMap<Integer, InnHelper> _helpers = new HashMap<>(32);
	private InnHelperLoader(){
		try (var rs = CDefinitionScript.open("tb_inn_helper")) {
			HashMap<Integer, InnMapInfo[]> maps = new HashMap<>();
			while(rs.next()){
				InnHelper helper = InnHelper.create();
				helper.setHelperId(rs.getInt("helperId"));
				helper.setInnId(rs.getInt("innId"));
				helper.setMapInfo(maps.computeIfAbsent(helper.getInnId(), InnMapInfoLoader::getMapInfo));
				_helpers.put(helper.getHelperId(), helper);
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load tb_inn_helper definitions", e); }
	}
	
	public InnHelper get(int helperId){
		return _helpers.get(helperId);
	}
	
	public boolean onResult(L1NpcInstance npc, L1PcInstance pc, String action, int amount){
		InnHelper helper = get(npc.getNpcId());
		if(helper != null){
			try {
				helper.onResult(npc, pc, action, amount);
			} catch (IOException e) {
				e.printStackTrace();
			}
			return true;
		}
		return false;
	}
	
	public boolean onTalk(L1NpcInstance npc, L1PcInstance pc){
		InnHelper helper = get(npc.getNpcId());
		if(helper != null){
			helper.onTalk(npc, pc);
			return true;
		}
		return false;
	}
	
	public boolean onAction(L1NpcInstance npc, L1PcInstance pc, String action){
		InnHelper helper = get(npc.getNpcId());
		if(helper != null){
			try {
				helper.onAction(npc, pc, action);
			} catch (IOException e) {
				e.printStackTrace();
			}
			return true;
		}
		return false;
	}
}
