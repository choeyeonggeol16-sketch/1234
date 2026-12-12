package l1j.server.server.model.npc.ai;

import java.util.ArrayList;

import gnu.trove.map.hash.TIntIntHashMap;

import l1j.server.Config;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CScarecrow;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.npc.spawn.group.CMobGroupInfo;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.model.npc.ai.action.CNpcGetItemAction;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.model.map.CMap;
import l1j.server.server.types.Point;

public final class NpcEventFactory {

    public static CNPCEvent CreateSeeCreatureEvent(CNPC npc, CCreature creature) {
        return CNPCEvent.Create(creature, CNPC.HATE_EVENT_SIGHT, npc.npcEventEpoch());
    }

    public static CNPCEvent CreateAttackedEvent(CNPC npc, CCreature creature, int damage) {
        return CNPCEvent.Create(creature, CNPC.HATE_EVENT_ATTACKED_TAG
                | Math.min(damage, CNPC.HATE_EVENT_DAMAGE_VALUE_MASK), npc.npcEventEpoch());
    }

    public static CNPCEvent CreateClanAttackedEvent(CNPC npc, CCreature creature, int damage) {
        return CNPCEvent.Create(creature, CNPC.HATE_EVENT_CLAN_TAG
                | Math.min(damage, CNPC.HATE_EVENT_DAMAGE_VALUE_MASK), npc.npcEventEpoch());
    }

    public static CNPCEvent CreateHateEvent(CNPC npc, CCreature creature, int hate) {
        return CNPCEvent.Create(creature, hate, npc.npcEventEpoch());
    }

    public static CNPCEvent CreateInvisibilityEvent(CNPC npc, CCreature creature) {
        return CNPCEvent.Create(creature, CNPC.HATE_EVENT_INVISIBILITY, npc.npcEventEpoch());
    }

    /** L1 flying-monster requests reuse the existing pooled NPC inbox. */
    public static void requestAirFood(final CNPC npc) {
        if (!CNpcGetItemAction.canSearchFromAir(npc)) return;
        postAirEvent(npc, npc, CNPC.HATE_EVENT_AIR_FOOD);
    }

    public static void requestAirLanding(final CNPC npc, final User pc) {
        if (npc == null || pc == null || npc.isDead() || npc.isDestroyed()
                || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                || npc.getMapId() != pc.getMapId()) return;
        // Existing pooled landing event now also covers the underground state.
        postAirEvent(npc, pc, CNPC.HATE_EVENT_AIR_LAND);
    }

    public static void requestHide(final CMonster npc, final int event) {
        if (npc == null || npc.isDead() || npc.isDestroyed()
                || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE
                || event < CNPC.HATE_EVENT_HIDE_SINK
                || event > CNPC.HATE_EVENT_HIDE_DRAGON_FLY) return;
        postAirEvent(npc, npc, event);
    }

    private static void postAirEvent(final CNPC npc, final CCreature source,
            final int event) {
        CNPCServer.getInstance().HandleEvent(npc,
                CNPCEvent.Create(source, event, npc.npcEventEpoch()));
        if (!npc.aiEngineIsRunning()) npc.onNpcAI();
    }

    /*
     * owner-side primitive AI events.
     * 객체 event를 만들지 않고 CNPC field에 coalesce한다.
     */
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

    /* 테스트 끝나면 false. 길막 사건 자체만 찍으므로 tick spam은 없다. */
    private static final boolean DEBUG_BLOCKED_RETARGET = false;

	private static final boolean PREFER_CHAOS = true;

	private static final int[][] CLASS_GFX = {
			{ 0, 1 },
			{ 48, 61 },
			{ 37, 138 },
			{ 734, 1186 },
			{ 2786, 2796 }
	};

	private static final int F_NONE       = 0;
	private static final int F_PRIEST     = 1;
	private static final int F_BALROG     = 2;
	private static final int F_ISLE_GUARD = 3;
	private static final int F_ISLE_MON   = 4;
	private static final int F_GATE_A     = 5;

	/*
	 * Integer boxing 제거.
	 * 존재하지 않는 key의 기본값 0 == F_NONE.
	 */
	private static final TIntIntHashMap FACTION = new TIntIntHashMap(64);

	private static final TIntIntHashMap DUEL = new TIntIntHashMap(16);

	private static final TIntIntHashMap IMMEDIATE = new TIntIntHashMap(32);

	/*
	 * NPC↔NPC relation event fast gate.
	 * 일반 몬스터는 이 map에 없으므로 이동/스폰 때 주변 NPC query 자체를 하지 않는다.
	 */
	private static final TIntIntHashMap NPC_RELATION = new TIntIntHashMap(96);


	/*
	 * NpcAiTicker worker별로 사실상 하나씩 생성되어 계속 재사용.
	 * 조회할 때마다 ArrayList 만드는 GC 제거.
	 */
    private static final int RETAINED_HATE_TARGETS = 512;
    private static final ThreadLocal<ArrayList<CCreature>> HATE_TARGET_BUFFER = ThreadLocal.withInitial(() -> new ArrayList<>(16));

    private static final int RETAIL_CLAN_HELP_RANGE_WORLD = 500;
    private static final int CLAN_HELP_RANGE_TILES = 12;
    private static final int CLAN_HELP_RANGE_SQ =
            CLAN_HELP_RANGE_TILES * CLAN_HELP_RANGE_TILES;


	static {
		setFaction(F_PRIEST,
				45570, 45571, 45582, 45587, 45605, 45685);

		setFaction(F_BALROG,
				45391, 45450, 45482, 45569,
				45579, 45315, 45647);

		setFaction(F_ISLE_GUARD,
				7310130, 7310131, 7310132, 7310133);

		setFactionRange(F_ISLE_MON, 5000119, 5000126);
		setFactionRange(F_GATE_A, 5100000, 5100016);

		setDuel(50000004, 50000003);
		setDuel(50000006, 50000007);

		setDuel(50000008, 50000009);
		setDuel(50000009, 50000008);

		setDuel(50000010, 50000011);
		setDuel(50000011, 50000010);

		setDuel(50000012, 50000013);
		setDuel(50000013, 50000012);

		setDuel(50000014, 50000015);
		setDuel(50000015, 50000014);

		for (int id = 7200008; id <= 7200020; id++) {
			setImmediate(id, 7200003);
		}

		setImmediate(14905, 7200003);
		setImmediate(14907, 7200003);
	}


	private NpcEventFactory() {
	}


	private static void setFaction(int faction, int... ids) {
		for (int id : ids) {
			FACTION.put(id, faction);
			NPC_RELATION.put(id, 1);
		}
	}


	private static void setFactionRange(
			int faction,
			int from,
			int to) {

		for (int id = from; id <= to; id++) {
			FACTION.put(id, faction);
			NPC_RELATION.put(id, 1);
		}
	}


	private static void setDuel(int npcId, int targetId) {
		DUEL.put(npcId, targetId);
		NPC_RELATION.put(npcId, 1);
		NPC_RELATION.put(targetId, 1);
	}

	private static void setImmediate(int npcId, int targetId) {
		IMMEDIATE.put(npcId, targetId);
		NPC_RELATION.put(npcId, 1);
		NPC_RELATION.put(targetId, 1);
	}

	public static boolean needsNpcRelationEvent(CNPC npc) {
		return npc != null
				&& npc.getNpcTemplate() != null
				&& NPC_RELATION.containsKey(npc.getNpcId());
	}

	private static int factionOf(int npcId) {
		return FACTION.get(npcId);
	}


	private static int specialTargetId(int npcId) {
		int target = IMMEDIATE.get(npcId);

		if (target == 0) {
			target = DUEL.get(npcId);
		}

		return target;
	}



	public static void seeCreature(
			CNPC npc,
			CCreature creature) {

		if (npc == null || creature == null) {
			return;
		}

		npc.seeCreature(creature);
	}

	/**
	 * 실제 movement lane을 몸으로 막은 PC/Pet/Summon/Companion을 찾는다.
	 *
	 * 이건 일반 타겟 검색이 아니다. 실제 occupancy body-block 예외만 처리한다.
	 * 반환된 대상은 다음 DesirePQ arbitration에서 우선되도록 승격한다.
	 */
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

        // A physical body can be unattackable (notably an invisible pet,
        // summon, or companion).  Only register it as hate if the identical
        // target-validation path accepted the ATTACK desire.
        if (!CDesirePQ.promotePhysicalBlocker(
                npc, blocker, nowMs)) {
            return null;
        }
        npc.GetHateInfoList().EnsureHateInfo(blocker);
        return blocker;
	}

	/**
	 * 길이 막혔을 때 기존 DesirePQ에 없던 '뒤의 PC'도 인식한다.
	 *
	 * world scan은 하지 않는다. 이미 이 NPC가 알고 있는 object만 한 번 순회한다.
	 * PC만 대상이며 GM/GM-invis/ghost/shop/dead/invisible-not-detectable은 제외한다.
	 */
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
			//	|| pc.isGm()
			//	|| pc.isGmInvis()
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
				&& !(obj instanceof CCompanion)) {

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

	/**
	 * MOVE_TO_TARGET이 실제 creature body에 막혔다는 사건만 기록한다.
	 *
	 * 여기서는 target/hate를 변경하지 않는다.
	 * producer는 AI owner의 MOVE action이므로 별도 queue/object가 필요 없다.
	 */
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

	/**
	 * CNpcAI owner-side consume.
	 *
	 * old target이 아직 그대로일 때만 blocked-retarget을 적용한다.
	 * stale event가 새 hate target을 덮어쓰지 않게 target id를 검증한다.
	 */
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

		/*
		 * 1순위:
		 * 실제로 지금 진행을 막고 있는 body를 collision occupancy에서 직접 찾는다.
		 * 길막 사건인데 주변 knownObjects를 다시 뒤지는 게 아니라,
		 * 사건의 원인 객체를 먼저 AI 판단 대상으로 올린다.
		 */
		CCreature candidate =
				findActualBlockerCandidate(
						monster,
						current,
						blockType,
						nowMs);

		/*
		 * 실제 blocker가 공격 불가 대상이면 기존 retained/known 후보에서
		 * 가까운 대체 타겟을 한 번 더 찾는다.
		 */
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

	/**
	 * 예전에 CMoveToTargetAction 안에 있던 blocked retarget 후보 판정을
	 * AI 판단 영역으로 이동한 것.
	 *
	 * 현재 target은 제외하고 PC/Pet/Summon/Companion 중
	 * range 안의 가장 가까운 visible 후보를 고른다.
	 *
	 * world scan 없음. knownObjects 1회 순회.
	 */
	/**
	 * 실제 길막 body를 우선 찾는다.
	 *
	 * MOVE_PC  -> TileOccupancy의 PC occupier id
	 * MOVE_NPC -> TileOccupancyNpc의 NPC occupier id
	 *
	 * 현재 target 방향을 우선으로 8방향 bounded probe.
	 * 객체/컬렉션 생성 없음.
	 */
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

	/**
	 * blocker 자체가 공격 불가였을 때의 fallback.
	 *
	 * Monster는 이미 SEE_CREATURE owner drain에서 공격 가능한 후보를
	 * 헤이트 목록에 0 값으로 남아 있다.
	 *
	 * 따라서 BLOCKED_RETARGET에서 knownObjects를 다시 뒤지지 않는다.
	 * 현재 target만 제외하고 retained target 후보 중 가장 가까운 visible 대상을 고른다.
	 */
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

	/**
	 * BLOCKED_RETARGET 전용 공격 가능 판정.
	 *
	 * PC:
	 * - 이미 hate 후보면 허용
	 * - 아니면 기존 player sight 규칙 통과 시 허용
	 *
	 * Pet/Summon/Companion:
	 * - 실제 body blocker면 살아있는 개체를 허용
	 *
	 * 일반 NPC:
	 * - faction/duel/immediate 등 기존 NPC 적대 규칙을 그대로 사용
	 */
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

        // Retained hate is not a bypass around visibility.  An invisible
        // target may remain in hate after it disappears, but cannot become
        // a new blocked-retarget choice without the monster's COI detection.
        if (target.isInvisble()
                && (npc.getNpcTemplate() == null
                    || !npc.getNpcTemplate().is_agrocoi())) {
            return false;
        }

		if (target instanceof User) {
			final User pc =
					(User) target;

//			if (pc.isGm()
//					|| pc.isGhost()
//					|| pc.isGmInvis()
//					|| pc.isPrivateShop()) {
//				return false;
//			}

			if (npc.GetHateInfoListOrEmpty().ContainsCreature(pc)) {
				return true;
			}

			return isPlayerTargetCandidate(
					npc,
					pc,
					nowMs);
		}

		if (target instanceof CSummon
				|| target instanceof CCompanion) {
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


	/**
	 * searchTarget polling을 제거한 NPC 종류.
	 * 다음 subclass를 event-only로 옮길 때 여기만 추가하면 CNpcAI도 같이 따라간다.
	 */
	public static boolean usesEventTargeting(CNPC npc) {
		return npc instanceof CMonster
				|| npc instanceof CGuard
				|| npc instanceof CCastleGuard
				|| npc instanceof CGuardian;
	}

	/**
	 * SEE_CREATURE owner-side 공통 후보 판정.
	 */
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
        return CNPCEvent.Create(attacker, CNPC.HATE_EVENT_GROUP_LINK,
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

    /** L1 MP damage and guardian awareness keep their non-damage assist contract. */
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

        // Legacy ID-only links have no group object; retain the original query.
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

                /*
                 * Preserve existing L1 group-link contract as a separate
                 * zero-hate awareness event.  No CLAN_ATTACKED multiplier.
                 */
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

    /** Only a confirmed walk in an active cloak revisits already known nearby NPCs. */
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
                CNPCEvent.Create(pc, CNPC.HATE_EVENT_CLOAK_FOCUS, monster.npcEventEpoch()));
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

	/**
	 * Re-issue the one-shot SEE event only when invisibility really ends.
	 * Existing AOI known-object membership does not call onPerceive() twice.
	 * No periodic scan or off-owner NPC state mutation is introduced.
	 */
	public static void onPlayerVisibilityRestored(final User pc) {
        if (pc == null || pc.isInvisble()) return;
        pc.clearCloakInvisibility();
        if (pc.isGmInvis() || pc.isGhost() || pc.isDead()
                || pc.isPrivateShop() || pc.getCurrentHp() <= 0) return;

		for (CWorldObject obj : pc.getKnownObjects()) {
			if (!(obj instanceof CMonster)) {
				continue;
			}
			final CMonster monster = (CMonster) obj;
			if (monster.isDestroyed() || monster.isDead()
					|| monster.getCurrentHp() <= 0
					|| monster.getMapId() != pc.getMapId()
					|| !monster.isInScreen(pc)) {
				continue;
			}
            if (CDesirePQ.hasCloakFocus(monster, pc)) {
                CNPCServer.getInstance().HandleEvent(monster,
                        CNPCEvent.Create(pc, CNPC.HATE_EVENT_CLOAK_FOCUS, monster.npcEventEpoch()));
            }
			onSeePlayer(monster, pc);
		}
	}

	public static User findInvisibilityRetarget(
			final CMonster monster,
			final CCreature oldTarget) {

		if (monster == null || oldTarget == null) {
			return null;
		}

		User best = null;
		int bestDist = Integer.MAX_VALUE;
		int bestId = Integer.MAX_VALUE;

		for (User pc : CWorld.getInstance().getVisiblePlayerFast(monster)) {
			if (pc == null || pc == oldTarget) {
				continue;
			}

			if (pc.getMapId() != monster.getMapId()
					|| pc.isDead()
					|| pc.getCurrentHp() <= 0
					|| pc.isInvisble()
					|| pc.isGhost()
					|| pc.isPrivateShop()
					|| !monster.isInScreen(pc)) {
				continue;
			}

			final int dist = monster.getTileLineDistance(pc);
			final int id = pc.getId();
			if (dist < bestDist || (dist == bestDist && id < bestId)) {
				best = pc;
				bestDist = dist;
				bestId = id;
			}
		}

		return best;
	}

	/**
	 * Player -> Monster SeeCreature event.
	 * 이미 AOI가 건네준 단일 PC만 판정한다. 주변 player scan 없음.
	 */
	public static void onSeePlayer(
			CMonster npc,
			User pc) {

		if (npc == null || pc == null) {
			return;
		}

        if (pc.isCloakInvisible()) postCloakFocus(npc, pc);
        if (!isMonsterOnPlayerScreen(npc, pc)) return;

		/*
		 * Most ordinary monsters enter warrior_aggressive::SEE_CREATURE only
		 * when their DB aggro flag is set. Other legacy L1 aggro conditions
		 * (shape, sprite, chaotic player or a special map) remain exceptions.
		 * Evaluate those rules before dropping the one-shot AOI event.
		 */
		final CNPCClassConst template = npc.getNpcTemplate();
		if (template == null) {
			return;
		}

		// Ordinary passive monsters still do not start pre-emptive attacks.
		// Their exceptional L1 rules (shape/class/chaotic/map) must not be
		// suppressed before the owner-side sight candidate check, however.
		if (!template.is_agro()
				&& !isPlayerTargetCandidate(npc, pc,
						System.currentTimeMillis())) {
			return;
		}

		seeCreature(npc, pc);
	}

    /** A known monster can cross the player's screen boundary inside the wider AOI. */
    public static void retryKnownAggression(
            CMonster monster, User pc, boolean enteredScreen) {
        if (canRetryAggression(monster)
                && (enteredScreen || (monster.getNpcTemplate().is_agro() && !monster.hasPendingHate()))
                && isKnownAggressionCandidate(monster, pc, System.currentTimeMillis())) {
            monster.seeCreature(pc);
        }
    }

    /** The return action drops combat events. Reacquire a still-visible player once it retires. */
    public static void onAggressiveMonsterReturned(CMonster monster) {
        if (!canRetryAggression(monster) || !monster.getNpcTemplate().is_agro()) return;
        final CWorld world = CWorld.getInstance();
        final int recognizeRange = Config.PC_RECOGNIZE_RANGE;
        final int radius = recognizeRange < 0 ? Point.SCREEN_RADIUS
                : Math.min(recognizeRange, Point.SCREEN_RADIUS);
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
                && Point.isInScreen(CWorldObject.tileX(playerTile), CWorldObject.tileY(playerTile),
                        CWorldObject.tileX(monsterTile), CWorldObject.tileY(monsterTile))
                && pc.canSeeObject(monster);
    }

	/**
	 * NPC spawn/move event.
	 *
	 * 일반 NPC/몬스터는 NPC_RELATION fast gate에서 즉시 끝난다.
	 * 실제 주변 query는 faction/duel/immediate 관계에 참가하는 소수 NPC만 수행한다.
	 * 양방향을 한 번에 검사하므로 moved가 공격자든 피공격자든 관계를 놓치지 않는다.
	 */
	public static void onNpcWorldEvent(CNPC moved) {
		if (moved == null
				|| moved.isDead()
				|| moved.getCurrentHp() <= 0) {
			return;
		}

		final boolean relationEvent =
				needsNpcRelationEvent(moved);

		/*
		 * L1GuardInstance의 기존 searchTarget()은 map 1708에서
		 * L1MonsterInstance만 찾았다.
		 *
		 * 이제 guard/monster의 spawn/move world event에서만
		 * 주변 관계를 확인한다.
		 */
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

				/*
				 * Guard ↔ Monster SeeCreature.
				 *
				 * 외부/world thread에서는 target을 직접 바꾸지 않는다.
				 * seeCreature() -> CNPCEvent -> AI owner에서 반영한다.
				 */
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

				/*
				 * 아래는 기존 Monster faction/duel/immediate 관계.
				 */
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

	/** 단일 NPC candidate 판정. 주변 검색 없음. */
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

		final int myId = npc.getNpcId();
		final int otherId = target.getNpcId();
		final int want = specialTargetId(myId);

		/* IMMEDIATE / DUEL은 기존 searchTarget과 동일하게 최우선 exclusive target. */
		if (want != 0) {
			return otherId == want;
		}

		final int myFaction = factionOf(myId);
		if (myFaction == F_NONE) {
			return false;
		}

		final int otherFaction = factionOf(otherId);
		if (otherFaction == F_NONE || otherFaction == myFaction) {
			return false;
		}

		/* GATE_A는 Scarecrow 포함 기존 규칙을 그대로 허용. */
		if (myFaction == F_GATE_A) {
			return target instanceof CMonster
					|| target instanceof CScarecrow;
		}

		/* 일반 faction enemy는 Monster만. */
		if (!(target instanceof CMonster)) {
			return false;
		}

		return ((CMonster) target).getHiddenStatus() == 0;
	}

	/** owner drain에서 SEE sentinel을 검증할 때 사용. */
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

	/**
	 * zero-hate SeeCreature 후보끼리만 비교한다.
	 * 실제 hate가 생긴 target은 CNpcAI에서 이 비교 자체를 하지 않는다.
	 */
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

		/* 기존 searchTarget(): NPC target을 PC보다 먼저 찾았다. */
		if (candidateNpc != currentNpc) {
			return candidateNpc;
		}

		if (candidateNpc) {
			final int cr = npcTargetRank(npc, (CNPC) candidate);
			final int rr = npcTargetRank(npc, (CNPC) current);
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

	private static int npcTargetRank(
			CMonster npc,
			CNPC target) {

		final int want = specialTargetId(npc.getNpcId());
		if (want != 0) {
			return target.getNpcId() == want ? 3 : 0;
		}

		final int myFaction = factionOf(npc.getNpcId());
		if (myFaction == F_NONE) {
			return 0;
		}

		final int otherFaction = factionOf(target.getNpcId());
		if (otherFaction == F_NONE || otherFaction == myFaction) {
			return 0;
		}

		return myFaction == F_GATE_A ? 2 : 1;
	}

	/*
	 * 특수 타겟 + 진영 적대를 주변 NPC 1회 스캔으로 처리.
	 * 우선순위:
	 * 1. IMMEDIATE / DUEL
	 * 2. GATE_A 적대
	 * 3. 일반 진영 적대
	 */
	public static CNPC findNpcTarget(CMonster npc) {
		final int myId = npc.getNpcId();
		final int want = specialTargetId(myId);
		final int myFaction = factionOf(myId);

		final boolean gateScan =
				myFaction == F_GATE_A;

		final boolean factionScan =
				myFaction != F_NONE;

		if (want == 0 && !gateScan && !factionScan) {
			return null;
		}

		final var grid = CWorld.getInstance().getClusterGrid();
		final var nearby = grid.borrowNearby(npc, -1);

		CMonster factionTarget = null;

		try {
			for (int i = 0, size = nearby.size(); i < size; i++) {
				final CWorldObject obj = nearby.get(i);

				if (!(obj instanceof CMonster)
						&& !(obj instanceof CScarecrow)) {
					continue;
				}

				final CNPC target =
						(CNPC) obj;

				if (target.isDead()) {
					continue;
				}

				final int otherId =
						target.getNpcTemplate().get_npcId();

				if (want != 0 && otherId == want) {
					return target;
				}

				if (gateScan) {
					final int otherFaction =
							factionOf(otherId);

					if (otherFaction != F_NONE
							&& otherFaction != myFaction) {

						return target;
					}
				}

				/*
				 * 일반 faction enemy는 Monster만 가능.
				 */
				if (!(target instanceof CMonster)) {
					continue;
				}

				final CMonster mon =
						(CMonster) target;

				if (mon.getHiddenStatus() != 0) {
					continue;
				}

				final int otherFaction =
						factionOf(otherId);

				if (otherFaction != F_NONE
						&& otherFaction != myFaction
						&& factionTarget == null) {
					factionTarget = mon;
				}
			}

			return factionTarget;

		} finally {
			grid.releaseNearby(nearby);
		}
	}



	/**
	 * SeeCreature 전용 단일 PC 판정.
	 *
	 * 주변을 검색하지 않는다.
	 * onPerceive()로 이미 들어온 PC 한 명만 기존 선공 규칙으로 검사한다.
	 *
	 * 중요:
	 * - 헤이트 목록과 현재 대상은 여기서 바꾸지 않는다.
	 * - 외부 thread에서 호출되어도 NPC owner state를 직접 변경하지 않는다.
	 * - 실제 target 반영은 setHate() -> CNpcAI owner drain에서 수행한다.
	 */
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
//				|| pc.isGm()
//				|| pc.isGmInvis()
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

	            /*
	             * 마을 경비는 마을 경비끼리,
	             * 성 경비는 성 경비끼리만 지원.
	             */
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

	            /*
	             * 직접 _target 수정 금지.
	             * helper AI owner에게 공격자 hate event만 전달.
	             */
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
