// 게시판을 선택한 플레이어의 게시판 열기 요청을 처리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.model.world.community.CCommunity;
import l1j.server.server.templates.CNPCClassConst;

public class CBoard extends CNPC {
    private static final long serialVersionUID = 1L;

    public CBoard(CNPCClassConst template) {
        super(template);
    }

    @Override
    public void onAction(User player) {
        CCommunity.RequestBBSOpen(player, this);
    }
}
