
package l1j.server.server.model.Instance;

import l1j.server.server.model.character.action.CAttackAction;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.templates.CNPCClassConst;

public class CGuard extends CGuardNPC {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * Guard SeeCreature 단일 후보 판정.
	 *
	 * 기존 searchTarget()의 현재 실제 동작만 보존한다:
	 * - map 1708
	 * - CMonster
	 * - 살아있는 대상
	 *
	 * 주변 검색은 하지 않는다.
	 */
	public boolean isSightTargetCandidate(CCreature target) {
		if (getMapId() != 1708
				|| !(target instanceof CMonster)
				|| target.getMapId() != getMapId()) {
			return false;
		}

		final CMonster mon =
				(CMonster) target;

		/*
		 * 기존 코드의 조건을 그대로 보존한다.
		 * (mon.getCurrentHp() > 0 || !mon.isDead())
		 */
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
