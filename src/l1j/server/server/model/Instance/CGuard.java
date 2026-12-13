// 경비병이 경계할 대상을 판별하고 대화와 전투를 처리한다.
package l1j.server.server.model.Instance;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.templates.CNPCClassConst;

public class CGuard extends CGuardNPC {
	private static final long serialVersionUID = 1L;

	public boolean isSightTargetCandidate(CCreature target) {
		if (getMapId() != 1708
				|| !(target instanceof CMonster)
				|| target.getMapId() != getMapId()) {
			return false;
		}

		final CMonster mon =
				(CMonster) target;

		return mon.getCurrentHp() > 0 && !mon.isDead();
	}

	public CGuard(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
		if (pc == null)
			return;
		if (!isDead()) {
			if (getCurrentHp() > 0) {
				CAttackAction.attackPcNpc(pc, this, true);
			} else {
				CAttackAction.hitAndSwing(pc, this);
			}
		}
	}

	@Override
	public void onTalkAction(User player) {
		onGuardTalk(player, false);
	}

	public void onFinalAction() {

	}

	public void doFinalAction() {

	}

	@Override
	public void receiveDamage(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    @Override
    public void receiveSpellHpDrain(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, true);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, false);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion, boolean spellHpDrain) {
		if (attacker == null || isDead()) {
			return;
		}

        if (getCurrentHp() <= 0) return;

		if (damage >= 0 && !(attacker instanceof CEffect)) {
			setHate(attacker, damage);

			if (damage > 0) {
				NpcEventFactory.onGuardAttacked(this, attacker);
			}
		}

		if (damage > 0) {
			if (hasSkillEffect(CSkillId.FOG_OF_SLEEPING)) {
				removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
			} else if (hasSkillEffect(CSkillId.PHANTASM)) {
				removeSkillEffect(CSkillId.PHANTASM);
			}
		}

		onNpcAI();

		if (attacker instanceof User && damage > 0) {
			((User) attacker).set_pet_target(this);
		}

		final int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);

        if (newHp == 0) onDeath(attacker);
	}

	@Override
	protected void onDeath(CCreature lastAttacker) {
        if (!Die()) return;
        try {
            setStatus(ActionCodes.ACTION_Die);
            SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_Die);
            releaseNpcTileNow();
            startChat(CHAT_TIMING_DEAD);
        } finally {
            try {
                allTargetClear();
            } finally {
                DeathFinished(true);
            }
        }
    }

}
