
package l1j.server.server.model.Instance;

import l1j.server.server.model.character.action.CAttackAction;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.templates.L1Npc;

public class L1GuardInstance extends L1GuardNpcInstance {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * Guard SeeCreature 단일 후보 판정.
	 *
	 * 기존 searchTarget()의 현재 실제 동작만 보존한다:
	 * - map 1708
	 * - L1MonsterInstance
	 * - 살아있는 대상
	 *
	 * 주변 검색은 하지 않는다.
	 */
	public boolean isSightTargetCandidate(L1Character target) {
		if (getMapId() != 1708
				|| !(target instanceof L1MonsterInstance)
				|| target.getMapId() != getMapId()) {
			return false;
		}

		final L1MonsterInstance mon =
				(L1MonsterInstance) target;

		/*
		 * 기존 코드의 조건을 그대로 보존한다.
		 * (mon.getCurrentHp() > 0 || !mon.isDead())
		 */
		return mon.getCurrentHp() > 0 && !mon.isDead();
	}

	public L1GuardInstance(L1Npc template) {
		super(template);
	}

	@Override
	public void onAction(L1PcInstance pc) {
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
	public void onTalkAction(L1PcInstance player) {
		onGuardTalk(player, false);
	}

	public void onFinalAction() {

	}

	public void doFinalAction() {

	}

	@Override
	public void receiveDamage(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(L1Character attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    @Override
    public void receiveSpellHpDrain(L1Character attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, true);
    }

    private void receiveDamage(L1Character attacker, int damage, boolean showDamageMotion) {
        receiveDamage(attacker, damage, showDamageMotion, false);
    }

    private void receiveDamage(L1Character attacker, int damage, boolean showDamageMotion, boolean spellHpDrain) {
		if (attacker == null || isDead()) {
			return;
		}

        if (getCurrentHp() <= 0) return;

		if (damage >= 0 && !(attacker instanceof L1EffectInstance)) {
			setHate(attacker, damage);

			if (damage > 0) {
				NpcEventFactory.onGuardAttacked(this, attacker);
			}
		}

		if (damage > 0) {
			if (hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)) {
				removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
			} else if (hasSkillEffect(L1SkillId.PHANTASM)) {
				removeSkillEffect(L1SkillId.PHANTASM);
			}
		}

		onNpcAI();

		if (attacker instanceof L1PcInstance && damage > 0) {
			((L1PcInstance) attacker).set_pet_target(this);
		}

		final int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);

        if (newHp == 0) onDeath(attacker);
	}

	@Override
	protected void onDeath(L1Character lastAttacker) {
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
