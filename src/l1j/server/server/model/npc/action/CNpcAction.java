// NPC가 요청을 받아들일 조건과 동작 실행 방식을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.action;

import java.util.function.Consumer;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.npc.dialog.CNpcHtml;

public interface CNpcAction {

	public boolean acceptsRequest(String actionName, User pc, CWorldObject obj);

	public CNpcHtml execute(String actionName, User pc, CWorldObject obj, byte args[]);

	public CNpcHtml executeWithAmount(String actionName, User pc, CWorldObject obj, int amount);

    CNpcHtml DEFERRED = new CNpcHtml("");
    CNpcHtml ABORTED = new CNpcHtml("");

    default CNpcHtml executeDeferred(String name, User pc, CWorldObject obj,
            byte[] args, Consumer<CNpcHtml> completion) {
        return execute(name, pc, obj, args);
    }

    default CNpcHtml executeAmountDeferred(String name, User pc, CWorldObject obj,
            int amount, Consumer<CNpcHtml> completion) {
        return executeWithAmount(name, pc, obj, amount);
    }

    default void dispatch(String name, User pc, CWorldObject obj, byte[] args, int amount) {
        final int objectId = obj.getId();
        final var client = pc.getNetConnection();
        final int dialogueVersion = client == null ? 0 : client.npcDialogueVersion();
        final long dialogueTarget = client == null ? 0 : CWorld.getInstance().smartIdOf(obj);
        Consumer<CNpcHtml> sendDeferred = html -> {
            if (html != null && html != DEFERRED
                    && client != null && client.canReplyToNpcDialogue(pc, dialogueTarget, dialogueVersion))
                SC_NPCTalkReturn.send(pc, objectId, html == ABORTED ? CNpcHtml.HTML_CLOSE : html);
        };
        CNpcHtml result = amount == 0 ? executeDeferred(name, pc, obj, args, sendDeferred)
                : executeAmountDeferred(name, pc, obj, amount, sendDeferred);
        if (result != null && result != DEFERRED)
            SC_NPCTalkReturn.send(pc, objectId, result == ABORTED ? CNpcHtml.HTML_CLOSE : result);
    }
}
