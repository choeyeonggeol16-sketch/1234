package l1j.server.server.model.Instance;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.npc.dialog.L1NpcTalkData;
import l1j.server.server.model.npc.dialog.NPCTalkDataTable;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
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

    /** Common guard dialogue. Preserve the five ordinary-guard gate variants. */
    protected final void onGuardTalk(L1PcInstance player, boolean castleGuard) {
        final int objid = getId();
        final L1NpcTalkData talking = NPCTalkDataTable.getInstance().getTemplate(getNpcTemplate().get_npcId());
        final int npcid = getNpcTemplate().get_npcId();
        if (talking == null) return;

        final int gateCastle = switch (npcid) {
            case 70549, 70656, 70985 -> L1CastleLocation.KENT_CASTLE_ID;
            case 70600, 70986 -> L1CastleLocation.OT_CASTLE_ID;
            case 70687, 70778, 70987 -> L1CastleLocation.WW_CASTLE_ID;
            case 70800, 70817, 70988, 70989, 70990, 70991 -> L1CastleLocation.GIRAN_CASTLE_ID;
            case 70862, 70863, 70992 -> L1CastleLocation.HEINE_CASTLE_ID;
            case 70993, 70994, 70995 -> L1CastleLocation.DOWA_CASTLE_ID;
            case 70996 -> L1CastleLocation.ADEN_CASTLE_ID;
            default -> -1;
        };
        if (gateCastle != -1) {
            final boolean owns = checkHasCastle(player, gateCastle);
            if (gateCastle == L1CastleLocation.OT_CASTLE_ID) {
                SC_NPCTalkReturn.send(player, objid, owns ? "orckeeper" : "orckeeperop");
            } else if (!owns) {
                SC_NPCTalkReturn.send(player, objid, "gatekeeperop");
            } else {
                final boolean plainGate = switch (npcid) {
                    case 70996 -> true;
                    case 70656, 70778, 70817, 70863, 70995 -> !castleGuard;
                    default -> false;
                };
                SC_NPCTalkReturn.send(player, objid, plainGate ? "gatekeeper" : "gateokeeper",
                        new String[] { player.getName() });
            }
            return;
        }

        switch (npcid) {
            case 5155, 60552 -> SC_NPCTalkReturn.send(player, objid, "wdguard6", castleOwnerTalkData(L1CastleLocation.WW_CASTLE_ID));
            case 60514 -> SC_NPCTalkReturn.send(player, objid, "ktguard6", castleOwnerTalkData(L1CastleLocation.KENT_CASTLE_ID));
            case 60524, 60525, 60529, 7320232 -> SC_NPCTalkReturn.send(player, objid, "grguard6", castleOwnerTalkData(L1CastleLocation.GIRAN_CASTLE_ID));
            case 60530, 60531 -> SC_NPCTalkReturn.send(player, objid, "dcguard6", castleOwnerTalkData(L1CastleLocation.DOWA_CASTLE_ID));
            case 60533, 60534 -> SC_NPCTalkReturn.send(player, objid, "adguard6", castleOwnerTalkData(L1CastleLocation.ADEN_CASTLE_ID));
            case 60560 -> SC_NPCTalkReturn.send(player, objid, "orcguard6", castleOwnerTalkData(L1CastleLocation.OT_CASTLE_ID));
            case 70857 -> SC_NPCTalkReturn.send(player, objid, "heguard6", castleOwnerTalkData(L1CastleLocation.HEINE_CASTLE_ID));
            case 81156 -> SC_NPCTalkReturn.send(player, objid, "ktguard6", castleOwnerTalkData(L1CastleLocation.DIAD_CASTLE_ID));
            default -> SC_NPCTalkReturn.send(player, talking, objid, player.getLawful() < -1000 ? 2 : 1);
        }
    }

    protected final boolean checkHasCastle(L1PcInstance pc, int castleId) {
        final CWorld world = CWorld.getInstance();
        if (world.findCastleOwner(castleId) == null) return true;
        final L1Clan clan = pc.getClanid() == 0 ? null : world.getClan(pc.getClanid());
        return clan != null && clan.getCastleId() == castleId;
    }

    protected final String[] castleOwnerTalkData(int castleId) {
        final L1Clan owner = CWorld.getInstance().findCastleOwner(castleId);
        return owner == null ? new String[] { getName(), "", "" }
                : new String[] { getName(), owner.getClanName(), owner.getLeaderName() };
    }
}
