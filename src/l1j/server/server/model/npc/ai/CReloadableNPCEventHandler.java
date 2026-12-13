// NPC 행동 설정을 다시 불러올 때 이벤트 처리기 목록을 한 번에 교체한다.
package l1j.server.server.model.npc.ai;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CSummon;

final class CReloadableNPCEventHandler {
    private volatile CNPCAIManager m_pRealHandler;

    CReloadableNPCEventHandler(CNPCAIManager initial) {
        m_pRealHandler = initial;
    }

    CNPCAIManager InterlockedGetEventHandler() {
        return m_pRealHandler;
    }

    void InterlockedSetEventHandler(CNPCAIManager handler) {
        m_pRealHandler = handler;
    }

    boolean InterlockedHandleEvent(CNPC npc, CNpcSpecialAction.Event event) {
        final var template = npc.getNpcTemplate();
        if (template == null) return false;
        final CNpcSpecialAction handler = InterlockedGetEventHandler().FindClass(template.get_npcId());
        return handler != null && !(npc instanceof CSummon) && !(npc instanceof CPet)
                && npc.getNpcTemplate() == template && handler.HandleEvent(npc, event);
    }
}
