/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model.npc.action;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.w3c.dom.Element;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.npc.dialog.CNpcHtml;

public class CNpcListedAction extends CNpcXmlAction {
	private static final Logger LOG = Logger.getLogger(CNpcListedAction.class.getName());
	private final List<CNpcAction> _actions;
    private final boolean containsQuest;
    private final boolean containsCraft;
    private final boolean hasSplitCraftQuest;

	public CNpcListedAction(Element element) {
		super(element);
		_actions = CNpcXmlParser.listActions(element);
        boolean quest = false;
        boolean craft = false;
        boolean localSplit = false;
        for (CNpcAction action : _actions) {
            final CNpcListedAction nested = action instanceof CNpcListedAction list ? list : null;
            final boolean actionHasQuest = action instanceof CNpcSetQuestAction
                    || (nested != null && nested.containsQuest);
            localSplit |= craft && actionHasQuest;
            quest |= actionHasQuest;
            craft |= action instanceof CNpcMakeItemAction || (nested != null && nested.containsCraft);
        }
        containsQuest = quest;
        containsCraft = craft;
        // A nested list rejects its own split sequence when reached. Its
        // presence alone must not disable other independently selected actions.
        hasSplitCraftQuest = localSplit;
        if (localSplit) LOG.warning("NPC XML quest reward needs SetQuest in the MakeItem Succeed branch: "
                + sourceDescription(element));
	}

    @Override
    public CNpcHtml execute(String name, User pc, CWorldObject obj, byte[] args) {
        throw new IllegalStateException("XML list requires continuation entry");
    }

    @Override
    public CNpcHtml executeWithAmount(String name, User pc, CWorldObject obj, int amount) {
        throw new IllegalStateException("XML list requires continuation entry");
    }

    @Override
    public CNpcHtml executeDeferred(String name, User pc, CWorldObject obj,
            byte[] args, Consumer<CNpcHtml> completion) {
        return run(name, pc, obj, args, 0, 0, null, List.of(), completion);
    }

    @Override
    public CNpcHtml executeAmountDeferred(String name, User pc, CWorldObject obj,
            int amount, Consumer<CNpcHtml> completion) {
        return run(name, pc, obj, null, amount, 0, null, List.of(), completion);
    }

    private enum QuestStageOrder { OPEN, CLOSED, UNSUPPORTED }

    /** A passive HTML node and unconditional nesting preserve the quest order. */
    final List<CNpcSetQuestAction> successQuestStages() {
        if (!containsQuest) return List.of();
        final ArrayList<CNpcSetQuestAction> quests = new ArrayList<>();
        if (collectQuestStages(quests, QuestStageOrder.OPEN) == QuestStageOrder.UNSUPPORTED) return null;
        return List.copyOf(quests);
    }

    private QuestStageOrder collectQuestStages(List<CNpcSetQuestAction> quests, QuestStageOrder order) {
        for (CNpcAction action : _actions) {
            if (action instanceof CNpcSetQuestAction quest) {
                if (order != QuestStageOrder.OPEN || !quest.hasDefaultConditions())
                    return QuestStageOrder.UNSUPPORTED;
                quests.add(quest);
            } else if (action instanceof CNpcListedAction nested) {
                if (nested.hasDefaultConditions()) {
                    order = nested.collectQuestStages(quests, order);
                    if (order == QuestStageOrder.UNSUPPORTED) return order;
                } else {
                    if (nested.containsQuest) return QuestStageOrder.UNSUPPORTED;
                    order = QuestStageOrder.CLOSED;
                }
            } else if (!(action instanceof CNpcShowHtmlAction html) || !html.hasDefaultConditions()) {
                order = QuestStageOrder.CLOSED;
            }
        }
        return order;
    }

    final CNpcHtml resumeAfterCraftQuests(String name, User pc, CWorldObject obj,
            byte[] args, List<CNpcSetQuestAction> stagedQuests, Consumer<CNpcHtml> completion) {
        return run(name, pc, obj, args, 0, 0, null, stagedQuests, completion);
    }

    /** Keep original order, acceptance checks and last non-null HTML. Only
     * suspend at a receipt; no new worker, queue or blocking wait. */
    private CNpcHtml run(String name, User pc, CWorldObject obj, byte[] args,
            int amount, int start, CNpcHtml result, List<CNpcSetQuestAction> stagedQuests,
            Consumer<CNpcHtml> completion) {
        if (hasSplitCraftQuest) return rejectUnsafeQuestReward(pc);
        for (int i = start; i < _actions.size(); i++) {
            CNpcAction action = _actions.get(i);
            if (action instanceof CNpcSetQuestAction && stagedQuests.contains(action)) continue;
            if (!action.acceptsRequest(name, pc, obj)) continue;
            CNpcHtml r;
            if (action instanceof CNpcMakeItemAction || action instanceof CNpcListedAction
                    || action instanceof CNpcSetQuestAction) {
                final int next = i + 1;
                final CNpcHtml previous = result;
                Consumer<CNpcHtml> resume = html -> {
                    if (html == ABORTED) {
                        completion.accept(ABORTED);
                        return;
                    }
                    CNpcHtml tail = run(name, pc, obj, args, amount, next,
                            html == null ? previous : html, stagedQuests, completion);
                    if (tail != DEFERRED) completion.accept(tail);
                };
                if (action instanceof CNpcListedAction nested && !stagedQuests.isEmpty()) {
                    r = nested.run(name, pc, obj, args, amount, 0, null, stagedQuests, resume);
                } else {
                    r = amount == 0 ? action.executeDeferred(name, pc, obj, args, resume)
                            : action.executeAmountDeferred(name, pc, obj, amount, resume);
                }
            } else {
                r = amount == 0 ? action.execute(name, pc, obj, args)
                        : action.executeWithAmount(name, pc, obj, amount);
            }
            if (r == DEFERRED || r == ABORTED) return r;
            if (r != null) result = r;
        }
        return result;
    }
}
