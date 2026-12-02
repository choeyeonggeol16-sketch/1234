package l1j.server.server.model.Instance;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.npc.ai.action.CCreatureController;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.templates.L1Npc;

/** Movement, aggro lifetime and castle ownership checks shared by both guard NPC types. */
abstract class L1GuardNpcInstance extends L1NpcInstance {
    private static final long serialVersionUID = 1L;

    L1GuardNpcInstance(L1Npc template) {
        super(template);
    }

    public void setTarget(L1PcInstance targetPlayer) {
        if (targetPlayer != null) {
            GetHateInfoList().AddHateInfo(targetPlayer, 0);
            _target = targetPlayer;
        }
    }

    @Override
    public boolean noTarget() {
        final int homeX = getHomeX();
        final int homeY = getHomeY();

        // PC/NPC tile when a path is briefly blocked by another character.
        // Existing CIO action timer retries without a new worker or queue.
        if (getX() != homeX || getY() != homeY) {
            if (dMoveTo.dMoveTo(this, homeX, homeY)
                    == CCreatureController.RESULT_INVALID) {
                setSleepTime(1_000L);
            }
            return false;
        }

        return !CWorld.getInstance().hasRecognizePlayerFast(this);
    }

    @Override
    public boolean noTargetMaster() {
        return noTarget();
    }

    @Override
    public void onNpcAI() {
        if (isAiRunning()) {
            return;
        }
        setActived(false);
        startAI();
    }

    @Override
    public void checkTarget() {
        for (int inspected = 0; inspected < 128; inspected++) {
            final L1Character candidate = _target;
            if (candidate != null
                    && Math.abs((long) getX() - getHomeX()) <= 20
                    && Math.abs((long) getY() - getHomeY()) <= 20
                    && candidate.getMapId() == getMapId()
                    && candidate.getCurrentHp() > 0
                    && !candidate.isDead()
                    && (!candidate.isInvisble()
                            || getNpcTemplate().is_agrocoi()
                            || GetHateInfoListOrEmpty().ContainsCreature(candidate))
                    && (!(candidate instanceof L1NpcInstance)
                            || !((L1NpcInstance) candidate).isDestroyed())) {
                return;
            }
            if (candidate != null) {
                tagertClear();
            }
            _target = GetHateInfoListOrEmpty().GetMaxElement();
            if (_target == null) {
                return;
            }
        }
        // Bound pathological concurrent hate insertion; the next owner
        // tick will continue pruning without recursive stack growth.
    }

    protected final boolean checkHasCastle(L1PcInstance pc, int castleId) {
        boolean isExistDefenseClan = false;
        for (L1Clan clan : CWorld.getInstance().getAllClans()) {
            if (castleId == clan.getCastleId()) {
                isExistDefenseClan = true;
                break;
            }
        }
        if (!isExistDefenseClan) {
            return true;
        }

        if (pc.getClanid() != 0) {
            L1Clan clan = CWorld.getInstance().getClan(pc.getClanid());
            if (clan != null) {
                if (clan.getCastleId() == castleId) {
                    return true;
                }
            }
        }
        return false;
    }
}
