// 파티 모집 목록의 검색 조건을 해석해 일치하는 글을 가려낸다.
package l1j.server.server.model;

record CPartyRoomListFilter(int level, int page, String keyword) {
    static final int MAX_LIST_COUNT = 15;

    static CPartyRoomListFilter parse(String text, int viewerLevel) {
        int level = viewerLevel;
        if (text.equals("전체") || text.startsWith("전체 ")) {
            level = 0;
            text = text.substring(2).strip();
        }
        int page = 1;
        final int space = text.indexOf(' ');
        final String first = space < 0 ? text : text.substring(0, space);
        if (!first.isEmpty() && first.matches("[+-]?[0-9]+")) {
            try {
                page = Integer.parseInt(first);
            } catch (NumberFormatException invalid) {
                return null;
            }
            if (page <= 0) return null;
            text = space < 0 ? "" : text.substring(space + 1).strip();
        }
        if (!text.isEmpty() && !CPartyRoomRegistry.validText(text)) return null;
        return new CPartyRoomListFilter(level, page, text);
    }

    boolean IsFilteredCondition(CPartyRoomInfo room, String masterName) {
        return (level == 0 || room.IsBetweenLevelLimit(level))
                && (keyword.isEmpty() || contains(room.title()) || contains(masterName));
    }

    private boolean contains(String value) {
        for (int i = 0, end = value.length() - keyword.length(); i <= end; i++) {
            if (value.regionMatches(true, i, keyword, 0, keyword.length())) return true;
        }
        return false;
    }

    boolean IsInPage(int index) {
        return index / MAX_LIST_COUNT == page - 1;
    }
}
