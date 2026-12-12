package l1j.server.server.model.Instance;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.templates.L1Npc;

public class L1CastleGuardInstance extends L1GuardNpcInstance {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;
	
	/**
	 * AOI가 이미 넘겨준 PC 한 명만 SEE_CREATURE로 전달한다.
	 * 주변 player scan 없음.
	 */
	@Override
	public void onPerceive(L1PcInstance perceivedFrom) {
		super.onPerceive(perceivedFrom);

		if (perceivedFrom != null) {
			NpcEventFactory.seeCreature(this, perceivedFrom);
		}
	}

	/**
	 * CastleGuard SEE_CREATURE 단일 후보 판정.
	 * 기존 searchTarget()의 실제 선공 규칙만 보존한다.
	 */
	public boolean isSightTargetCandidate(L1Character target) {
		if (!(target instanceof L1PcInstance)) {
			return false;
		}

		final L1PcInstance pc = (L1PcInstance) target;

		if (pc.getMapId() != getMapId()
				|| pc.getCurrentHp() <= 0
				|| pc.isDead()
				|| pc.isGm()
				|| pc.isGhost()) {
			return false;
		}

		if (pc.isInvisble()
				&& !getNpcTemplate().is_agrocoi()) {
			return false;
		}

		return War.isOffenseClan(pc.getClan());
	}

	public L1CastleGuardInstance(L1Npc template) {
		super(template);
	}

	@Override
	public void onAction(L1PcInstance pc) {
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
		onGuardTalk(player, true);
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
		if (getCurrentHp() > 0 && !isDead()) {
			if (damage >= 0) {
				if (!(attacker instanceof L1EffectInstance)) { 
					setHate(attacker, damage);
					
				    if (damage > 0) {
				        NpcEventFactory.onGuardAttacked(this, attacker);
				    }
				}
			}
			if (damage > 0) {
				if(hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)){
					removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
				}else if (hasSkillEffect(L1SkillId.PHANTASM)){
					removeSkillEffect(L1SkillId.PHANTASM);
				}
			}

			onNpcAI();

			if (attacker instanceof L1PcInstance && damage > 0) {
				L1PcInstance pc = (L1PcInstance) attacker;
				pc.set_pet_target(this);
			}

			int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);
			if (newHp == 0 && !isDead()) {
				onDeath(attacker);
			}

        }
	}

	@Override
	protected void onDeath(L1Character lastAttacker) {
        if (!Die()) return;
        try {
            setStatus(ActionCodes.ACTION_Die);
            releaseNpcTileNow();
            SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_Die);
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
