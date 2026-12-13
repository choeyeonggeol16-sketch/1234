// 봉인된 캐릭터의 소지품과 강화 단계를 표시한다.
package l1j.server.server.model.item.collection;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.templates.CItemConstInfo;

public class CollectionItem {
	public int 		id;
	public int 		bless;
	public int 		count;
	public int 		iden;
	public int		enchant;
	public int		attr;
	public CItemConstInfo	item;

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder(128);
		if(item.getType2() == 1 || item.getType2() == 2)
			sb.append(getEnchantString());
		sb.append(item.getNameId());
		if(count > 1)
			sb.append(" (").append(count).append("");
		return sb.toString();
	}

	private String getEnchantString(){
		StringBuilder sb = new StringBuilder(64);
		if(item.getType2() == 1){
			sb.append(CItem.get_attribute_enchant_description(attr));
		}

		if(enchant >= 0)
			sb.append("+").append(enchant);
		else
			sb.append(String.valueOf(enchant));
		sb.append(" ");

		return sb.toString();
	}
}
