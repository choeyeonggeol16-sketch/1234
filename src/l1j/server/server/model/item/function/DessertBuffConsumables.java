// 빙수 등 디저트별 능력치 보너스를 적용하고 알린다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class DessertBuffConsumables {
    private static final Logger LOG =
            Logger.getLogger(DessertBuffConsumables.class.getName());

    private DessertBuffConsumables() {}

    private static void notifyDessert(User pc, int itemId) {
        if (itemId == 31120) {
            try {
                SC_SPMR.send(pc);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dessert SPMR packet failed", failure);
            }
        }
        try {
            SC_OwnCharStatus2.send(pc);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Dessert status packet failed", failure);
        }
        if (itemId == 31119) {
            try {
                SC_OwnCharAttrDef.send(pc);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dessert attribute packet failed", failure);
            }
            try {
                SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dessert ER packet failed", failure);
            }
        } else if (itemId == 31120) {
            try {
                SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dessert MP packet failed", failure);
            }
        }
        final int sound = itemId == 31118 ? 7954 : itemId == 31119 ? 7952 : 7956;
        try {
            SC_SkillSound.send(pc, pc.getId(), sound);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Dessert self sound failed", failure);
        }
        try {
            SC_SkillSound.broadcast(pc, pc.getId(), sound);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Dessert sound broadcast failed", failure);
        }
    }
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 31118: {
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				IceBuffItem.clearIceBuff(pc);
				pc.setSkillEffect(CSkillId.완력빙수, 900000);
				pc.applySkillModifierFromOwner(CSkillId.완력빙수, 0);
				notifyDessert(pc, 31118);
			});
			break;
		}

		case 31119: {
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				IceBuffItem.clearIceBuff(pc);
				pc.setSkillEffect(CSkillId.민첩빙수, 900000);
				pc.applySkillModifierFromOwner(CSkillId.민첩빙수, 0);
				notifyDessert(pc, 31119);

			});
			break;
		}

		case 31120: {
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				IceBuffItem.clearIceBuff(pc);
				pc.setSkillEffect(CSkillId.지식빙수, 900000);
				pc.applySkillModifierFromOwner(CSkillId.지식빙수, (3L << 32) | 1);
				notifyDessert(pc, 31120);
			});
			break;
		}

        }
    }
}
