package l1j.server.server.model.npc.ai;

import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CSummon;

/**
 * The whole set of class bindings changes together. A single volatile read pins
 * the definition for one callback, even when the GM reloads halfway through it.
 * No script code runs under the loader lock.
 */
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
        // Tamed creatures can reuse a monster template. They retain their
        // companion/summon controller, as in the deferred constructor path.
        return handler != null && !(npc instanceof CSummon) && !(npc instanceof CCompanion)
                && npc.getNpcTemplate() == template && handler.HandleEvent(npc, event);
    }
}
