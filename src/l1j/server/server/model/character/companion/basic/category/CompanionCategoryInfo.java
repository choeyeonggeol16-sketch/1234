// 펫 종류별 분류 정보를 불러와 제공한다.
package l1j.server.server.model.character.companion.basic.category;

import java.sql.SQLException;
import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;

public class CompanionCategoryInfo {
	private static volatile HashMap<String, CompanionCategoryInfo> m_categories;
	public static HashMap<String, CompanionCategoryInfo> readDefinitions(){
		final HashMap<String, CompanionCategoryInfo> categories = new HashMap<String, CompanionCategoryInfo>();
		try (var rs = CDefinitionScript.open("companion_category")) {
			while(rs.next()){
				CompanionCategoryInfo cInfo = CompanionCategoryInfo.newInstance(rs);
				categories.put(cInfo.get_category_name(), cInfo);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load companion_category definition", failure);
		}

		return categories;
	}

    public static void installDefinitions(HashMap<String, CompanionCategoryInfo> definitions) { m_categories = definitions; }
    public static void do_load() { installDefinitions(readDefinitions()); }

	public static CompanionCategoryInfo get_category_info(String category_name){
		return m_categories.get(category_name);
	}

	private static CompanionCategoryInfo newInstance(CDefinitionScript.Rows rs) throws SQLException{
		return newInstance()
				.set_category_name(rs.getString("category_name"))
				.set_category_value(rs.getInt("category_value"));
	}

	private static CompanionCategoryInfo newInstance(){
		return new CompanionCategoryInfo();
	}

	private String m_category_name;
	private int m_category_value;
	private CompanionCategoryInfo(){}

	public CompanionCategoryInfo set_category_name(String category_name){
		m_category_name = category_name;
		return this;
	}
	public String get_category_name(){
		return m_category_name;
	}
	public CompanionCategoryInfo set_category_value(int category_value){
		m_category_value = category_value;
		return this;
	}
	public int get_category_value(){
		return m_category_value;
	}
}
