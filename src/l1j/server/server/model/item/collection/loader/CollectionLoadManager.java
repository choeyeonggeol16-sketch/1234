package l1j.server.server.model.item.collection.loader;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.collection.CollectionObject;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
public class CollectionLoadManager {
	public static final int CTSYSTEM_STORE_ID = 3000468;	
	public static final int CTSYSTEM_LOAD_ID = 3000469;
	
	private static CollectionLoadManager _instance;
	public static CollectionLoadManager getInstance(){
		if(_instance == null)
			_instance = new CollectionLoadManager();
		return _instance;
	}
	
	private static final String _basicMenus = 
			".구슬\n" +
			"[1. 캐릭터정보] [2. 인벤토리] [3. 스킬]\n" + 
			"[캐릭터 이름]";
	public static void commands(User pc, String param) {
		try {
			// Preserve empty fields between consecutive spaces and a missing name as null.
			String[] args = param.split(" ");
			if (args.length == 0) throw new IllegalArgumentException("Missing command");
			String name = args.length > 1 ? args[1] : null;
			switch (Integer.parseInt(args[0])) {
			case 1 -> infoAskCommands(pc, name);
			case 2 -> inventoryAskCommands(pc, name);
			case 3 -> skillsAskCommands(pc, name);
			default -> throw new IllegalArgumentException("Unknown collection command");
			}
		} catch (Exception e) {
			SC_SystemMessage.send(pc, _basicMenus);
		}
	}

	public static final String _invalidCharacter = "캐릭터 정보를 찾을 수 없습니다.";
	public static void infoAskCommands(User pc, String cName){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(cName);
		if(obj == null){
			SC_SystemMessage.send(pc, _invalidCharacter);
			return;
		}
		
		if(obj.infoPck != null)
			obj.infoPck.send(pc.getNetConnection());
	}
	
	public static void inventoryAskCommands(User pc, String cName){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(cName);
		if(obj == null){
			SC_SystemMessage.send(pc, _invalidCharacter);
			return;
		}
		
		if(obj.invPck != null)
			l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, obj.invPck);
	}
	
	public static void skillsAskCommands(User pc, String cName){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(cName);
		if(obj == null){
			SC_SystemMessage.send(pc, _invalidCharacter);
			return;
		}
		
		if(obj.spPck != null)
			l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, obj.spPck);
	}
	
	private CollectionLoadManager(){}
	
	public void load(){
		CollectionSpellLoader.getInstance();
		CollectionSystemLoader.getInstance();
	}
	
	public void  release(){
		CollectionSpellLoader.release();
		CollectionSystemLoader.release();
	}
}
