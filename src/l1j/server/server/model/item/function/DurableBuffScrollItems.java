package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

/** Dedicated durable-item skill effects, keeping debit and effect order unchanged. */
final class DurableBuffScrollItems {
    private DurableBuffScrollItems() {}

    static void use(User pc, CItem item, int itemId) {
        switch (itemId) {
            case 65648 -> UseDurableConsume(pc, item, () -> {
                try {
                    if (pc.hasSkillEffect(CSkillId.God_buff)) pc.removeSkillEffect(CSkillId.God_buff);
                    CSkillUse.cast(pc, CSkillId.God_buff, pc.getId(), pc.getX(), pc.getY(),
                            null, 0, CSkillUse.TYPE_GMBUFF);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            case 40879 -> UseDurableConsume(pc, item, () -> {
                try {
                    if (pc.hasSkillEffect(CSkillId.BLESSED_ARMOR)) pc.removeSkillEffect(CSkillId.BLESSED_ARMOR);
                    CSkillUse.cast(pc, CSkillId.BLESSED_ARMOR, pc.getId(), pc.getX(), pc.getY(),
                            null, 0, CSkillUse.TYPE_GMBUFF);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            case 773355 -> UseDurableConsume(pc, item, () -> {
                try {
                    if (pc.hasSkillEffect(CSkillId.루돌프의버프)) pc.removeSkillEffect(CSkillId.루돌프의버프);
                    pc.setSkillEffect(CSkillId.루돌프의버프, 3600 * 1000);
                    pc.applySkillModifierFromOwner(CSkillId.루돌프의버프, 0);
                    try {
                        SC_InventoryIcon.icoNew(pc, CSkillId.루돌프의버프, 5087, 3600, true);
                    } catch (RuntimeException outputFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                                "Committed Rudolph buff icon failed: " + pc.getId(), outputFailure);
                    }
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            default -> throw new IllegalArgumentException("Unknown buff scroll: " + itemId);
        }
    }

}
