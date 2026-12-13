// 성 경비병의 적 감지와 대화, 피해 처리를 담당한다.
package l1j.server.server.model.Instance;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.templates.CNPCClassConst;

public class CCastleGuard extends CGuardNPC {
	private static final long serialVersionUID = 1L;

	@Override
	public void onPerceive(User perceivedFrom) {
		perceiveAndWake(perceivedFrom, true);
	}

	public boolean isSightTargetCandidate(CCreature target) {
		if (!(target instanceof User)) {
			return false;
		}

		final User pc = (User) target;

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

	public CCastleGuard(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {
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
		onGuardTalk(player, true);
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
		if (getCurrentHp() > 0 && !isDead()) {
			if (damage >= 0) {
				if (!(attacker instanceof CEffect)) {
					setHate(attacker, damage);

				    if (damage > 0) {
				        NpcEventFactory.onGuardAttacked(this, attacker);
				    }
				}
			}
			if (damage > 0) {
				if(hasSkillEffect(CSkillId.FOG_OF_SLEEPING)){
					removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
				}else if (hasSkillEffect(CSkillId.PHANTASM)){
					removeSkillEffect(CSkillId.PHANTASM);
				}
			}

			onNpcAI();

			if (attacker instanceof User && damage > 0) {
				User pc = (User) attacker;
				pc.set_pet_target(this);
			}

			int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion, spellHpDrain ? attacker : null);
			if (newHp == 0 && !isDead()) {
				onDeath(attacker);
			}

        }
	}

	@Override
	protected void onDeath(CCreature lastAttacker) {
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
