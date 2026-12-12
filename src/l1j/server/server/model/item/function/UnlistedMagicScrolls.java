package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.item.cooking.CCooking;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.templates.CEtcItem;
import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;
import static l1j.server.server.model.item.function.WarriorSkillBookItems.전사스킬;
import static l1j.server.server.model.item.function.SpellBookItems.SpellBook1;
import static l1j.server.server.model.item.function.SpellBookItems.SpellBook3;
import static l1j.server.server.model.item.function.SpellBookItems.SpellBook4;
import static l1j.server.server.model.item.function.SpellBookItems.SpellBook5;
import static l1j.server.server.model.item.function.SpellBookItems.SpellBook6;
import static l1j.server.server.model.item.function.SpellBookItems.useElfSpellBook;
import static l1j.server.server.model.item.function.SpellBookItems.useSpellBook;
import static l1j.server.server.model.item.function.FurniturePlacementItems.useFurnitureItem;

/** Default-path item domain, extracted without changing action branch bodies. */
final class UnlistedMagicScrolls {
    private UnlistedMagicScrolls() {}

    static ItemActionResult castSkillScroll(ItemActionContext use) {
        User pc = use.player();
        CUserSocket client = use.client();
        CItem item = use.item();
        int itemId = use.itemId();
        int itemObjectId = use.itemObjectId();
        int skillId = use.skillId();
        int spellTargetId = use.spellTargetId();
        int spellTargetX = use.spellX();
        int spellTargetY = use.spellY();


            int skillid = itemId - 40858;

            if(pc.isSkillDelay()) {
                SC_ServerMessage.send(pc, 281);
                pc.teleportunLock(skillId);
                return ItemActionResult.STOP;
            }

            int useType = item.getItem().getUseType();
            if (useType == 30 || useType == 0) {
                spellTargetId = pc.getId();
            } else {
                if (spellTargetId == pc.getId() || spellTargetId <= 0) {
                    SC_ServerMessage.send(pc, 281);
                    return ItemActionResult.STOP;
                }
            }
            final int spellTarget = spellTargetId;
            final int spellX = spellTargetX;
            final int spellY = spellTargetY;
            UseDurableConsume(pc, item, () -> {
                try {
                    cancelAbsoluteBarrier(pc);
                    CSkillUse.cast(pc, skillid, spellTarget, spellX, spellY, null, 0, CSkillUse.TYPE_SPELLSC);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });

                return ItemActionResult.STOP;
    }
}
