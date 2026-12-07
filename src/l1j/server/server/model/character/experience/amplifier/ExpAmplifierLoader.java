package l1j.server.server.model.character.experience.amplifier;

import l1j.server.server.model.item.CDefinitionScript;

import java.util.ArrayList;
import java.util.HashMap;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.utils.GameUtils;

public class ExpAmplifierLoader {
    private static volatile ExpAmplifierLoader _instance;
    public static ExpAmplifierLoader getInstance(){
        ExpAmplifierLoader current = _instance;
        if (current != null) return current;
        synchronized (ExpAmplifierLoader.class) {
            current = _instance;
            if (current == null) _instance = current = new ExpAmplifierLoader();
        }
        return current;
    }
	
	public static void release(){
		if(_instance != null){
			_instance.clear();
			_instance = null;
		}
	}
	
	public static synchronized void reload() { _instance = new ExpAmplifierLoader(); }
	
	private HashMap<Integer, ExpAmplifier> 	_amps;
	private ExpAmplifierLoader(){
		ExpAmplifier			amp		= null;
		ArrayList<Integer>		maps		= null;
		int							msgid		= 0;
		int							magnifier= 0;
		int							id			= 0;
		_amps									= new HashMap<Integer, ExpAmplifier>(32);
		try (var rs = CDefinitionScript.open("tb_mjexpampsystem")) {
			while(rs.next()){
				String s 	= rs.getString("maps");
				msgid 		= rs.getInt("msgid");
				magnifier	= rs.getInt("magnifier");
				if(!rs.getBoolean("isUse"))
					continue;
				
				maps 		= GameUtils.parseToIntArray(s, ",");
				if(maps == null || maps.size() <= 0)
					continue;
				
				for(Integer i : maps){
					amp = new ExpAmplifier();
					amp.setId(id++);
					amp.setMapId(i);
					amp.setMessageId(msgid);
					amp.setMagnifier(magnifier);
					_amps.put(i, amp);
				}
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load tb_mjexpampsystem definitions", e); }
	}
	
	public void set(L1PcInstance pc){
		if(!pc.getMap().isNormalZone(pc.getX(), pc.getY())){
			pc.setExpAmplifier(null);
			return;
		}
		
		ExpAmplifier amp = _amps.get(pc.getMap().getBaseMapId());
		if(amp == null){
			pc.setExpAmplifier(null);
			return;
		}
		
		if(amp.isIn(pc)){
			pc.setExpAmplifier(amp);
			return;
		}
		
		pc.setExpAmplifier(null);
	}
	
	public void clear(){
		if(_amps != null){
			_amps.clear();
			_amps = null;
		}
	}
}
