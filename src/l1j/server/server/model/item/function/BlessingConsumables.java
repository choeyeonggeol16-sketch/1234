// 성수와 축복 보석 등 소모품별 효과를 처리한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_MITHRIL_POWDER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER_OF_EVA;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class BlessingConsumables {
    private static final Logger LOG =
            Logger.getLogger(BlessingConsumables.class.getName());

    private BlessingConsumables() {}

    private static void notifyHolyWater(User pc) {
        try {
            SC_SkillSound.send(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Holy water self sound failed", failure);
        }
        try {
            SC_SkillSound.broadcast(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Holy water broadcast sound failed", failure);
        }
        try {
            SC_ServerMessage.send(pc, 1141);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Holy water notice failed", failure);
        }
    }

    static ItemActionResult handleAinGem(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (AinBlessingGemConsumables.useGemCase(pc, item, itemId)) return ItemActionResult.STOP;
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleMaanOrRaid(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        final SpecialConsumableRouter.Result result =
        SpecialConsumableRouter.use(pc, item);

        if (result == SpecialConsumableRouter.Result.RETURN) {
            return ItemActionResult.STOP;
        }

        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleMembershipBuff(ItemActionContext use) {
        User pc = use.player();
        int itemId = use.itemId();
        if (pc.getInventory().DeleteItemInInventory(itemId, 1)) {
            if (pc.getClan() != null)
                pc.getClan().addBlessCount(10000000);
            SC_SystemMessage.send(pc, "축복의 기운 1000 추가되었습니다.");
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleHolyWater(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (pc.getZoneType() == 1) {
            SC_ServerMessage.send(pc, 79);
            return ItemActionResult.STOP;
        }
        UseDurableConsume(pc, item, () -> {
            try {
                DamagePoison.doInfection(pc, pc, 3000, 5, false, 30000);
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
        return ItemActionResult.STOP;
    }

    static ItemActionResult handleHolyWaterOfEva(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (pc.hasSkillEffect(STATUS_HOLY_WATER_OF_EVA)) {
            SC_ServerMessage.send(pc, 79);
            return ItemActionResult.STOP;
        }
        UseDurableConsume(pc, item, () -> {
            try {
                if (pc.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) {
                    pc.removeSkillEffect(STATUS_HOLY_MITHRIL_POWDER);
                }
                pc.setSkillEffect(STATUS_HOLY_WATER, 900 * 1000);
                notifyHolyWater(pc);
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
        return ItemActionResult.STOP;
    }
}
