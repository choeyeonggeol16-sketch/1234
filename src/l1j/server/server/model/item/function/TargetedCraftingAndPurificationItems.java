package l1j.server.server.model.item.function;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.rank.business.RankBusiness;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class TargetedCraftingAndPurificationItems {
    private TargetedCraftingAndPurificationItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        int[] loc = null;
        switch (itemId) {
		case 60035:
			RunePowerRemovalReceipt.useRunePowerRemover(pc, itemInstance, otherItemInstance);
			break;

		case 40925:
		case 40926:
		case 40927:
		case 40928:
		case 40929:
			TargetedPurificationReceipt.useTargetedPurification(pc, itemInstance, otherItemInstance);
			break;

        }
    }
}
