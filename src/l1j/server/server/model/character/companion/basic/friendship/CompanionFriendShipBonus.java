// 아이템 사용 시 펫의 친밀도 증가량을 조회한다.
package l1j.server.server.model.character.companion.basic.friendship;

import java.sql.SQLException;
import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;

public class CompanionFriendShipBonus {
	private static volatile HashMap<Integer, CompanionFriendShipBonus> m_friend_ship_bonuses;
	public static void do_load(){
		HashMap<Integer, CompanionFriendShipBonus> friend_ship_bonuses = new HashMap<Integer, CompanionFriendShipBonus>();
		try (var rs = CDefinitionScript.open("companion_friend_ship_bonus")) {
			while(rs.next()){
				CompanionFriendShipBonus bInfo = newInstance(rs);
				friend_ship_bonuses.put(bInfo.get_item_id(), bInfo);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load companion_friend_ship_bonus definition", failure);
		}
		m_friend_ship_bonuses = friend_ship_bonuses;
	}

	public static CompanionFriendShipBonus from_item_id(int item_id){
		return m_friend_ship_bonuses.get(item_id);
	}

	private static CompanionFriendShipBonus newInstance(CDefinitionScript.Rows rs) throws SQLException{
		return newInstance()
				.set_item_id(rs.getInt("item_id"))
				.set_friend_ship_guage(rs.getInt("friend_ship_guage"))
				.set_friend_ship_marble(rs.getInt("friend_ship_marble"))
				.set_effect_id(rs.getInt("effect_id"));
	}

	private static CompanionFriendShipBonus newInstance(){
		return new CompanionFriendShipBonus();
	}

	private int m_item_id;
	private int m_friend_ship_guage;
	private int m_friend_ship_marble;
	private int m_effect_id;
	private CompanionFriendShipBonus(){
	}

	public CompanionFriendShipBonus set_item_id(int item_id){
		m_item_id = item_id;
		return this;
	}
	public CompanionFriendShipBonus set_friend_ship_guage(int friend_ship_guage){
		m_friend_ship_guage = friend_ship_guage;
		return this;
	}
	public CompanionFriendShipBonus set_friend_ship_marble(int friend_ship_marble){
		m_friend_ship_marble = friend_ship_marble;
		return this;
	}
	public CompanionFriendShipBonus set_effect_id(int effect_id){
		m_effect_id = effect_id;
		return this;
	}

	public int get_item_id(){
		return m_item_id;
	}
	public int get_friend_ship_guage(){
		return m_friend_ship_guage;
	}
	public int get_friend_ship_marble(){
		return m_friend_ship_marble;
	}
	public int get_effect_id(){
		return m_effect_id;
	}
}
