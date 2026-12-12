package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.ItemCondition;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.L1EtcItem;

/** Ordered delay, ticket, level and class admission. No effects or new pending gate. */
final class ItemActionAdmission {
    private ItemActionAdmission() {}

    static boolean canUse(L1PcInstance pc, L1ItemInstance item) {
        if(pc.getCurrentHp()<=0) return false;
        final int itemId=item.getItem().getItemId();
        if (item.getItem() instanceof L1EtcItem etc && etc.getType2() == 0 && etc.get_delayid() > 0
                && pc.getSharedReuseDelaysOfItems().GetReuseRemainTime(etc.get_delayid()) > 0) {
            return false;
        }

        if (itemId >= 8000000 && itemId <= 9000000) {
            return false;
        }

        if (item.getItem().getType2() == 0) {
            int delayEffect = ((L1EtcItem) item.getItem()).get_delayEffect();
            if (delayEffect > 0) {

                final ItemTime lastUsed = item.GetLastUsedValue();
                if (lastUsed != null) {
                    final long now = System.currentTimeMillis();
                    final long remainingSeconds = delayEffect - (now - lastUsed.epochMillis()) / 1000;
                    if (remainingSeconds >= 0) {
                        SC_SystemMessage.send(pc, (remainingSeconds / 60) + "분 "
                                + (remainingSeconds % 60) + "초 후에 사용할 수 있습니다. ");
                        return false;
                    }
                }
            }
        }
        return true;
    }

    static boolean canUseEtc(L1PcInstance pc, L1ItemInstance item) {
        final L1EtcItem template = (L1EtcItem) item.getItem();
        final int minimum = template.getMinLevel();
        final int maximum = template.getMaxLevel();
        final int rejection = ItemCondition.levelRejection(pc.getLevel(), minimum, maximum);
        if (rejection != ItemCondition.LEVEL_ALLOWED && !pc.isGm()) {
            SC_SystemMessage.send(pc, rejection == ItemCondition.LEVEL_TOO_LOW
                    ? minimum + "레벨 이상이 되면 사용할 수 있는 아이템입니다."
                    : maximum + "레벨 이하일 때만 사용할 수 있는 아이템입니다.");
            SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
            return false;
        }
        if (!ItemCondition.canUseEtcByClass(pc, template.getItemId())) {
            SC_ServerMessage.send(pc, 264);
            return false;
        }
        return true;
    }
}
