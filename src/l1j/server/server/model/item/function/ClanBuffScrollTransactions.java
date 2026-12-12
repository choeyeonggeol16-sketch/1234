package l1j.server.server.model.item.function;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.character.effect.PcClanBuffEffects;

import l1j.server.Config;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;



final class ClanBuffScrollTransactions {
    private ClanBuffScrollTransactions() {}

    static void useClanBuff(User pc, CItem item) {
        if (pc == null || item == null) return;
        final int template = item.getItemId();
        if (template < 145001 || template > 145009) return;
        if (pc.getClanid() == 0 || pc.getClan() == null) {
            SC_SystemMessage.send(pc, "\\fY혈맹없이는 사용이 불가능합니다.");
            return;
        }
        final CPledge clan = pc.getClan();
        final int clanId = pc.getClanid();
        if (clan.getLeaderId() != pc.getId()) {
            SC_SystemMessage.send(pc, "\\fY혈맹의 군주만 사용가능합니다.");
            return;
        }
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, item.getId())) {
            if (!tx.debit(item, 1)) return;
            tx.onFailure(() -> SC_SystemMessage.send(pc, "혈맹 버프 아이템 소모가 확정되지 않았습니다."));
            tx.commitAfterInventoryRelease(() -> {
                // Never apply the original clan's buff to a player who has
                // changed leader/clan during the asynchronous commit.
                if (pc.getClan() != clan || pc.getClanid() != clanId
                        || clan.getLeaderId() != pc.getId()) {
                    SC_SystemMessage.send(pc, "혈맹 정보가 변경되어 버프를 적용하지 못했습니다.");
                    return;
                }
                applyClanBuff(pc, clan, template);
            });
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "아이템 처리가 진행 중입니다. 다시 시도해 주세요.");
        }
    }

    static void applyClanBuff(User pc, CPledge clan, int itemId) {
        final PcClanBuffEffects.Kind kind = PcClanBuffEffects.Kind.fromItemId(itemId);
        if (kind == null) return;
        final int clanId = clan.getClanId();
        final int seconds = Config.혈맹버프지속시간 * 60;
        boolean casterIncluded = false;
        for (User member : clan.getOnlineClanMember()) {
            if (member == pc) casterIncluded = true;
            final var controller = member.getCreatureController();
            if (controller != null) controller.addExecutableCastBuff(member, kind.skillId(), seconds, clanId, itemId, null);
        }
        if (!casterIncluded && pc.hasSkillEffect(kind.skillId())) pc.removeSkillEffect(kind.skillId());
    }
}
