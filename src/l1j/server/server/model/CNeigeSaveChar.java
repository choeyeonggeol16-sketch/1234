package l1j.server.server.model;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.collection.CollectionObject;
import l1j.server.server.model.item.collection.loader.CollectionSystemLoader;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;


//캐릭터 저장 구슬 조회 neige
public class CNeigeSaveChar {
	private static final String start = ".구슬조회 이름\n";
	public static final String invalid = "캐릭터 정보를 찾을 수 없습니다.";

	public static void commands(User pc, String param) {
		try {
			// This lookup uses the entire parameter, including any internal spaces.
			if (param.split(" ").length == 0) throw new IllegalArgumentException("Missing name");
			pc.setFindchar(param);
			if (pc.isDead()) return;
			CollectionObject obj = CollectionSystemLoader.getInstance().get(param);
			if (obj == null) {
				SC_SystemMessage.send(pc, invalid);
				pc.setFindchar(null);
				return;
			}
			SC_NPCTalkReturn.send(pc, pc.getId(), "nesavechar", new String[]{param});
		} catch (Exception e) {
			SC_SystemMessage.send(pc, start);
		}
	}

	public static void CharInfo(User pc, String Name){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(Name);
		
		if(obj == null){
			SC_SystemMessage.send(pc, invalid);
			pc.setFindchar(null);
			return;
		}
		l1j.server.server.model.network.core.sc.packet.SC_ShowCharInfo.send(pc, obj);
			
	}
	public static void CharInventory(User pc, String Name){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(Name);
		if(obj == null){
			SC_SystemMessage.send(pc, invalid);
			pc.setFindchar(null);
			return;
		}
		if(obj.invPck != null)
		     l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, obj.invPck);
		pc.setFindcharno(1);
	}
	public static void CharSkill(User pc, String Name){
		CollectionObject obj = CollectionSystemLoader.getInstance().get(Name);
		if(obj == null){
			SC_SystemMessage.send(pc, invalid);
			pc.setFindchar(null);
			return;
		}
		if(obj.spPck != null)
		     l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, obj.spPck);
		pc.setFindcharno(1);
	}
}
