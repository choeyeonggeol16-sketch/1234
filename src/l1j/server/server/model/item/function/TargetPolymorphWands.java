// 변신 지팡이의 소모를 저장하고 지정한 대상에게 효과를 적용한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;
import static l1j.server.server.model.item.function.TransformationItems.polyAction;

import java.util.logging.Level;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class TargetPolymorphWands {
    private TargetPolymorphWands() {}

    static ItemActionResult handleResurrectionScroll(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        String text = use.text();
        int spellTargetId = use.spellTargetId();
        if (pc.getMapId() == 552 || pc.getMapId() == 555 || pc.getMapId() == 557 || pc.getMapId() == 558
                || pc.getMapId() == 779) {

            SC_ServerMessage.send(pc, 563);
        } else {
            SC_AttackStatus.sendAndBroadcast(pc, 0, ActionCodes.ACTION_Wand, false);
            int chargeCount = item.getChargeCount();
            int spriteId = pc.getCurrentSpriteId();
            if (chargeCount <= 0 && itemId != 40410 || spriteId == 6034 || spriteId == 6035) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            CWorldObject target = CWorld.getInstance().findObject(spellTargetId);
            if (spellTargetId == pc.getId() || (target != null && target instanceof CCreature)) {
                CCreature cha = spellTargetId == pc.getId() ? pc : (CCreature) target;
                if (itemId == 40008 || itemId == 140008) {
                    final int oldCharge = item.getChargeCount();
                    if (oldCharge <= 0) {
                        SC_ServerMessage.send(pc, 79);
                        return ItemActionResult.STOP;
                    }
                    try {
                        if (item.getRecordingColumns() != 0)
                            pc.getInventory().saveItem(item, CUserInventory.COL_SAVE_ALL);
                        try (CInventoryTransaction tx =
                                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                                CacheD.accountOrderKey("item-use:", pc.getId()))) {
                            if (oldCharge == 1) {
                                if (!tx.debit(item, item.getCount())) return ItemActionResult.STOP;
                            } else {
                                tx.changeChargeCount(item, oldCharge - 1);
                            }
                            tx.onFailure(() -> SC_SystemMessage.send(pc,
                                    "변신 지팡이 소모를 저장하지 못했습니다."));
                            CDB.RequestUseItem(pc, tx, () -> {
                                try {
                                    polyAction(pc, cha, itemId, text);
                                    cancelAbsoluteBarrier(pc);
                                } finally {
                                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                                }
                            });
                        }
                    } catch (RuntimeException ex) {
                        CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                "Polymorph wand receipt prepare failed: " + pc.getId(), ex);
                        SC_SystemMessage.send(pc, "변신 지팡이를 사용하지 못했습니다.");
                    }
                } else {
                    UseDurableConsume(pc, item, () -> {
                        try {
                            polyAction(pc, cha, itemId, text);
                            cancelAbsoluteBarrier(pc);
                        } finally {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                        }
                    });
                }
            } else {
                SC_ServerMessage.send(pc, 79);
            }
        }
        return ItemActionResult.STOP;
    }}
