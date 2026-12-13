// 공성 투석기의 사용 권한과 피해 및 파괴 처리를 담당한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.templates.CNPCClassConst;

public class CCata extends CNPC {
	public CCata(CNPCClassConst template) {
		super(template);
	}

	private static final long serialVersionUID = 1L;

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;

		if (0 < getCurrentHp()) {
			onNpcAI();
		}
		if (SC_WorldPutObject.get(perceivedFrom.getNetConnection(), this)) {
			perceivedFrom.addKnownObject(this);
		}
	}

	@SuppressWarnings("unused")
	@Override
	public void onTalkAction(User pc) {
		if (pc == null)
			return;
		int objid = getId();
		CNpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(getNpcTemplate().get_npcId());

		if (talking != null) {
			if (!pc.isCrown()) {
				SC_ServerMessage.send(pc, 2498);
				return;
			}
		}
		sendLegacyNpcTalk(pc, talking, objid);
	}

	@Override
	public void onAction(User pc) {
		attackWhenAlive(pc);
	}

	@Override
    public int receiveManaDrain(CCreature attacker, int mpDamage) {
        if (attacker == null || mpDamage <= 0 || isDead()) return 0;
        final int drained = super.receiveManaDrain(attacker, mpDamage);
        if (drained > 0) onNpcAI();
        return drained;
    }

	@Override
	public void receiveDamage(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, false);
    }

    @Override
    public void receiveDamageWithMotion(CCreature attacker, int damage) {
        receiveDamage(attacker, damage, true);
    }

    private void receiveDamage(CCreature attacker, int damage, boolean showDamageMotion) {
		if (attacker == null)
			return;

		int castleid = 0;
		if (getNpcId() == 7000084 || getNpcId() == 7000085) {
			castleid = 1;
		} else if (getNpcId() == 7000086 || getNpcId() == 7000087) {
			castleid = 2;
		} else if (getNpcId() == 7000082 || getNpcId() == 7000083) {
			castleid = 4;
		}

		boolean isNowWar = false;
		isNowWar = CCastleSiegeManager.getInstance().isNowWar(castleid);
		if (!isNowWar) {
			return;
		}

		if (getCurrentHp() > 0 && !isDead()) {
			if (damage > 0) {
				if (hasSkillEffect(CSkillId.FOG_OF_SLEEPING)) {
					removeSkillEffect(CSkillId.FOG_OF_SLEEPING);
				} else if (hasSkillEffect(CSkillId.PHANTASM)) {
					removeSkillEffect(CSkillId.PHANTASM);
				}
			}
			int newHp = applyNpcHpDelta(-(long) damage, showDamageMotion);
			if (newHp == 0 && !isDead()) {
				int transformId = getNpcTemplate().getTransformId();
				if (transformId == -1) {
					die(this);
				}
			}
        }
	}

	@Override
	public void setCurrentHp(int i) {
		super.setCurrentHp(i);
	}

	@Override
	public void setCurrentMp(int i) {
		super.setCurrentMp(i);
	}

	public void die(CCreature lastAttacker) {
        if (!Die()) return;
        try {
            setStatus(ActionCodes.ACTION_Die);
            SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_Die);
        } finally {
            DeathFinished(false);
        }
    }
}
