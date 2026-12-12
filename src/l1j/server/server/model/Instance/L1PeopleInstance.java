package l1j.server.server.model.Instance;

import l1j.server.server.model.quest.CQuestSystem;

import l1j.server.server.model.character.action.CAttackAction;


import l1j.server.server.ActionCodes;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.npc.dialog.L1NpcTalkData;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;

import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.templates.L1Npc;

import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
import l1j.server.server.utils.GameUtils;
import l1j.server.server.model.network.thread.CIOThreadCallback;
public class L1PeopleInstance extends L1NpcInstance {
	private static final long serialVersionUID = 1L;
	/**
	 * @param template
	 */
	public L1PeopleInstance(L1Npc template) {
		super(template);
	}

	@Override
	public void onAction(L1PcInstance pc) {
		if(pc == null || getCurrentHp() <= 0 && isDead())
			return;

		CAttackAction.attackPcNpc(pc, this, false);
	}

	@Override
	public void onNpcAI() {
		if (isAiRunning()) {
			return;
		}
		setActived(false);
		startAI();
	}

	@SuppressWarnings("unused")
	@Override
	public void onTalkAction(L1PcInstance player) {
		int objid = getId();
		L1NpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(getNpcTemplate().get_npcId());
		int npcid = getNpcTemplate().get_npcId();
		CQuestSystem quest = player.getQuest();
		String htmlid = null;
		String[] htmldata = null;

		int pcX = player.getX();
		int pcY = player.getY();
		int npcX = getX();
		int npcY = getY();

		long curtime = System.currentTimeMillis() / 1000;
		if (player.getNpcActionTime() + 2 > curtime) {
			return;
		}
		player.setNpcActionTime(curtime);

		if (getNpcTemplate().getChangeHead()) {
			final int dialogHeading = GameUtils.headingFromDelta(
			        Integer.compare(pcX, npcX), Integer.compare(pcY, npcY));
			if (dialogHeading >= 0) setHeading(dialogHeading);
			SC_ChangeHeading.broadcast(this);

			pauseForDialog();
		}

		CWorldObject obj = CWorld.getInstance().findObject(objid);
		String npcName = ((L1NpcInstance) obj).getNpcTemplate().get_name();

		if (talking != null) {
			switch (npcid) {
			default:
				htmlid = null;
				htmldata = null;
				break;
			}
			// html 표시 패킷 송신
			if (htmlid != null) { // htmlid가 지정되고 있는 경우
				if (htmldata != null) { // html 지정이 있는 경우는 표시
					SC_NPCTalkReturn.send(player, objid, htmlid, htmldata);
				} else {
					SC_NPCTalkReturn.send(player, objid, htmlid);
				}
			} else {
				if (player.getLawful() < -1000) { // 플레이어가 카오틱
					SC_NPCTalkReturn.send(player, talking, objid, 2);
				} else {
					SC_NPCTalkReturn.send(player, talking, objid, 1);
				}
			}
		}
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
			if (damage > 0) {
				if (hasSkillEffect(L1SkillId.FOG_OF_SLEEPING)) {
					removeSkillEffect(L1SkillId.FOG_OF_SLEEPING);
				} else if (hasSkillEffect(L1SkillId.PHANTASM)) {
					removeSkillEffect(L1SkillId.PHANTASM);
				} else if (hasSkillEffect(L1SkillId.DARK_BLIND)) {
					removeSkillEffect(L1SkillId.DARK_BLIND);
				}
			}

			// onNpcAI();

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
            SC_DoActionGFX.broadcast(this, ActionCodes.ACTION_Die);
            startChat(CHAT_TIMING_DEAD);
            releaseNpcTileNow();
        } finally {
            try {
                allTargetClear();
            } finally {
                DeathFinished(true);
            }
        }
        if (lastAttacker instanceof L1PcInstance pc) {
            final var session = pc.getNetConnection();
            if (session != null && session.getActiveChar() == pc
                    && CIOThreadCallback.getInstance().completeSession(session, () -> pc.addLawful(-5000))) {
                return;
            }
        }
        if (lastAttacker != null) lastAttacker.addLawful(-5000);
    }

}
