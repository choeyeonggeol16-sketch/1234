package l1j.server.server.model.character.action;

import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.character.skill.core.SkillUseInitializer;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.shared.L1Type;
import l1j.server.server.templates.L1Skills;

public final class CSkillAction extends CNewAction {

	CSkillAction(CCreatureController controller) {
        super(controller);
    }

    @Override
    public boolean OnStart() {
        AddTimer(1);
        return true;
    }

    @Override
    public boolean OnTick(long nowMs) {
        final L1PcInstance pc = controller.actor();
        if (pc == null) return true;
        final CUserSocket session = pc.getNetConnection();
        if (pc.isDead()
                || pc.isGhost()
                || pc.get_teleport()
                || pc.teleportTimerEpoch() != controller.l0()
                || pc.getMap() != controller.o0()
                || session == null || session.getActiveChar() != pc || !session.ownsReadyGameSession()
                || CWorld.getInstance().findObject(pc.getId()) != pc) {
            return true;
        }

        final int skillId = controller.i0();
        final int tId = controller.i1();
        final int tX = controller.i2();
        final int tY = controller.i3();
        final String message = controller.s0();

        if (SkillUseHelper.isInvisibilityBlockingSpell(pc, skillId)
                || !validateSpellValidation(pc, skillId, tId, tX, tY)) {
            return true;
        }

        if (pc.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)) {
            pc.removeSkillEffect(L1SkillId.ABSOLUTE_BARRIER);
        }

        if (!pc.hasSkillEffect(L1SkillId.비욘드)) {
            pc.killSkillEffectTimer(L1SkillId.MEDITATION);
        }

        pc.getRegenController().OnAttack(nowMs);

        L1SkillUse.cast(
                pc,
                skillId,
                tId,
                tX,
                tY,
                message,
                0,
                L1SkillUse.TYPE_NORMAL);

        return true;
    }

    public boolean OnLostTarget(int id, boolean byUser) {
        return true;
    }

    public boolean OnDisappear() {
        return true;
    }

    public boolean OnDamaged(int attackerId, int damage) {
        return false;
    }

    @Override
    public void OnEnd(boolean bFinishedWell) {
        // L1SkillUse.cast()가 packet/effect 종료 처리를 소유한다.
    }

    private boolean validateSpellValidation(
            L1PcInstance owner,
            int skillId,
            int tId,
            int targetX,
            int targetY) {

        final L1Map map = owner.getMap();
        if (map == null || !map.isUsableSkill()) {
            SC_ServerMessage.send(owner, 563);
            return false;
        }
        
        if (owner.isSkillDelay() || owner.getSkillReuseDelay().isActive(skillId)) {	
        	owner.teleportunLock(skillId);
        	return false;
        }
        
        // 스킬을 배우지 않았는데 사용하는 경우
        if (!owner.HaveSkill(skillId) && !owner.getEquipment().HasGrantedSkill(skillId)) {
        	return false;
        }
 
        if (!CCreatureSkillMod.CanAct(owner)) {
            return false;
        }

        if (!checkMorph(owner, tId)) {
            return false;
        }

        final L1Skills skill = CSkillDB.getInstance().getTemplate(skillId);
        if (skill == null) {
            return false;
        }
        if ((skillId == L1SkillId.FIRE_WALL || skillId == L1SkillId.LIFE_STREAM)
                && !SkillUseInitializer.canPlaceGroundSkill(owner, skillId, skill, targetX, targetY)) {
            return false;
        }

        double range = skill.getRanged();
        if (range < 0D) {
            range = 15D;
        }
        range += 4.5D;

        final CWorldObject target = CWorld.getInstance().findObject(tId);
        if (target != null) {
            if (target.instanceOf(L1Type.L1TYPE_CHARACTER)) {
                if (owner.getMapId() != target.getMapId() || owner.getLineDistance(target) > range) {
                    return false;
                }
            }
            if(target instanceof L1PcInstance targetPc) {
            	if(targetPc.get_teleport()) {
            		return false;
            	}
            }
            if ((owner.getMapId() == 254 || owner.getMapId() == 1930)
                    && target instanceof L1PcInstance) {
                SC_ServerMessage.send(owner, 563);
                return false;
            }
        }

        owner.offFishing();
        return true;
    }
    

    private boolean checkMorph(L1PcInstance owner, int tId) {
        if (owner.isGm() || tId == owner.getId() || tId == 0) {
            return true;
        }

        final int sprId = owner.getCurrentSpriteId();
        if (sprId != 12015
                && sprId != 5641
                && sprId != 11685
                && sprId != 11620
                && sprId != 11621) {
            return true;
        }

        final CWorldObject target = CWorld.getInstance().findObject(tId);
        return target == null || !(target instanceof L1PcInstance);
    }
}
