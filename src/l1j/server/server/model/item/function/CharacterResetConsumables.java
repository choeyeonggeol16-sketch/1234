// 초기화 아이템 사용 시 처치와 사망 기록 등의 초기화 의사를 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.cs.packet.CS_Attr;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;

final class CharacterResetConsumables {
    private CharacterResetConsumables() {}

    static ItemActionResult handleLevelBuff(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (pc.getLevel() >= 50) {
            SC_MessageYN.send(pc, CS_Attr.MSGCODE_622_KDINIT, 622, "당신의 킬/데스를 초기화 하시겠습니까?");
            pc.setKillDeathInitializeItem(item);
        } else
            pc.sendPackets("레벨 50 이하는 사용이 불가능 합니다.");
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleFoodBuff(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (pc.getLevel() >= 50) {
            SC_MessageYN.send(pc, CS_Attr.MSGCODE_622_Name, 622, "당신의 성별을 전환 하시겠습니까?");
            pc.setNameInstance(item);
        } else
            pc.sendPackets("레벨 50 이하는 사용이 불가능 합니다.");
        return ItemActionResult.COMPLETE;
    }
}
