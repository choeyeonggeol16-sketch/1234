// PC방 전용 버프와 성장 혜택 및 선물 아이템을 처리한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.PcRoomPassTransactions.피씨방코인;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class PcRoomConsumables {
    private PcRoomConsumables() {}

    static ItemActionResult handlePcRoomBuff(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (pc.PC방_버프) {
            SC_SystemMessage.send(pc, "이미 PC방버프가 적용 되어있습니다.");
            return ItemActionResult.STOP;
        } else {
            피씨방코인(pc, itemId, item, 7);
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handlePcRoomGift(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (pc.PC방_버프) {
            SC_SystemMessage.send(pc, "이미 PC방버프가 적용 되어있습니다.");
            return ItemActionResult.STOP;
        } else {
            피씨방코인(pc, itemId, item, 3);
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleGrowthPcRoomBuff(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (pc.PC방_버프) {
            SC_SystemMessage.send(pc, "이미 PC방버프가 적용 되어있습니다.");
            return ItemActionResult.STOP;
        } else {
            피씨방코인(pc, itemId, item, 30);
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSupportBuff(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (pc.getLevel() <= 55) {
            SC_SystemMessage.send(pc, "레벨 56 이상만 사용가능 합니다.");
            return ItemActionResult.STOP;
        }
        if (pc.PC방_버프) {
            SC_SystemMessage.send(pc, "이미 PC방버프가 적용 되어있습니다.");
            return ItemActionResult.STOP;
        } else {
            피씨방코인(pc, itemId, item, 1);
        }
        return ItemActionResult.COMPLETE;
    }
}
