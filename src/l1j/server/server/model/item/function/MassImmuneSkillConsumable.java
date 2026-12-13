package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillEffectActivation;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Consumable active skill for item ID 70733. */
final class MassImmuneSkillConsumable {
    private MassImmuneSkillConsumable() {}

    static void use(User pc) {
        if (pc.getType() != 3 || pc.getLevel() < 1) {
            pc.sendPackets("현재 매스 이뮨 투 함을 사용할 수 없는 조건입니다.");
            return;
        }
        if (!pc.getInventory().HaveItemByClassId(40318, Config.매스이뮨마돌)) {
            pc.sendPackets("마력의 돌이 부족합니다.");
            return;
        }
        if (pc.getCurrentMp() < Config.매스이뮨엠피) {
            pc.sendPackets("MP가 부족합니다.");
            return;
        }
        if (!CCreatureSkillMod.CanUseItem(pc)) return;
        if (pc.hasSkillEffect(CSkillId.매스이뮨대기시간)) {
            int seconds = pc.getSkillEffectTimeSec(CSkillId.매스이뮨대기시간);
            SC_SystemMessage.send(pc, "\\fY매스 이뮨 투 함 대기시간 : " + seconds + "초 후에 사용가능합니다.");
            return;
        }
        final CParty party = pc.getParty();
        if (party == null) {
            pc.sendPackets("파티상태가 아닙니다.");
            return;
        }
        if (pc.getClanid() == 0) {
            pc.sendPackets("혈맹에 가입 후 시전이 가능합니다.");
            return;
        }
        DurableSkillReagentTransaction.useDurableSkillReagent(pc, 40318, Config.매스이뮨마돌,
                () -> apply(pc, party));
    }

    private static void apply(User pc, CParty party) {
        if (!CSkillEffectActivation.submitMassImmuneToHarm(pc, pc, null)) return;
        pc.setCurrentMp(pc.getCurrentMp() - Config.매스이뮨엠피);
        pc.setSkillEffect(CSkillId.매스이뮨대기시간, Config.매스이뮨대기시간 * 1000);
        CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
        pc.sendPackets("\\f:매스 이뮨 투함이 시전되었습니다.");
        if (pc.getParty() != party) {
            pc.sendPackets("\\fY파티 중인 혈맹원들이 없습니다.");
            return;
        }

        final int clanId = pc.getClanid();
        try (var applied = new CAsyncSendConstBuffer(SC_SystemMessage.nativeWriter(
                        "\\f:[" + pc.getName() + "]님의 매스 이뮨 투 함이 시전되었습니다."),
                        Integer.MIN_VALUE, Integer.MAX_VALUE);
             var rejected = new CAsyncSendConstBuffer(SC_SystemMessage.nativeWriter(
                        "\\fY같은 혈맹이 아니므로 매스 이뮨 투 함 미적용"),
                        Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            try (var neighbors = CWorld.getInstance().GetNeighborUsers(pc, 9)) {
                for (int index = 0; index < neighbors.size(); index++) {
                    final User member = neighbors.get(index);
                    if (!party.isMember(member)) {
                        pc.sendPackets("\\fY파티 중인 혈맹원들이 없습니다.");
                    } else if (member.getClanid() != clanId) {
                        CSharedBroadcast.sendRecipient(rejected, member);
                    } else if (CSkillEffectActivation.submitMassImmuneToHarm(pc, member, party)) {
                        CSharedBroadcast.sendRecipient(applied, member);
                    }
                }
            }
        }
    }
}
