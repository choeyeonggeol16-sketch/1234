// NPC가 회복 물약이나 가속 물약을 사용할 수 있는지 판단하고 적용한다.
package l1j.server.server.model.npc.ai;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;

public final class CNpcItemUse {

    private CNpcItemUse() {}

    private static boolean IsSilenced(CNPC npc) {
        return npc.hasSkillEffect(CSkillId.DECAY_POTION);
    }

    private static void HealPotion(CNPC npc, int healHp, int effectId) {
        int heal = healHp;
        if (npc.hasSkillEffect(CSkillId.POLLUTE_WATER)) {
            heal /= 2;
        }
        SC_SkillSound.broadcast(npc, npc.getId(), effectId);
        npc.applyNpcHpDelta(heal);
    }

    public static void HastePotion(CNPC npc, int time) {
        SC_SkillHaste.broadcast(npc, npc.getId(), 1, time);
        SC_SkillSound.broadcast(npc, npc.getId(), 191);
        npc.setMoveSpeed(1);
        npc.setSkillEffect(CSkillId.STATUS_HASTE, time * 1000);
    }

    public static boolean UseItem(CNPC npc, int type, int chance) {
        if (npc == null || IsSilenced(npc)) {
            return false;
        }
        if (chance <= 0) {
            return false;
        }
        if (chance < 100 && GameRandom.nextInt(100) >= chance) {
            return false;
        }
        if (type == USEITEM_HEAL) {
            return UseHealPotion(npc);
        }
        if (type == USEITEM_HASTE) {
            return UseHastePotion(npc);
        }
        return false;
    }

    private static boolean UseHealPotion(CNPC npc) {
        final CInventory inventory = npc.getInventoryIfPresent();
        if (inventory == null) return false;
        if (inventory.DeleteItemInInventory(CItemId.POTION_OF_GREATER_HEALING, 1)) {
            HealPotion(npc, 75, 197);
            return true;
        }
        if (inventory.DeleteItemInInventory(CItemId.POTION_OF_EXTRA_HEALING, 1)) {
            HealPotion(npc, 45, 194);
            return true;
        }
        if (inventory.DeleteItemInInventory(CItemId.POTION_OF_HEALING, 1)) {
            HealPotion(npc, 15, 189);
            return true;
        }
        return false;
    }

    private static boolean UseHastePotion(CNPC npc) {
        if (npc.hasSkillEffect(1001)) {
            return false;
        }
        final CInventory inventory = npc.getInventoryIfPresent();
        if (inventory == null) return false;
        if (inventory.DeleteItemInInventory(CItemId.B_POTION_OF_GREATER_HASTE_SELF, 1)
                || inventory.DeleteItemInInventory(CItemId.POTION_OF_GREATER_HASTE_SELF1, 1)) {
            HastePotion(npc, 2100);
            return true;
        }
        if (inventory.DeleteItemInInventory(CItemId.POTION_OF_GREATER_HASTE_SELF, 1)) {
            HastePotion(npc, 1800);
            return true;
        }
        if (inventory.DeleteItemInInventory(CItemId.B_POTION_OF_HASTE_SELF, 1)) {
            HastePotion(npc, 350);
            return true;
        }
        if (inventory.DeleteItemInInventory(CItemId.POTION_OF_HASTE_SELF, 1)
                || inventory.DeleteItemInInventory(7006, 1)) {
            HastePotion(npc, 300);
            return true;
        }
        return false;
    }
    public static final int USEITEM_HEAL = 0;
    public static final int USEITEM_HASTE = 1;

    public static void OnGetItem(final CNPC npc, final int itemId) {
        if (itemId == CItemId.POTION_OF_GREATER_HEALING
                || itemId == CItemId.POTION_OF_EXTRA_HEALING
                || itemId == CItemId.POTION_OF_HEALING
                || itemId == 4100021) {
            if (npc.getCurrentHp() != npc.getMaxHp()) {
                npc.useItem(USEITEM_HEAL, 100);
            }
        } else if (IsHastePotion(itemId)) {
            npc.useItem(USEITEM_HASTE, 100);
        }
    }
    public static boolean IsHastePotion(final int itemId) {
        return itemId == CItemId.B_POTION_OF_GREATER_HASTE_SELF
                || itemId == CItemId.POTION_OF_GREATER_HASTE_SELF
                || itemId == CItemId.POTION_OF_GREATER_HASTE_SELF1
                || itemId == CItemId.B_POTION_OF_HASTE_SELF
                || itemId == CItemId.POTION_OF_HASTE_SELF
                || itemId == 7006;
    }
}
