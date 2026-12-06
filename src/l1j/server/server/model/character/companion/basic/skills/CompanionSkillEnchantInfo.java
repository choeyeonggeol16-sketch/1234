package l1j.server.server.model.character.companion.basic.skills;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;

import l1j.server.DatabaseFactory;
import l1j.server.server.utils.IntRange;

public class CompanionSkillEnchantInfo {
	private static HashMap<Integer, CompanionSkillEnchantInfo[]> m_enchant_info;
	public static void do_load(){
		final HashMap<Integer, CompanionSkillEnchantInfo[]> enchant_info = new HashMap<Integer, CompanionSkillEnchantInfo[]>();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from companion_skills_enchant");
				var rs = statement.executeQuery()) {
			while(rs.next()){
				CompanionSkillEnchantInfo eInfo = newInstance(rs);
				CompanionSkillEnchantInfo[] array = enchant_info.get(eInfo.get_tier());
				if(array == null){
					array = new CompanionSkillEnchantInfo[10];
					enchant_info.put(eInfo.get_tier(), array);
				}
				array[eInfo.get_enchant() - 1] = eInfo;
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(CompanionSkillEnchantInfo.class, "do_load", failure);
		}
		m_enchant_info = enchant_info;
	}
	
	public static CompanionSkillEnchantInfo get_enchant_info(int tier, int enchant){
		if(!IntRange.includes(enchant, 1, 10))
			return null;
		
		CompanionSkillEnchantInfo[] array = m_enchant_info.get(tier);
		return array == null ? null : array[enchant - 1];
	}
	
	
	private static CompanionSkillEnchantInfo newInstance(ResultSet rs) throws SQLException{
		return newInstance()
				.set_tier(rs.getInt("tier"))
				.set_enchant(rs.getInt("enchant"))
				.set_enchant_cost_item_id(rs.getInt("enchant_cost_item_id"))
				.set_enchant_cost_friend_ship(rs.getInt("enchant_cost_friend_ship"))
				.set_probability(rs.getInt("probability"));
	}
	
	private static CompanionSkillEnchantInfo newInstance(){
		return new CompanionSkillEnchantInfo();
	}
	
	private int m_tier;
	private int m_enchant;
	private int m_enchant_cost_item_id;
	private int m_enchant_cost_friend_ship;
	private int m_probability;
	
	private CompanionSkillEnchantInfo(){}
	
	public CompanionSkillEnchantInfo set_tier(int tier){
		m_tier = tier;
		return this;
	}
	public CompanionSkillEnchantInfo set_enchant(int enchant){
		m_enchant = enchant;
		return this;
	}
	public CompanionSkillEnchantInfo set_enchant_cost_item_id(int enchant_cost_item_id){
		m_enchant_cost_item_id = enchant_cost_item_id;
		return this;
	}
	public CompanionSkillEnchantInfo set_enchant_cost_friend_ship(int enchant_cost_friend_ship){
		m_enchant_cost_friend_ship = enchant_cost_friend_ship;
		return this;
	}
	public CompanionSkillEnchantInfo set_probability(int probability){
		m_probability = probability;
		return this;
	}
	
	public int get_tier(){
		return m_tier;
	}
	public int get_enchant(){
		return m_enchant;
	}
	public int get_enchant_cost_item_id(){
		return m_enchant_cost_item_id;
	}
	public int get_enchant_cost_friend_ship(){
		return m_enchant_cost_friend_ship;
	}
	public int get_probability(){
		return m_probability;
	}
	
	
}
