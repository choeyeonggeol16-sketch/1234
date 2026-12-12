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

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.network.core.sc.packet.SC_HowManyMake;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import l1j.server.server.IdFactory;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CObjectAmount;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.npc.dialog.CNpcHtml;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.utils.IterableElementList;

public class CNpcMakeItemAction extends CNpcXmlAction {
	private static final Logger LOG = Logger.getLogger(CNpcMakeItemAction.class.getName());
	private static final byte[] EMPTY_ARGS = new byte[0];
	private record Material(int itemId, int enchant, long amount) {}
	private final Material[] _materials;
	private final List<CObjectAmount<Integer>> _items = new ArrayList<CObjectAmount<Integer>>();
	private final boolean _isAmountInputable;
	private final CNpcListedAction _actionOnSucceed;
	private final CNpcAction _actionOnFail;
    private final List<CNpcSetQuestAction> _successQuests;
    private final boolean _completesQuest;

	public CNpcMakeItemAction(Element element) {
		super(element);

		_isAmountInputable = CNpcXmlParser.getBoolAttribute(element, "AmountInputable", true);
		Map<Long, Material> materials = new LinkedHashMap<>();
		NodeList list = element.getChildNodes();
		for (Element elem : new IterableElementList(list)) {
			if (elem.getNodeName().equalsIgnoreCase("Material")) {
				int id = Integer.parseInt(elem.getAttribute("ItemId"));
				int amount = Integer.parseInt(elem.getAttribute("Amount"));
				int enchant = CNpcXmlParser.getIntAttribute(elem, "Enchant", 0);
				long key = ((long) id << 32) | Integer.toUnsignedLong(enchant);
				Material previous = materials.get(key);
				long prior = previous == null ? 0L : previous.amount();
				long total = amount <= 0 || prior < 0 ? -1L : prior + amount;
				materials.put(key, new Material(id, enchant, total));
				continue;
			}
			if (elem.getNodeName().equalsIgnoreCase("Item")) {
				int id = Integer.parseInt(elem.getAttribute("ItemId"));
				int amount = Integer.parseInt(elem.getAttribute("Amount"));
				int enchant = CNpcXmlParser.getIntAttribute(elem, "Enchant", 0);
				_items.add(new CObjectAmount<Integer>(id, amount, enchant));
				continue;
			}
		}

		if (_items.isEmpty() || materials.isEmpty()) {
			throw new IllegalArgumentException();
		}
		_materials = materials.values().toArray(Material[]::new);

		Element elem = CNpcXmlParser.getFirstChildElementByTagName(element, "Succeed");
		_actionOnSucceed = elem == null ? null : new CNpcListedAction(elem);
        _successQuests = _actionOnSucceed == null ? List.of() : _actionOnSucceed.successQuestStages();
        _completesQuest = _successQuests != null && _successQuests.stream()
                .anyMatch(quest -> quest.targetStep() == CQuestSystem.QUEST_END);
        if (_successQuests == null)
            LOG.warning("NPC XML reward SetQuest must be unconditional and precede state-changing effects: "
                    + sourceDescription(element));
		elem = CNpcXmlParser.getFirstChildElementByTagName(element, "Fail");
		_actionOnFail = elem == null ? null : new CNpcListedAction(elem);
	}

    /** Prepare exact unequipped material rows and detached reward images. */
    private CNpcHtml submit(User pc, CNPC npc, int amount,
            String name, Consumer<CNpcHtml> completion, Runnable failure) {
        if (amount <= 0 || amount >= 1000 || (!_isAmountInputable && amount != 1)) return null;
        final CUserInventory inv = pc.getInventory();
        final String npcName = npc.getNpcTemplate().get_name();
        final CObjectDB.ItemData templates = CObjectDB.LoadItem();
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, npc.getNpcTemplate().get_npcId())) {
            if (!_successQuests.isEmpty()) {
                if (!supportsSuccessQuests(pc)) return rejectUnsafeQuestReward(pc);
                if (!acceptsRequest(name, pc, npc)) return ABORTED;
                if (!stageSuccessQuests(tx, pc)) {
                    SC_SystemMessage.send(pc, "이미 완료한 퀘스트의 보상은 다시 받을 수 없습니다.");
                    return ABORTED;
                }
            }
            for (Material material : _materials) {
                final int id = material.itemId(), enchant = material.enchant();
                if (material.amount() <= 0 || material.amount() > CInventory.MAX_AMOUNT / amount) return null;
                final long required = material.amount() * amount;
                CItemConstInfo definition = templates.getTemplate(id);
                if (definition == null) return null;
                final long available = inv.GetRecipeMaterialAmount(id, enchant);
                if (available < required) {
                    String materialName = rewardName(definition, enchant, 1);
                    SC_ServerMessage.send(pc, 337, materialName + "(" + (required - available) + ")");
                    return null;
                }
                if (!tx.DebitRecipeMaterial(id, enchant, (int) required)) return null;
            }
            // Preserve the existing conservative preflight; the receipt also
            // validates projected stack quantities, capacity and weight.
            long slots = 0, weight = 0;
            for (CObjectAmount<Integer> row : _items) {
                if (!validExpandedAmount(row.getAmount(), amount)) return null;
                CItemConstInfo definition = templates.getTemplate(row.getObject());
                if (definition == null) return null;
                int count = row.getAmount() * amount;
                slots += definition.isStackable() ? (inv.HaveItemByClassId(row.getObject()) ? 0 : 1) : count;
                weight = Math.addExact(weight, (long) definition.getWeight() * count / 1000);
                if (slots > 1000) return null;
            }
            if (inv.getSize() + slots > 180) { SC_ServerMessage.send(pc, 263); return null; }
            if (pc.getMaxWeight() < Math.addExact((long) inv.GetCarryingWeight(), weight)) {
                SC_ServerMessage.send(pc, 82); return null;
            }
            final String[] rewardNames = new String[_items.size()];
            for (int i = 0; i < _items.size(); i++) {
                CObjectAmount<Integer> row = _items.get(i);
                int count = row.getAmount() * amount;
                CItemConstInfo definition = templates.getTemplate(row.getObject());
                // Enchant BEFORE staging: a stack must never be merged first
                // and then have the enchant of the existing stack overwritten.
                CItem image = new CItem(definition, count);
                image.setId(IdFactory.getInstance().nextId());
                image.setBless(definition.getBless());
                image.setIdentified(true);
                image.setEnchantLevel(row.getEnchant());
                if (tx.grant(image) == null) return null;
                rewardNames[i] = rewardName(definition, row.getEnchant(), count);
            }
            tx.onFailure(failure);
            Runnable effects = () -> {
                for (String rewardName : rewardNames) {
                    SC_ServerMessage.send(pc, 143, npcName, rewardName);
                }
                if (_successQuests.isEmpty()) {
                    completeOutcome(_actionOnSucceed, name, pc, npc, completion);
                } else {
                    CNpcHtml result = _actionOnSucceed.resumeAfterCraftQuests(name, pc, npc, EMPTY_ARGS,
                            _successQuests, html -> completion.accept(html == null ? CNpcHtml.HTML_CLOSE : html));
                    if (result != DEFERRED)
                        completion.accept(result == null ? CNpcHtml.HTML_CLOSE : result);
                }
            };
            if (_successQuests.isEmpty()) tx.commitAfterInventoryRelease(effects);
            else tx.commitAfterInventoryRelease(() -> {
                for (CNpcSetQuestAction quest : _successQuests) quest.publishCraftStep(pc);
            }, effects);
            return DEFERRED;
        } catch (RuntimeException rejected) {
            LOG.log(Level.FINE, "XML NPC craft rejected", rejected);
            return null;
        }
    }

    private boolean stageSuccessQuests(CInventoryTransaction tx, User pc) {
        for (int i = 0; i < _successQuests.size(); i++) {
            final CNpcSetQuestAction quest = _successQuests.get(i);
            int expected = pc.getQuest().get_step(quest.questId());
            if (quest.targetStep() == CQuestSystem.QUEST_END && expected == CQuestSystem.QUEST_END)
                return false;
            for (int previous = i - 1; previous >= 0; previous--) {
                final CNpcSetQuestAction earlier = _successQuests.get(previous);
                if (earlier.questId() == quest.questId()) {
                    expected = earlier.targetStep();
                    break;
                }
            }
            quest.stageInCraft(tx, pc, expected);
        }
        return true;
    }

    private static String rewardName(CItemConstInfo definition, int enchant, int count) {
        String name = definition.getName();
        if (count > 1) name += " (" + count + ")";
        if (enchant != 0) name = (enchant < 0 ? Integer.toString(enchant) : "+" + enchant) + " " + name;
        return name;
    }

    private static boolean validExpandedAmount(int unit, int amount) {
        return unit > 0 && amount > 0 && (long) unit * amount <= CInventory.MAX_AMOUNT;
    }

    /** Bound the quantity prompt and direct packet requests using the same exact
     * enchant/unequipped requirements, including repeated material entries. */
    private int countNumOfMaterials(CUserInventory inv) {
        int count = 999;
        for (Material material : _materials) {
            int id = material.itemId();
            int enchant = material.enchant();
            long required = material.amount();
            if (required <= 0 || required > CInventory.MAX_AMOUNT
                    || CObjectDB.GetItem(id) == null) return 0;
            final long available = inv.GetRecipeMaterialAmount(id, enchant);
            count = (int) Math.min(count, Math.min(available, CInventory.MAX_AMOUNT) / required);
        }
        for (CObjectAmount<Integer> reward : _items) {
            if (reward.getAmount() <= 0 || CObjectDB.GetItem(reward.getObject()) == null) return 0;
            count = Math.min(count, CInventory.MAX_AMOUNT / reward.getAmount());
        }
        return count;
    }

    @Override
    public CNpcHtml execute(String name, User pc, CWorldObject obj, byte[] args) {
        throw new IllegalStateException("XML craft requires continuation entry");
    }

    @Override
    public CNpcHtml executeWithAmount(String name, User pc, CWorldObject obj, int amount) {
        throw new IllegalStateException("XML craft requires continuation entry");
    }

    @Override
    public CNpcHtml executeDeferred(String name, User pc, CWorldObject obj,
            byte[] args, Consumer<CNpcHtml> completion) {
        if (!(obj instanceof CNPC)) return CNpcHtml.HTML_CLOSE;
        if (!supportsSuccessQuests(pc)) return rejectUnsafeQuestReward(pc);
        int available = countNumOfMaterials(pc.getInventory());
        if (available > 1 && _isAmountInputable && !_completesQuest) {
            SC_HowManyMake.send(pc, obj.getId(), available, name);
            return null;
        }
        return executeAmountDeferred(name, pc, obj, 1, completion);
    }

    @Override
    public CNpcHtml executeAmountDeferred(String name, User pc, CWorldObject obj,
            int amount, Consumer<CNpcHtml> completion) {
        if (!(obj instanceof CNPC npc)) return CNpcHtml.HTML_CLOSE;
        if (!supportsSuccessQuests(pc)) return rejectUnsafeQuestReward(pc);
        if (_completesQuest && amount != 1) return ABORTED;
        final CNpcHtml submitted = submit(pc, npc, amount, name, completion,
                () -> completeOutcome(_actionOnFail, name, pc, obj, completion));
        return submitted == null ? outcome(_actionOnFail, name, pc, obj, completion) : submitted;
    }

    private boolean supportsSuccessQuests(User pc) {
        return _successQuests != null && (_successQuests.isEmpty() || (pc.getLevel() >= 1 && pc.getLevel() <= 99));
    }

    private static CNpcHtml outcome(CNpcAction branch, String name, User pc,
            CWorldObject obj, Consumer<CNpcHtml> completion) {
        if (branch == null) return CNpcHtml.HTML_CLOSE;
        CNpcHtml result = branch.executeDeferred(name, pc, obj, EMPTY_ARGS,
                html -> completion.accept(html == null ? CNpcHtml.HTML_CLOSE : html));
        return result == null ? CNpcHtml.HTML_CLOSE : result;
    }

    private static void completeOutcome(CNpcAction branch, String name, User pc,
            CWorldObject obj, Consumer<CNpcHtml> completion) {
        CNpcHtml result = outcome(branch, name, pc, obj, completion);
        if (result != DEFERRED) completion.accept(result);
    }
}
