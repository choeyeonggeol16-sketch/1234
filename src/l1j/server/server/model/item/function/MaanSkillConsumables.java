// 마안 아이템을 사용해 캐릭터 자신에게 스킬 효과를 적용한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.function.SpecialConsumableRouter.Result;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class MaanSkillConsumables {
    private MaanSkillConsumables() {}

    static Result useLifeMaanOnce(User pc, CItem item) {
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, item.getId())) {
            if (!tx.debit(item, 1)) return Result.RETURN;
            tx.onFailure(() -> SC_SystemMessage.send(pc, "아이템 사용이 확정되지 않았습니다."));
            tx.commitAfterInventoryRelease(() -> {
                castSelf(pc, CSkillId.LIFE_MAAN);
                pc.getSharedReuseDelaysOfItems().UseDelayShareItem(item);
            });
        } catch (IllegalStateException failure) {
            SC_SystemMessage.send(pc, "아이템 처리가 진행 중입니다. 다시 시도해 주세요.");
        }
        return Result.RETURN;
    }

    static void castAndTouch(
            User pc,
            CItem item,
            int skillId) {

        castSelf(pc, skillId);
        item.SetLastUsedMillis(System.currentTimeMillis());
    }

    static void castSelf(
            User pc,
            int skillId) {

        CSkillUse.cast(
                pc,
                skillId,
                pc.getId(),
                pc.getX(),
                pc.getY(),
                null,
                0,
                CSkillUse.TYPE_GMBUFF);
    }
}
