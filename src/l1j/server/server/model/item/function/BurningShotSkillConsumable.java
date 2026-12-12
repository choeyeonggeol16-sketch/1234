package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;

import l1j.server.Config;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.effect.CEffectSpawn;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_MpUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Consumable active skill for item ID 44001. */
final class BurningShotSkillConsumable {
    private BurningShotSkillConsumable() {}

    static void use(User pc) {
            if (pc.hasSkillEffect(CSkillId.버닝샷대기)) {
                int n = pc.getSkillEffectTimeSec(CSkillId.버닝샷대기);
                SC_SystemMessage.send(pc, "\\fY버닝샷 대기시간 : " + n + "초 후에 사용가능합니다.");
                return;
            }
            if (!CCreatureSkillMod.CanUseItem(pc)) {
                return;
            }
            if (pc.isInvisble()) {
                SC_SystemMessage.send(pc, "버닝샷은 투명상태로 시전이 불가능합니다.");
                return;
            }
            if (!pc.getInventory().HaveItemByClassId(40319, 2)) {
                SC_SystemMessage.send(pc, "마법재료가 부족합니다.");
                return;
            }
            if (pc.getType() == 2 && pc.getLevel() >= 85) {
                if (pc.getInventory().getTypeEquipped(1, 20) >= 1 || pc.getInventory().getTypeEquipped(1, 4) >= 1) {
                    DurableSkillReagentTransaction.useDurableSkillReagent(pc, 40319, 2, ()->{
                        if (pc.hasSkillEffect(CSkillId.버닝샷)) {
                            pc.removeSkillEffect(CSkillId.버닝샷);
                        }
                        int A = (int)((double)Config.버닝샷대미지 * 100);
                        pc.setSkillEffect(CSkillId.버닝샷대기, Config.버닝샷대기 * 1000);
                        pc.setSkillEffect(CSkillId.버닝샷, Config.버닝샷 * 1000);
                        SC_InventoryIcon.icoNew(pc, CSkillId.버닝샷, 6914, Config.버닝샷, true);
                        pc.setSkillEffect(STATUS_FREEZE, Config.버닝샷 * 1000);
                        SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
                        SC_SkillSound.send(pc, pc.getId(), 10909);
                        SC_SkillSound.broadcast(pc, pc.getId(), 10909);
                        pc.applySkillModifierFromOwner(CSkillId.버닝샷, 0);
                        CEffect eff1 = CEffectSpawn.getInstance().spawnEffect(881162, Config.버닝샷 * 1000, pc.getX(), pc.getY(), pc.getMapId());
                        SC_MpUpdate.send(pc, pc.getCurrentMp(), pc.getMaxMp());
                        pc.sendPackets("버닝샷: 기본 데미지 +" + A + "%,전체내성 +3,PVP대미지감소+8,   지속시간 동안 이동 및 귀환 불가, 활 사거리 감소");
                        CSkillUse.cast(pc, CSkillId.보조버프, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_SPELLSC);
                    });
                } else {
                    pc.sendPackets("활을 착용 시에 사용 가능합니다.");
                }
            } else {
                pc.sendPackets("현재 [버닝샷]을 사용할 수 없는 조건입니다");
            }
    }
}
