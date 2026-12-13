// 퀘스트 NPC의 대화와 퀘스트에 동행할 NPC의 배정을 처리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.Instance;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.GameUtils;

public class CQuest extends CNPC {

	private static final long serialVersionUID = 1L;
    private boolean followerClaimed;

    private synchronized boolean claimFollower() {
        if (followerClaimed || isDestroyed() || isDead()) return false;
        followerClaimed = true;
        return true;
    }

    private synchronized void releaseFollowerClaim() {
        if (!isDestroyed()) followerClaimed = false;
    }

	public CQuest(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onNpcAI() {
		int npcId = getNpcTemplate().get_npcId();
		if (isAiRunning()) {
			return;
		}
		if (npcId == 71075 || npcId == 70957 || npcId == 81209) {
			return;
		} else {
			setActived(false);
			startAI();
		}
	}

	@Override
	public void onAction(User pc) {
		CAttackAction.attackPcNpc(pc, this, true);
	}

	@Override
	public void onTalkAction(User pc) {
		int pcX = pc.getX();
		int pcY = pc.getY();
		int npcX = getX();
		int npcY = getY();

		final int dialogHeading = GameUtils.headingFromDelta(
		        Integer.compare(pcX, npcX), Integer.compare(pcY, npcY));
		if (dialogHeading >= 0) setHeading(dialogHeading);
		SC_ChangeHeading.broadcast(this);

		int npcId = getNpcTemplate().get_npcId();
		if (npcId == 71092 || npcId == 71093) {
			if (pc.isKnight() && pc.getQuest().get_step(3) == 4) {
				SC_NPCTalkReturn.send(pc, getId(), "searcherk1");
			} else {
				SC_NPCTalkReturn.send(pc, getId(), "searcherk4");
			}
		} else if (npcId == 71094) {
			if (pc.isDarkelf() && pc.getQuest().get_step(4) == 1) {
				SC_NPCTalkReturn.send(pc, getId(), "endiaq1");
			} else {
				SC_NPCTalkReturn.send(pc, getId(), "endiaq4");
			}
		} else if (npcId == 71062) {
			if (pc.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 2) {
				SC_NPCTalkReturn.send(pc, getId(), "kamit1b");
			} else {
				SC_NPCTalkReturn.send(pc, getId(), "kamit1");
			}
		} else if (npcId == 71075) {
			if (pc.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 1) {
				SC_NPCTalkReturn.send(pc, getId(), "llizard1b");
			} else {
				SC_NPCTalkReturn.send(pc, getId(), "llizard1a");
			}
		} else if (npcId == 70957 || npcId == 81209) {
			if (pc.getQuest().get_step(CQuestSystem.QUEST_ROI) != 1) {
				SC_NPCTalkReturn.send(pc, getId(), "roi1");
			} else {
				SC_NPCTalkReturn.send(pc, getId(), "roi2");
			}
		}

		pauseForDialog();
	}

    @Override
    public void onFinalAction(User pc, String action) {
        if (!"start".equalsIgnoreCase(action) || pc == null || isDestroyed() || isDead()) return;
        final int npcId = getNpcTemplate().get_npcId();
        final int followerId;
        if ((npcId == 71092 || npcId == 71093) && pc.isKnight() && pc.getQuest().get_step(3) == 4) {
            followerId = 71093;
        } else if (npcId == 71094 && pc.isDarkelf() && pc.getQuest().get_step(4) == 1) {
            followerId = 71094;
        } else if (npcId == 71062 && pc.getQuest().get_step(CQuestSystem.QUEST_CADMUS) == 2) {
            if (!pc.getFollowerList().isEmpty()) {
                SC_NPCTalkReturn.send(pc, getId(), "");
                return;
            }
            followerId = 71062;
        } else if (npcId == 71075 && pc.getQuest().get_step(CQuestSystem.QUEST_LIZARD) == 1) {
            followerId = 71075;
        } else if (npcId == 70957 || npcId == 81209) {
            followerId = 70957;
        } else return;

        for (CFollower existing : pc.getFollowerList().values()) {
            if (existing != null && !existing.isDestroyed() && existing.getNpcId() == followerId) {
                SC_NPCTalkReturn.send(pc, getId(), "");
                return;
            }
        }
        final CNPCClassConst template = CObjectDB.GetNPC(followerId);
        if (template == null || !claimFollower()) return;
        try {
            new CFollower(template, this, pc);
            SC_NPCTalkReturn.send(pc, getId(), "");
        } finally {
            releaseFollowerClaim();
        }
    }

}
