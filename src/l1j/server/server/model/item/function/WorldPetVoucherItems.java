// 구형 펫 소환권 사용 요청을 구분해 사용 중단 안내를 보낸다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class WorldPetVoucherItems {
    private WorldPetVoucherItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
case 3000432:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 46043);
			break;

case 3000433:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 46045);
			break;

case 3000434:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 46046);
			break;

case 3000435:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45695);
			break;

case 3000436:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45693);
			break;

case 3000437:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45692);
			break;

case 3000438:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45694);
			break;

case 3000439:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45696);
			break;

case 3000440:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45697);
			break;

case 3000441:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45712);
			break;

case 3000442:
			PetVoucherTransactions.UsePetAmulet(client, itemInstance, 45710);
			break;

        }
    }
}
