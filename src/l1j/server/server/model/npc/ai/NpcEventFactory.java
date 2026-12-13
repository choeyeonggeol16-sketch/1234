// NPC가 주변 캐릭터를 발견하거나 공격받을 때 전달할 이벤트를 만든다.
package l1j.server.server.model.npc.ai;

import java.util.ArrayList;

import l1j.server.Config;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CScarecrow;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.npc.ai.action.CNpcGetItemAction;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.model.npc.spawn.group.CMobGroupInfo;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.types.Point;

public final class NpcEventFactory {

    public static CNPCEvent CreateSeeCreatureEvent(CNPC npc, CCreature creature) {
        return CNPCEvent.Create(CNPCEvent.SEE_CREATURE, creature, CNPC.HATE_EVENT_SIGHT, npc.npcEventEpoch());
    }

    public static CNPCEvent CreateAttackedEvent(CNPC npc, CCreature creature, int damage) {
        return CreateDamageEvent(CNPCEvent.ATTACKED, npc, creature, damage);
    }

    public static CNPCEvent CreateClanAttackedEvent(CNPC npc, CCreature creature, int damage) {
        return CreateDamageEvent(CNPCEvent.CLAN_ATTACKED, npc, creature, damage);
    }

    private static CNPCEvent CreateDamageEvent(byte eventId, CNPC npc, CCreature creature, int damage) {
        final int amount = Math.clamp(damage, 0, CNPC.HATE_EVENT_DAMAGE_VALUE_MASK);
        final int tag = eventId == CNPCEvent.ATTACKED ? CNPC.HATE_EVENT_ATTACKED_TAG : CNPC.HATE_EVENT_CLAN_TAG;
        CNPCEvent event = CNPCEvent.Create(eventId, creature, tag | amount, npc.npcEventEpoch());
        event.SetDamage(amount);
        return event;
    }

    public static CNPCEvent CreateHateEvent(CNPC npc, CCreature creature, int hate) {
        final byte id = npc instanceof CPet && (hate == CPet.PET_ATTACK || hate == CPet.PET_PULL_BACK)
                ? CNPCEvent.PET_COMMAND : CNPCEvent.HATE;
        return CNPCEvent.Create(id, creature, hate, npc.npcEventEpoch());
    }

    public static CNPCEvent CreateInvisibilityEvent(CNPC npc, CCreature creature) {
        return CNPCEvent.Create(CNPCEvent.INVISIBILITY, creature, CNPC.HATE_EVENT_INVISIBILITY, npc.npcEventEpoch());
    }

    public static CNPCEvent CreateCloakFocusEvent(CMonster monster, User wearer) {
        return CNPCEvent.Create(CNPCEvent.CLOAK_FOCUS, wearer, CNPC.HATE_EVENT_CLOAK_FOCUS, monster.npcEventEpoch());
    }

    public static void requestAirFood(final CNPC npc) {
        if (!CNpcGetItemAction.canSearchFromAir(npc)) return;
        postAirEvent(npc, npc, CNPCEvent.AIR_FOOD, CNPC.HATE_EVENT_AIR_FOOD);
    }

    public static void requestAirLanding(final CNPC npc, final User pc) {
        if (npc == null || pc == null || npc.isDead() || npc.isDestroyed()
                || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                || npc.getMapId() != pc.getMapId()) return;
        postAirEvent(npc, pc, CNPCEvent.AIR_LAND, CNPC.HATE_EVENT_AIR_LAND);
    }

    public static void requestHide(final CMonster npc, final int event) {
        if (npc == null || npc.isDead() || npc.isDestroyed()
                || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE
                || event < CNPC.HATE_EVENT_HIDE_SINK
                || event > CNPC.HATE_EVENT_HIDE_DRAGON_FLY) return;
        postAirEvent(npc, npc, CNPCEvent.HIDE, event);
    }

    private static void postAirEvent(final CNPC npc, final CCreature source,
            final byte eventId, final int event) {
        CNPCServer.getInstance().HandleEvent(npc,
                CNPCEvent.Create(eventId, source, event, npc.npcEventEpoch()));
        if (!npc.aiEngineIsRunning()) npc.onNpcAI();
    }

    public static final int EVENT_BLOCKED_RETARGET = 1;

    private static final int BLOCKED_RETARGET_RANGE = 4;

    private static final int[] BLOCK_DX =
            { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int[] BLOCK_DY =
            { -1, -1, 0, 1, 1, 1, 0, -1 };

    private static final byte[] BLOCK_ORDER =
            { 0, -1, 1, -2, 2, -3, 3, 4 };

    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private static final boolean DEBUG_BLOCKED_RETARGET = false;

	private static final boolean PREFER_CHAOS = true;

	private static final int[][] CLASS_GFX = {
			{ 0, 1 },
			{ 48, 61 },
			{ 37, 138 },
			{ 734, 1186 },
			{ 2786, 2796 }
	};

    private static final int NONE = 0;
    private static final int TARGET_ONLY = -1;
    private static final int F_PRIEST = -2;
    private static final int F_BALROG = -3;
    private static final int F_ISLE_GUARD = -4;
    private static final int F_ISLE_MON = -5;
    private static final int F_GATE_A = -6;

    private static int relationOf(int id) {
        if (id >= 5000119 && id <= 5000126) return F_ISLE_MON;
        if (id >= 5100000 && id <= 5100016) return F_GATE_A;
        if (id >= 7200008 && id <= 7200020) return 7200003;
        if (id >= 50000008 && id <= 50000015) return id ^ 1;
        return switch (id) {
            case 45570, 45571, 45582, 45587, 45605, 45685 -> F_PRIEST;
            case 45391, 45450, 45482, 45569, 45579, 45315, 45647 -> F_BALROG;
            case 7310130, 7310131, 7310132, 7310133 -> F_ISLE_GUARD;
            case 14905, 14907 -> 7200003;
            case 50000004 -> 50000003;
            case 50000006 -> 50000007;
            case 7200003, 50000003, 50000007 -> TARGET_ONLY;
            default -> NONE;
        };
    }

    private static boolean opposingFaction(int relation, int otherId) {
        final int other = relationOf(otherId);
        return other < TARGET_ONLY && other != relation;
    }

    private static final int RETAINED_HATE_TARGETS = 512;
    private static final ThreadLocal<ArrayList<CCreature>> HATE_TARGET_BUFFER = ThreadLocal.withInitial(() -> new ArrayList<>(16));

    private static final int RETAIL_CLAN_HELP_RANGE_WORLD = 500;
    private static final int CLAN_HELP_RANGE_TILES = 12;
    private static final int CLAN_HELP_RANGE_SQ =
            CLAN_HELP_RANGE_TILES * CLAN_HELP_RANGE_TILES;

    private NpcEventFactory() {}

    public static boolean needsNpcRelationEvent(CNPC npc) {
        return npc != null && npc.getNpcTemplate() != null && relationOf(npc.getNpcId()) != NONE;
    }

	public static void seeCreature(
			CNPC npc,
			CCreature creature) {

		if (npc == null || creature == null) {
			return;
		}

		npc.seeCreature(creature);
	}

	public static CCreature addBlockedBodyAttackDesire(
			CMonster npc,
			CCreature currentTarget,
			int blockedX,
			int blockedY,
			long nowMs) {

		if (npc == null
				|| currentTarget == null
				|| currentTarget != npc._target) {
			return null;
		}

		final int sx = npc.getX();
		final int sy = npc.getY();
		final int dx = blockedX - sx;
		final int dy = blockedY - sy;

		CCreature blocker =
				findBlockedPcAt(
						npc,
						currentTarget,
						blockedX,
						blockedY,
						nowMs);

		if (blocker == null
				&& Math.abs(dx) == 1
				&& Math.abs(dy) == 1) {

			blocker =
					findBlockedPcAt(
							npc,
							currentTarget,
							sx + dx,
							sy,
							nowMs);

			if (blocker == null) {
				blocker =
						findBlockedPcAt(
								npc,
								currentTarget,
								sx,
								sy + dy,
								nowMs);
			}
		}

		if (blocker == null) {
			blocker =
					findBlockedNpcBodyAt(
							npc,
							currentTarget,
							blockedX,
							blockedY);

			if (blocker == null
					&& Math.abs(dx) == 1
					&& Math.abs(dy) == 1) {

				blocker =
						findBlockedNpcBodyAt(
								npc,
								currentTarget,
								sx + dx,
								sy);

				if (blocker == null) {
					blocker =
							findBlockedNpcBodyAt(
									npc,
									currentTarget,
									sx,
									sy + dy);
				}
			}
		}

		if (blocker == null) {
			return null;
		}

        if (!CDesirePQ.promotePhysicalBlocker(
                npc, blocker, nowMs)) {
            return null;
        }
        npc.GetHateInfoList().EnsureHateInfo(blocker);
        return blocker;
	}

	public static CCreature addBlockedPlayerAttackDesire(
			CMonster npc,
			CCreature currentTarget,
			long nowMs) {

		if (npc == null || currentTarget == null) {
			return null;
		}

		User best = null;
		int bestDist = Integer.MAX_VALUE;
		int bestId = Integer.MAX_VALUE;

		for (CWorldObject obj : npc.getKnownObjects()) {
			if (!(obj instanceof User)) {
				continue;
			}

			final User pc =
					(User) obj;

			if (pc == currentTarget
					|| !isBlockedPlayerCandidate(
							npc,
							pc)) {
				continue;
			}

			final int dist =
					npc.getTileLineDistance(pc);

			final int id =
					pc.getId();

			if (dist > bestDist
					|| (dist == bestDist
							&& id >= bestId)) {
				continue;
			}

			best = pc;
			bestDist = dist;
			bestId = id;
		}

		if (best == null) {
			return null;
		}

		npc.GetHateInfoList().EnsureHateInfo(best);

		CDesirePQ.ensureAttackCandidate(
				npc,
				best,
				nowMs);

		return best;
	}

	private static boolean isBlockedPlayerCandidate(
			CMonster npc,
			User pc) {

		if (npc == null
				|| pc == null
				|| pc.getMapId() != npc.getMapId()
				|| pc.isDead()
				|| pc.getCurrentHp() <= 0
				|| pc.isGhost()
				|| pc.isPrivateShop()) {

			return false;
		}

		if (pc.isInvisble()
				&& (npc.getNpcTemplate() == null
						|| !npc.getNpcTemplate()
								.is_agrocoi())) {

			return false;
		}

		return true;
	}

	private static CCreature findBlockedPcAt(
			CMonster npc,
			CCreature currentTarget,
			int x,
			int y,
			long nowMs) {

		final int occupierId =
				COLLISION.getPcOccupier(
						(short) npc.getMapId(),
						x,
						y);

		if (occupierId == 0
				|| occupierId == npc.getId()
				|| occupierId == currentTarget.getId()) {

			return null;
		}

		final CWorldObject obj =
				CWorld.getInstance()
						.findObject(occupierId);

		if (!(obj instanceof User)) {
			return null;
		}

		final User pc =
				(User) obj;

		return isBlockedPlayerCandidate(
				npc,
				pc)
				? pc
				: null;
	}

	private static CCreature findBlockedNpcBodyAt(
			CMonster npc,
			CCreature currentTarget,
			int x,
			int y) {

		final int occupierId =
				COLLISION.getNpcOccupier(
						(short) npc.getMapId(),
						x,
						y);

		if (occupierId == 0
				|| occupierId == npc.getId()
				|| occupierId == currentTarget.getId()) {

			return null;
		}

		final CWorldObject obj =
				CWorld.getInstance()
						.findObject(occupierId);

		if (!(obj instanceof CSummon)
				&& !(obj instanceof CPet)) {

			return null;
		}

		final CCreature blocker =
				(CCreature) obj;

		if (blocker.isDead()
				|| blocker.getCurrentHp() <= 0
				|| blocker.getMapId()
						!= npc.getMapId()) {

			return null;
		}

		return blocker;
	}

	public static boolean queueBlockedRetarget(
			CNPC npc,
			CCreature currentTarget,
			int blockType) {

		if (!(npc instanceof CMonster)
				|| currentTarget == null
				|| currentTarget != npc._target) {
			return false;
		}

		if (blockType != WorldCollisionHash.MOVE_PC
				&& blockType != WorldCollisionHash.MOVE_NPC) {
			return false;
		}

		npc._aiBlockedTargetId = currentTarget.getId();
		npc._aiBlockedType = blockType;
		npc._aiEventFlags |= EVENT_BLOCKED_RETARGET;

		if (DEBUG_BLOCKED_RETARGET) {
			System.out.println(
					"[NPC-BLOCK-EVENT] QUEUE"
					+ " npc=" + npc.getId()
					+ " current=" + currentTarget.getId()
					+ " block=" + blockName(blockType));
		}

		return true;
	}

	public static boolean consumeBlockedRetarget(
			CNPC npc,
			int blockedTargetId,
			int blockType,
			long nowMs) {

		if (!(npc instanceof CMonster)
				|| blockedTargetId == 0) {
			return false;
		}

		if (blockType != WorldCollisionHash.MOVE_PC
				&& blockType != WorldCollisionHash.MOVE_NPC) {
			return false;
		}

		final CCreature current = npc._target;

		if (current == null
				|| current.getId() != blockedTargetId
				|| current.isDead()
				|| current.getCurrentHp() <= 0
				|| current.getMapId() != npc.getMapId()) {
			return false;
		}

		final CMonster monster =
				(CMonster) npc;

		CCreature candidate =
				findActualBlockerCandidate(
						monster,
						current,
						blockType,
						nowMs);

		if (candidate == null) {
			candidate =
					findBlockedRetargetCandidate(
							monster,
							current,
							BLOCKED_RETARGET_RANGE,
							nowMs);
		}

		if (candidate == null) {
			if (DEBUG_BLOCKED_RETARGET) {
				System.out.println(
						"[NPC-BLOCK-EVENT] MISS"
						+ " npc=" + npc.getId()
						+ " current=" + current.getId()
						+ " block=" + blockName(blockType));
			}
			return false;
		}

		npc.GetHateInfoList().EnsureHateInfo(candidate);

		npc._target = candidate;

		if (DEBUG_BLOCKED_RETARGET) {
			System.out.println(
					"[NPC-BLOCK-EVENT] SWITCH"
					+ " npc=" + npc.getId()
					+ " old=" + current.getId()
					+ " new=" + candidate.getId()
					+ " type=" + candidate.getClass().getSimpleName()
					+ " block=" + blockName(blockType));
		}

		return true;
	}

	private static CCreature findActualBlockerCandidate(
			CMonster npc,
			CCreature current,
			int blockType,
			long nowMs) {

		if (npc == null
				|| current == null) {
			return null;
		}

		final int base =
				npc.targetDirection(
						current.getX(),
						current.getY());

		if (base < 0 || base > 7) {
			return null;
		}

		final short mapId =
				(short) npc.getMapId();

		final int sx = npc.getX();
		final int sy = npc.getY();
		final int selfId = npc.getId();

		for (int i = 0; i < BLOCK_ORDER.length; i++) {
			final int heading =
					(base + BLOCK_ORDER[i]) & 7;

			final int x =
					sx + BLOCK_DX[heading];

			final int y =
					sy + BLOCK_DY[heading];

			final int occupierId;

			if (blockType == WorldCollisionHash.MOVE_PC) {
				occupierId =
						COLLISION.getPcOccupier(
								mapId, x, y);
			} else {
				occupierId =
						COLLISION.getNpcOccupier(
								mapId, x, y);
			}

			if (occupierId == 0
					|| occupierId == selfId
					|| occupierId == current.getId()) {
				continue;
			}

			final CWorldObject obj =
					CWorld.getInstance()
							.findObject(occupierId);

			if (!(obj instanceof CCreature)) {
				continue;
			}

			final CCreature blocker =
					(CCreature) obj;

			final boolean eligible =
					isBlockedRetargetCandidate(
							npc,
							blocker,
							nowMs);

			if (DEBUG_BLOCKED_RETARGET) {
				System.out.println(
						"[NPC-BLOCK-EVENT] BLOCKER"
						+ " npc=" + npc.getId()
						+ " current=" + current.getId()
						+ " blocker=" + blocker.getId()
						+ " type="
						+ blocker.getClass().getSimpleName()
						+ " eligible=" + eligible
						+ " block=" + blockName(blockType));
			}

			if (eligible) {
				return blocker;
			}
		}

		return null;
	}

	private static CCreature findBlockedRetargetCandidate(
	        CMonster npc,
	        CCreature current,
	        int range,
	        long nowMs) {

	    if (npc.GetHateInfoListOrEmpty().IsEmpty()) {
	        return null;
	    }

	    final ArrayList<CCreature> cached = HATE_TARGET_BUFFER.get();
        final ArrayList<CCreature> retained = cached.isEmpty() ? cached : new ArrayList<>();
        try {
            npc.GetHateInfoListOrEmpty().CopyCreaturesTo(retained);

	    CCreature best = null;
	    int bestDist = Integer.MAX_VALUE;
	    int bestId = Integer.MAX_VALUE;

	    for (int i = 0, size = retained.size(); i < size; i++) {
	        final CCreature cha = retained.get(i);

	        if (cha == null
	                || cha == current
	                || cha == npc
	                || !isBlockedRetargetCandidate(
	                        npc,
	                        cha,
	                        nowMs)) {
	            continue;
	        }

	        final int dist =
	                npc.getTileLineDistance(cha);

	        if (dist > range) {
	            continue;
	        }

	        final int id = cha.getId();

	        if (dist > bestDist
	                || (dist == bestDist
	                        && id >= bestId)) {
	            continue;
	        }

	        best = cha;
	        bestDist = dist;
	        bestId = id;
	    }

	    if (DEBUG_BLOCKED_RETARGET) {
	        System.out.println(
	                "[NPC-BLOCK-EVENT] RETAINED"
	                + " npc=" + npc.getId()
	                + " current=" + current.getId()
	                + " size=" + retained.size()
	                + " best=" + (best != null ? best.getId() : 0)
	                + " dist=" + (best != null ? bestDist : -1));
	    }

	    return best;
        } finally {
            if (retained == cached && retained.size() > RETAINED_HATE_TARGETS) HATE_TARGET_BUFFER.remove();
            retained.clear();
        }
	}

	private static boolean isBlockedRetargetCandidate(
			CMonster npc,
			CCreature target,
			long nowMs) {

		if (npc == null
				|| target == null
				|| target == npc
				|| target.getMapId() != npc.getMapId()
				|| target.isDead()
				|| target.getCurrentHp() <= 0) {
			return false;
		}

        if (target.isInvisble()
                && (npc.getNpcTemplate() == null
                    || !npc.getNpcTemplate().is_agrocoi())) {
            return false;
        }

		if (target instanceof User) {
			final User pc =
					(User) target;

			if (npc.GetHateInfoListOrEmpty().ContainsCreature(pc)) {
				return true;
			}

			return isPlayerTargetCandidate(
					npc,
					pc,
					nowMs);
		}

		if (target instanceof CSummon
				|| target instanceof CPet) {
			return true;
		}

		if (target instanceof CNPC) {
			return isNpcTargetCandidate(
					npc,
					(CNPC) target);
		}

		return false;
	}

	private static String blockName(final int blockType) {
		if (blockType == WorldCollisionHash.MOVE_PC) {
			return "PC";
		}
		if (blockType == WorldCollisionHash.MOVE_NPC) {
			return "NPC";
		}
		if (blockType == WorldCollisionHash.MOVE_RESERVED) {
			return "RESERVED";
		}
		if (blockType == WorldCollisionHash.MOVE_CLEAR) {
			return "CLEAR";
		}
		return Integer.toString(blockType);
	}

	public static boolean usesEventTargeting(CNPC npc) {
		return npc instanceof CMonster
				|| npc instanceof CGuard
				|| npc instanceof CCastleGuard
				|| npc instanceof CGuardian;
	}

	public static boolean isSightTargetCandidate(
			CNPC npc,
			CCreature target,
			long nowMs) {

		if (npc instanceof CMonster) {
			return isSightTargetCandidate(
					(CMonster) npc,
					target,
					nowMs);
		}

		if (npc instanceof CGuard) {
			return ((CGuard) npc)
					.isSightTargetCandidate(target);
		}

		if (npc instanceof CCastleGuard) {
			return ((CCastleGuard) npc)
					.isSightTargetCandidate(target);
		}

		if (npc instanceof CGuardian) {
			return ((CGuardian) npc)
					.isSightTargetCandidate(target);
		}

		return false;
	}

    public static CNPCEvent CreateHelpEvent(final CNPC helper,
            final CCreature attacker) {
        return CNPCEvent.Create(CNPCEvent.GROUP_LINK, attacker, CNPC.HATE_EVENT_GROUP_LINK,
                helper.npcEventEpoch());
    }

    private static void NotifyHelp(final CNPC helper,
            final CCreature attacker) {
        if (helper == null || attacker == null || helper == attacker
                || helper.isDead() || helper.isDestroyed()
                || helper.getCurrentHp() <= 0 || attacker.isDead()
                || attacker.getCurrentHp() <= 0
                || helper.getMapId() != attacker.getMapId()) return;
        CNPCServer.getInstance().HandleEvent(helper, CreateHelpEvent(helper, attacker));
        helper.onNpcAI();
    }

    public static void OnClanAwareness(final CNPC source,
            final CCreature attacker) {
        if (!CanRequestHelp(source, attacker)) return;
        DispatchClanHelp(source, attacker, 0);
        onPartyAttacked(source, attacker);
    }

    public static void onClanAttacked(final CMonster source,
            final CCreature attacker, final int damage) {
        if (damage <= 0 || !CanRequestHelp(source, attacker)) return;
        DispatchClanHelp(source, attacker, damage);
    }

    private static boolean CanRequestHelp(final CNPC source,
            final CCreature attacker) {
        return source != null && attacker != null && source != attacker
                && !source.isDestroyed() && !source.isDead()
                && source.getCurrentHp() > 0 && !attacker.isDead()
                && attacker.getCurrentHp() > 0
                && source.getMapId() == attacker.getMapId();
    }

    private static void DispatchClanHelp(final CNPC source,
            final CCreature attacker, final int damage) {
        final CNPCClassConst sourceTemplate = source.getNpcTemplate();
        if (sourceTemplate == null) return;
        final int family = sourceTemplate.get_family();
        if (!CClanHelpTable.mayHaveHelper(family)) return;

        final int sx = source.getX();
        final int sy = source.getY();
        final int mapId = source.getMapId();
        final var grid = CWorld.getInstance().getClusterGrid();
        final var nearby = grid.borrowClanHelpers(source, CLAN_HELP_RANGE_TILES, family, damage == 0);
        try {
            for (int i = 0, n = nearby.size(); i < n; i++) {
                final CWorldObject object = nearby.get(i);
                if (!(object instanceof CNPC helper)
                        || !IsClanHelpCandidate(source, sourceTemplate, helper,
                                sx, sy, mapId, damage)) continue;

                if (damage > 0) {
                    helper.setClanHate(attacker, damage);
                    helper.onNpcAI();
                } else {
                    NotifyHelp(helper, attacker);
                }
            }
        } finally {
            grid.releaseNearby(nearby);
        }
    }

    private static boolean IsClanHelpCandidate(final CNPC source,
            final CNPCClassConst sourceTemplate, final CNPC helper,
            final int sx, final int sy, final int mapId, final int damage) {
        if (helper == source || helper.isDestroyed() || helper.isDead()
                || helper.getCurrentHp() <= 0 || helper.getMapId() != mapId
                || !(helper instanceof CMonster
                        || (damage == 0 && helper instanceof CGuardian))) return false;
        final long dx = (long) helper.getX() - sx;
        final long dy = (long) helper.getY() - sy;
        if (damage > 0 ? dx * dx + dy * dy > CLAN_HELP_RANGE_SQ
                : Math.max(Math.abs(dx), Math.abs(dy)) > CLAN_HELP_RANGE_TILES) return false;
        return isClanHelpRelation(sourceTemplate, helper.getNpcTemplate());
    }

    public static void onPartyAttacked(
            final CNPC source,
            final CCreature attacker) {

        if (!CanRequestHelp(source, attacker)) return;

        final CMobGroupInfo group = source.getMobGroupInfo();
        final int groupId = source.getMobGroupId();

        if (group != null) {
            final CWorld world = CWorld.getInstance();
            final var grid = world.getClusterGrid();
            final var terrain = source.getMap();
            final int sx = source.getX(), sy = source.getY(), sourceId = source.getId();
            for (CNPC member : group.getMembersSnapshot()) {
                if (!(member instanceof CMonster helper)
                        || helper == source || helper.getMobGroupInfo() != group
                        || helper.isDead() || helper.isDestroyed() || helper.getCurrentHp() <= 0
                        || !grid.isPublishedScreenNeighbor(terrain, sx, sy, sourceId, helper)
                        || world.findObject(helper.getId()) != helper) continue;
                NotifyHelp(helper, attacker);
            }
            return;
        }
        if (groupId == 0) return;

        final var grid = CWorld.getInstance().getClusterGrid();
        final var nearby = grid.borrowNearby(source, -1);

        try {
            for (int i = 0, size = nearby.size();
                    i < size;
                    i++) {

                final CWorldObject obj =
                        nearby.get(i);

                if (!(obj instanceof CMonster)) {
                    continue;
                }

                final CMonster helper =
                        (CMonster) obj;

                if (helper == source
                        || helper.isDead()
                        || helper.getCurrentHp() <= 0
                        || helper.getMapId()
                                != source.getMapId()
                        || helper.isDestroyed()
                        || helper.getMobGroupId() != groupId) {
                    continue;
                }

                NotifyHelp(helper, attacker);
            }

        } finally {
            grid.releaseNearby(nearby);
        }
    }

    private static boolean isClanHelpRelation(
            final CNPCClassConst source,
            final CNPCClassConst helper) {

        if (source == null || helper == null) {
            return false;
        }

        final int family =
                source.get_family();

        return family > 0
                && helper.get_family() == family
                && helper.get_agrofamily() > 0;
    }

    public static int retailClanHelpRangeWorld() {
        return RETAIL_CLAN_HELP_RANGE_WORLD;
    }

    private static final int CLOAK_FOCUS_RADIUS = 4;

    public static void onPlayerInvisibility(User pc) {
        if (pc != null) pc.clearCloakInvisibility();
        notifyPlayerInvisibility(pc, false);
    }

    public static void onPlayerCloakInvisibility(User pc) {
        notifyPlayerInvisibility(pc, true);
    }

    private static void notifyPlayerInvisibility(User pc, boolean cloak) {
        if (pc == null || !pc.isInvisble()) return;
        var nearby = pc.borrowKnownObjects();
        try {
            for (int i = 0; i < nearby.size(); i++) {
                if (!(nearby.get(i) instanceof CMonster monster)
                        || monster.isDead() || monster.isDestroyed()
                        || monster.getMap() != pc.getMap()) continue;
                if (monster.getTarget() == pc) {
                    CNPCServer.getInstance().HandleEvent(monster, CreateInvisibilityEvent(monster, pc));
                } else if (cloak) {
                    postCloakFocus(monster, pc);
                }
            }
        } finally {
            pc.releaseKnownObjects(nearby);
        }
    }

    public static void onCloakedPlayerWalk(User pc) {
        var nearby = pc.borrowKnownObjects();
        try {
            for (int i = 0; i < nearby.size(); i++) {
                if (nearby.get(i) instanceof CMonster monster) postCloakFocus(monster, pc);
            }
        } finally {
            pc.releaseKnownObjects(nearby);
        }
    }

    private static void postCloakFocus(CMonster monster, User pc) {
        final CCreature target = monster.getTarget();
        if (target == null || target == pc || !isCloakFocusCandidate(monster, pc)) return;
        CNPCServer.getInstance().HandleEvent(monster,
                CreateCloakFocusEvent(monster, pc));
    }

    static boolean isCloakFocusCandidate(CMonster npc, User pc) {
        if (!pc.isCloakInvisible() || pc.isGhost() || pc.isPrivateShop() || pc.isLogoutStarted()
                || pc.isDead() || pc.getCurrentHp() <= 0 || pc.get_teleport()
                || npc.isDead() || npc.isDestroyed() || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE) return false;
        final CMap terrain = npc.getMap();
        if (pc.getMap() != terrain) return false;
        final long from = npc.publishedTileOn(terrain);
        final long to = pc.publishedTileOn(terrain);
        if (from == CWorldObject.NO_PUBLISHED_TILE || to == CWorldObject.NO_PUBLISHED_TILE) return false;
        final int sx = CWorldObject.tileX(from), sy = CWorldObject.tileY(from);
        final int tx = CWorldObject.tileX(to), ty = CWorldObject.tileY(to);
        if (Math.max(Math.abs(sx - tx), Math.abs(sy - ty)) > CLOAK_FOCUS_RADIUS
                || !Point.isInScreen(sx, sy, tx, ty)) return false;
        final CWorld world = CWorld.getInstance();
        return world.findObject(pc.getId()) == pc && world.findObject(npc.getId()) == npc
                && terrain.isRayTraceable(sx, sy, tx, ty);
    }

	public static void onPlayerVisibilityRestored(final User pc) {
        if (pc == null || pc.isInvisble()) return;
        pc.clearCloakInvisibility();
        if (pc.isGmInvis() || pc.isGhost() || pc.isDead()
                || pc.isPrivateShop() || pc.getCurrentHp() <= 0) return;

        final var nearby = pc.borrowKnownObjects();
        try {
            for (int i = 0, size = nearby.size(); i < size; i++) {
                if (!(nearby.get(i) instanceof CMonster monster)
                        || monster.isDestroyed() || monster.isDead()
                        || monster.getCurrentHp() <= 0 || monster.getMapId() != pc.getMapId()
                        || !isMonsterOnPlayerScreen(monster, pc)) continue;
                if (CDesirePQ.hasCloakFocus(monster, pc)) {
                    CNPCServer.getInstance().HandleEvent(monster,
                            CreateCloakFocusEvent(monster, pc));
                }
                onSeePlayer(monster, pc);
            }
        } finally {
            pc.releaseKnownObjects(nearby);
        }
    }

    public static User findInvisibilityRetarget(final CMonster monster, final CCreature oldTarget) {
        if (monster == null || oldTarget == null) return null;

        final CWorld world = CWorld.getInstance();
        final var players = world.borrowVisiblePlayerFast(monster);
        try {
            User best = null;
            int bestDist = Integer.MAX_VALUE;
            int bestId = Integer.MAX_VALUE;
            for (int i = 0, size = players.size(); i < size; i++) {
                final User pc = players.get(i);
                if (pc == null || pc == oldTarget || pc.getMapId() != monster.getMapId()
                        || pc.isDead() || pc.getCurrentHp() <= 0 || pc.isInvisble()
                        || pc.isGhost() || pc.isPrivateShop() || !monster.isInScreen(pc)) continue;

                final int dist = monster.getTileLineDistance(pc);
                final int id = pc.getId();
                if (dist < bestDist || (dist == bestDist && id < bestId)) {
                    best = pc;
                    bestDist = dist;
                    bestId = id;
                }
            }
            return best;
        } finally {
            world.releaseVisiblePlayerFast(players);
        }
    }

	public static void onSeePlayer(
			CMonster npc,
			User pc) {

		if (npc == null || pc == null) {
			return;
		}

        if (pc.isCloakInvisible()) postCloakFocus(npc, pc);
        if (!isMonsterOnPlayerScreen(npc, pc)) return;

		final CNPCClassConst template = npc.getNpcTemplate();
		if (template == null) {
			return;
		}

		if (!template.is_agro()
				&& !isPlayerTargetCandidate(npc, pc,
						System.currentTimeMillis())) {
			return;
		}

		seeCreature(npc, pc);
	}

    public static void retryKnownAggression(
            CMonster monster, User pc, boolean enteredScreen) {
        if (canRetryAggression(monster)
                && (enteredScreen || (monster.getNpcTemplate().is_agro() && !monster.hasPendingHate()))
                && isKnownAggressionCandidate(monster, pc, System.currentTimeMillis())) {
            monster.seeCreature(pc);
        }
    }

    public static void onAggressiveMonsterReturned(CMonster monster) {
        if (!canRetryAggression(monster) || !monster.getNpcTemplate().is_agro()) return;
        final CWorld world = CWorld.getInstance();
        final int radius = Point.monsterSightRadius(Config.PC_RECOGNIZE_RANGE);
        final var observers = world.borrowVisiblePlayerFast(monster, radius);
        try {
            final long now = System.currentTimeMillis();
            User preferred = null;
            for (int i = 0, size = observers.size(); i < size; i++) {
                final User player = observers.get(i);
                if (isKnownAggressionCandidate(monster, player, now)
                        && isBetterSightTarget(monster, player, preferred)) {
                    preferred = player;
                }
            }
            if (preferred != null) monster.seeCreature(preferred);
        } finally {
            world.releaseVisiblePlayerFast(observers);
        }
    }

    public static void resumePendingSight(CMonster monster) {
        if (!monster.hasPendingHate() || monster.aiEngineIsRunning()
                || !canRetryAggression(monster) || monster.isDeathProcessing()) return;
        monster.onNpcAI();
        CNPCServer.getInstance().wake(monster);
    }

    private static boolean canRetryAggression(CMonster monster) {
        return monster.getTarget() == null && !monster.isDead() && !monster.isDestroyed()
                && monster.getCurrentHp() > 0 && monster.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                && !dMoveTo.isReturningHome(monster);
    }

    private static boolean isKnownAggressionCandidate(CMonster monster, User pc, long now) {
        return !pc.get_teleport() && isMonsterOnPlayerScreen(monster, pc)
                && isPlayerTargetCandidate(monster, pc, now);
    }

    private static boolean isMonsterOnPlayerScreen(CMonster monster, User pc) {
        if (pc.isLogoutStarted() || !pc.knownsObject(monster)) return false;
        final CMap terrain = pc.getMap();
        final long playerTile = pc.publishedTileOn(terrain);
        final long monsterTile = monster.publishedTileOn(terrain);
        return playerTile != CWorldObject.NO_PUBLISHED_TILE && monsterTile != CWorldObject.NO_PUBLISHED_TILE
                && Point.isInMonsterSight(CWorldObject.tileX(playerTile), CWorldObject.tileY(playerTile),
                        CWorldObject.tileX(monsterTile), CWorldObject.tileY(monsterTile),
                        Config.PC_RECOGNIZE_RANGE)
                && pc.canSeeObject(monster);
    }

	public static void onNpcWorldEvent(CNPC moved) {
		if (moved == null
				|| moved.isDead()
				|| moved.getCurrentHp() <= 0) {
			return;
		}

		final boolean relationEvent =
				needsNpcRelationEvent(moved);

		final boolean guardEvent =
				moved.getMapId() == 1708
				&& (moved instanceof CGuard
						|| moved instanceof CMonster);

		if (!relationEvent && !guardEvent) {
			return;
		}

		final var grid = CWorld.getInstance().getClusterGrid();
		final var nearby = grid.borrowNearby(moved, -1);

		try {
			for (int i = 0, size = nearby.size(); i < size; i++) {
				final CWorldObject obj = nearby.get(i);

				if (obj == null
						|| obj == moved
						|| !(obj instanceof CNPC)) {
					continue;
				}

				final CNPC other =
						(CNPC) obj;

				if (other.getMapId() != moved.getMapId()) {
					continue;
				}

				if (guardEvent) {
					if (moved instanceof CGuard
							&& other instanceof CMonster) {

						final CGuard guard =
								(CGuard) moved;

						if (guard._target == null) {
							guard.seeCreature(
									(CMonster) other);
						}

					} else if (moved instanceof CMonster
							&& other instanceof CGuard) {

						final CGuard guard =
								(CGuard) other;

						if (guard._target == null) {
							guard.seeCreature(
									(CMonster) moved);
						}
					}
				}

				if (!relationEvent
						|| !needsNpcRelationEvent(other)
						|| other.isDead()
						|| other.getCurrentHp() <= 0) {
					continue;
				}

				if (moved instanceof CMonster) {
					final CMonster attacker =
							(CMonster) moved;

					if (isNpcTargetCandidate(attacker, other)) {
						attacker.seeCreature(other);
					}
				}

				if (other instanceof CMonster) {
					final CMonster attacker =
							(CMonster) other;

					if (isNpcTargetCandidate(attacker, moved)) {
						attacker.seeCreature(moved);
					}
				}
			}
		} finally {
			grid.releaseNearby(nearby);
		}
	}

	public static boolean isNpcTargetCandidate(
			CMonster npc,
			CNPC target) {

		if (npc == null || target == null || npc == target) {
			return false;
		}
		if (npc.getMapId() != target.getMapId()
				|| target.isDead()
				|| target.getCurrentHp() <= 0) {
			return false;
		}

        final int relation = relationOf(npc.getNpcId());
        final int otherId = target.getNpcId();
        if (relation > 0) return otherId == relation;
        if (relation >= TARGET_ONLY || !opposingFaction(relation, otherId)) return false;
        if (relation == F_GATE_A) return target instanceof CMonster || target instanceof CScarecrow;
        return target instanceof CMonster monster && monster.getHiddenStatus() == 0;
    }

	public static boolean isSightTargetCandidate(
			CMonster npc,
			CCreature target,
			long nowMs) {

		if (target instanceof User) {
			final User pc = (User) target;
			return isMonsterOnPlayerScreen(npc, pc) && isPlayerTargetCandidate(npc, pc, nowMs);
		}

		if (target instanceof CNPC) {
			return isNpcTargetCandidate(
					npc,
					(CNPC) target);
		}

		return false;
	}

	public static boolean isBetterSightTarget(
			CMonster npc,
			CCreature candidate,
			CCreature current) {

		if (candidate == null) {
			return false;
		}
		if (current == null) {
			return true;
		}
		if (candidate == current) {
			return false;
		}

		final boolean candidateNpc = candidate instanceof CNPC;
		final boolean currentNpc = current instanceof CNPC;

		if (candidateNpc != currentNpc) {
			return candidateNpc;
		}

		if (candidateNpc) {
            final int relation = relationOf(npc.getNpcId());
            final int cr = npcTargetRank(relation, (CNPC) candidate);
            final int rr = npcTargetRank(relation, (CNPC) current);
			if (cr != rr) {
				return cr > rr;
			}
		} else if (candidate instanceof User
				&& current instanceof User) {
			final User a = (User) candidate;
			final User b = (User) current;
			final int al = a.getLawful();
			final int bl = b.getLawful();

			if (PREFER_CHAOS
					&& (al < 0 || bl < 0)
					&& al != bl) {
				return al < bl;
			}
		}

		final int ad = npc.getTileLineDistance(candidate);
		final int bd = npc.getTileLineDistance(current);
		return ad < bd;
	}

    private static int npcTargetRank(int relation, CNPC target) {
        if (relation > 0) return target.getNpcId() == relation ? 3 : 0;
        if (relation >= TARGET_ONLY || !opposingFaction(relation, target.getNpcId())) return 0;
        return relation == F_GATE_A ? 2 : 1;
    }

    public static CNPC findNpcTarget(CMonster npc) {
        final int relation = relationOf(npc.getNpcId());
        if (relation == NONE || relation == TARGET_ONLY) return null;
        final var grid = CWorld.getInstance().getClusterGrid();
        final var nearby = grid.borrowNearby(npc, -1);
        try {
            for (int i = 0, size = nearby.size(); i < size; i++) {
                final CWorldObject obj = nearby.get(i);
                if (!(obj instanceof CMonster) && !(obj instanceof CScarecrow)) continue;
                final CNPC target = (CNPC) obj;
                if (target.isDead()) continue;
                final int otherId = target.getNpcTemplate().get_npcId();
                if (relation > 0) {
                    if (otherId == relation) return target;
                    continue;
                }
                if (!opposingFaction(relation, otherId)) continue;
                if (relation == F_GATE_A
                        || target instanceof CMonster monster && monster.getHiddenStatus() == 0) return target;
            }
            return null;
        } finally {
            grid.releaseNearby(nearby);
        }
    }

	public static boolean isPlayerTargetCandidate(
			CMonster npc,
			User pc,
			long now) {

		if (npc == null || pc == null) {
			return false;
		}

		if (npc.getMap().getBaseMapId() == 1936) {
			return false;
		}

		if (pc.getMapId() != npc.getMapId()
				|| pc.getCurrentHp() <= 0
				|| pc.isDead()
				|| pc.isGhost()
				|| pc.isPrivateShop()) {
			return false;
		}

		final CNPCClassConst t = npc.getNpcTemplate();
		if (t == null || (pc.isInvisble() && !t.is_agrocoi())) {
			return false;
		}

		final int mapId = npc.getMapId();
		final boolean specialMap =
				mapId == 88
				|| mapId == 98
				|| mapId == 92
				|| mapId == 91
				|| mapId == 95;

		final int karma = t.getKarma();
		final int npcId = t.get_npcId();

		final boolean agro = t.is_agro();
        if (agro) {
            final int movementRadius = npc.getMovementDistance();
            if (movementRadius > 0
                    && Math.max(Math.abs(npc.getX() - npc.getHomeX()),
                            Math.abs(npc.getY() - npc.getHomeY())) > movementRadius) {
                return false;
            }
        }
		final boolean agrososc = t.is_agrososc();
		final boolean agrocoi = t.is_agrocoi();

		final int gfx1 = t.is_agrogfxid1();
		final int gfx2 = t.is_agrogfxid2();

		final boolean noAgroRule =
				!agro
				&& !agrososc
				&& gfx1 < 0
				&& gfx2 < 0;

		final boolean bypassAgroRule =
				specialMap
				&& (!pc.isInvisble() || agrocoi);

		if (!bypassAgroRule) {
			if ((karma < 0 && pc.GetKarmaLevel() >= 1)
					|| (karma > 0 && pc.GetKarmaLevel() <= -1)) {
				return false;
			}

			final int sprite = pc.getCurrentSpriteId();

			if ((sprite == 6034 && karma < 0)
					|| (sprite == 6035
							&& (karma > 0
									|| npcId == 46070
									|| npcId == 46072))) {
				return false;
			}

			if (noAgroRule) {
				if (pc.getLawful() >= -1000) {
					return false;
				}
			} else {
				if (pc.isInvisble() && !agrocoi) {
					return false;
				}

				boolean targetable =
						pc.hasSkillEffect(CSkillId.SHAPE_CHANGE)
						? agrososc
						: agro;

				if (!targetable) {
					targetable = matchClassGfx(gfx1, sprite);
				}

				if (!targetable) {
					targetable = matchClassGfx(gfx2, sprite);
				}

				if (!targetable) {
					return false;
				}
			}
		}

		return true;
	}

	private static final int GUARD_HELP_RANGE = 12;
	private static final int GUARD_HELP_RANGE_SQ =
	        GUARD_HELP_RANGE * GUARD_HELP_RANGE;

	public static void onGuardAttacked(
	        final CNPC source,
	        final CCreature attacker) {

	    if (source == null
	            || attacker == null
	            || source.isDead()
	            || source.getCurrentHp() <= 0) {
	        return;
	    }

	    final boolean townGuard =
	            source instanceof CGuard;

	    final boolean castleGuard =
	            source instanceof CCastleGuard;

	    if (!townGuard && !castleGuard) {
	        return;
	    }

	    final var grid = CWorld.getInstance().getClusterGrid();
	    final var nearby = grid.borrowNearby(source, GUARD_HELP_RANGE);

	    try {
	        final int sx = source.getX();
	        final int sy = source.getY();
	        final int mapId = source.getMapId();
	        for (int i = 0, size = nearby.size();
	                i < size;
	                i++) {

	            final CWorldObject obj = nearby.get(i);

	            if (!(obj instanceof CNPC)
	                    || obj == source) {
	                continue;
	            }

	            if (townGuard) {
	                if (!(obj instanceof CGuard)) {
	                    continue;
	                }
	            } else {
	                if (!(obj instanceof CCastleGuard)) {
	                    continue;
	                }
	            }

	            final CNPC helper =
	                    (CNPC) obj;

	            if (helper.isDead()
	                    || helper.getCurrentHp() <= 0
	                    || helper.getMapId() != mapId) {
	                continue;
	            }

	            final int dx = helper.getX() - sx;
	            final int dy = helper.getY() - sy;

	            if ((long) dx * dx + (long) dy * dy
	                    > GUARD_HELP_RANGE_SQ) {
	                continue;
	            }

	            helper.setHate(attacker, 1);
	            helper.onNpcAI();
	        }
	    } finally {
	        grid.releaseNearby(nearby);
	    }
	}

	private static boolean matchClassGfx(
			int gfx,
			int sprite) {

		if (gfx < 0) {
			return false;
		}

		if (gfx < CLASS_GFX.length) {
			return CLASS_GFX[gfx][0] == sprite
					|| CLASS_GFX[gfx][1] == sprite;
		}

		return gfx == sprite;
	}

}
