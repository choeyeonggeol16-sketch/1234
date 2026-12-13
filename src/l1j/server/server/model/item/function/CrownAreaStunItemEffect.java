// 재사용 시간을 확인하고 군주 주변 대상에게 광역 기절을 적용한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.SHOCK_STUN;

import java.util.concurrent.RejectedExecutionException;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.effect.CEffectSpawn;
import l1j.server.server.shared.GameRandom;

final class CrownAreaStunItemEffect {
    private CrownAreaStunItemEffect() {}

    public static void 군주광역스턴(User pc) {
        if (pc.isCrown() || pc.isGm()) {
            if (pc.hasSkillEffect(CSkillId.DELAY)) {
                SC_SystemMessage.send(pc, "아직 광역 스턴을 사용할 수 없습니다.");
                return;
            }
            if (pc.isInvisble()) {
                SC_SystemMessage.send(pc, "광역 스턴은 투명상태로 시전이 불가능합니다.");
                return;
            }
            if (AreaBasedRule.isMarketMap(pc.getMapId())) {
                SC_SystemMessage.send(pc, "광역 스턴은 시장에서 시전이 불가능합니다.");
                return;
            }
            if (pc.getZoneType() == 1) {
                SC_SystemMessage.send(pc, "광역 스턴은 마을에서 시전이 불가능합니다.");
                return;
            }
            if (pc.getCurrentMp() < 30) {
                SC_ServerMessage.send(pc, 278);
                return;
            }
            pc.setCurrentMp(pc.getCurrentMp() - 30);
            SC_SystemMessage.send(pc, "광역 스턴을 시전 합니다.");
            pc.setSkillEffect(CSkillId.DELAY, 10 * 1000);
            SC_SkillIconGFX.send(pc, 74, 3);

            int actionId = ActionCodes.ACTION_SkillBuff;
            SC_DoActionGFX.send(
                    pc.getNetConnection(),
                    pc.getId(),
                    actionId);
            SC_DoActionGFX.broadcast(
                    pc,
                    actionId);

            for (CWorldObject obj : CWorld.getInstance().getClusterGrid().queryNearby(pc, 10)) {
                final int stunDuration = 2000 + 500 * GameRandom.nextInt(5);
                final int probability = GameRandom.nextInt(100) + 1;

                if (probability < 50) {
                    final int _shockStunDuration = stunDuration;
                    if (obj instanceof User) {
                        User target = (User) obj;
                        User.OnVioletAction(target, pc);
                        if ((pc.getClanid() > 0 && (pc.getClanid() == target.getClanid())) || target.isGm()) {
                        } else {
                            if (CCreatureSkillMod.CanReceiveCrownStun(target)) {
                                CEffectSpawn.getInstance().spawnEffect(81162, _shockStunDuration, target.getX(), target.getY(), target.getMapId());
                                SC_Paralysis.send(target, SC_Paralysis.TYPE_STUN, true);
                                target.setSkillEffect(SHOCK_STUN, _shockStunDuration);
                                SC_SkillSound.send(target, target.getId(), 15101);
                                SC_SkillSound.broadcast(target, target.getId(), 15101);
                            }
                        }
                    } else if (obj instanceof CMonster || obj instanceof CSummon) {
                        CNPC targetnpc = (CNPC) obj;
                        if (!targetnpc.trySetSkillEffect(SHOCK_STUN, _shockStunDuration)) {
                            throw new RejectedExecutionException("NPC SHOCK_STUN admission exhausted");
                        }
                        CEffectSpawn.getInstance().spawnEffect(81162, _shockStunDuration, targetnpc.getX(),
                                targetnpc.getY(), targetnpc.getMapId());
                        SC_SkillSound.broadcast(targetnpc, obj.getId(), 15101);
                    }
                }
            }
        } else {
            SC_SystemMessage.send(pc, "해당 기술은 군주만 시전이 가능합니다.");
        }
        System.currentTimeMillis();
        return;
    }
}
