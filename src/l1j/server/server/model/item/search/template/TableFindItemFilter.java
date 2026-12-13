// 아이템 기본 정보 목록에 적용할 검색 조건을 정의한다.
package l1j.server.server.model.item.search.template;

import l1j.server.server.templates.CItemConstInfo;

public interface TableFindItemFilter {
	public boolean isFilter(CItemConstInfo item);
}
