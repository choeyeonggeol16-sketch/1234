package l1j.server.server.model.Instance;

import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PlaySupport2019;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;

import l1j.server.Config;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.item.drop.DropItemTable;
import l1j.server.server.model.item.drop.ItemDropStruct;
import l1j.server.server.templates.CNPCClassConst.DropDefinition;
import l1j.server.server.datatables.AutoLoot;
import l1j.server.server.model.npc.spawn.boss.CBossNpcMakerDB;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.item.drop.CContributeData;
import l1j.server.server.model.npc.chat.NpcChatTable;
import l1j.server.server.model.npc.chat.NpcChatSchedule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.HateInfoList;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.npc.spawn.group.CMobGroupInfo;
import l1j.server.server.model.npc.ai.action.CSkillAction2;
import l1j.server.server.model.npc.ai.TimerData;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.dungeon.tower.bosscontroller.CDominanceSpawn;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.TileOccupancy.TileOccupancyNpc;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.action.CAttackAction.AttackTargetDataType;
import l1j.server.server.model.npc.dialog.CNpcTalkData;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.effect.action.realize.OnEffectThread;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_ExplosionNoti;
import l1j.server.server.model.network.core.sc.packet.SC_MoveChar;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.ActionSpriteMapper;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CNPCEvent;
import l1j.server.server.model.npc.ai.CItemDigest;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.ai.CNpcItemUse;
import l1j.server.server.model.npc.ai.CItemRefine;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.teleport.CTeleporter;
import l1j.server.server.model.npc.ai.CNpcSpecialAction;
import l1j.server.server.model.npc.ai.action.CNpcAI;
import l1j.server.server.model.npc.ai.action.CNpcController;
import l1j.server.server.model.npc.ai.action.CNpcGetItemAction;
import l1j.server.server.model.npc.ai.action.CNpcMoveAction;
import l1j.server.server.model.npc.ai.action.SetMoving;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.model.npc.chat.CNpcChat;
import l1j.server.server.types.Point;

public class CNPC extends CCreature {
	
	private static final long serialVersionUID = 1L;

    // NPC AI uses stateless action executors. Keep the attack data on the
    // creature, rather than allocating a PC-style controller for every NPC.
    private static final AtomicReferenceFieldUpdater<CNPC, AttackTargetDataType> NPC_TARGET_DATA =
            AtomicReferenceFieldUpdater.newUpdater(CNPC.class, AttackTargetDataType.class, "m_TargetData");
    private transient volatile AttackTargetDataType m_TargetData;

    public final AttackTargetDataType GetAttackTargetData() {
        AttackTargetDataType data = m_TargetData;
        if (data == null) {
            // Allocate combat scratch on first attack, including after deserialization.
            data = new AttackTargetDataType();
            if (!NPC_TARGET_DATA.compareAndSet(this, null, data)) data = m_TargetData;
        }
        return data;
    }

    public static final int HIDDEN_STATUS_NONE = 0;
    public static final int HIDDEN_STATUS_SINK = 1;
    public static final int HIDDEN_STATUS_FLY = 2;

    public static final int CHAT_TIMING_APPEARANCE = 0;
    public static final int CHAT_TIMING_DEAD = 1;
    public static final int CHAT_TIMING_HIDE = 2;
    public static final int CHAT_TIMING_GAME_TIME = 3;

    /** CNPCEvent 내부 SeeCreature sentinel. 실제 hate 값으로 사용하지 않는다. */
    public static final int HATE_EVENT_SIGHT = Integer.MIN_VALUE;
    public static final int HATE_EVENT_INVISIBILITY = Integer.MIN_VALUE + 1;
    public static final int HATE_EVENT_GROUP_LINK = Integer.MIN_VALUE + 2;
    public static final int HATE_EVENT_AIR_FOOD = Integer.MIN_VALUE + 3;
    public static final int HATE_EVENT_AIR_LAND = Integer.MIN_VALUE + 4;
    public static final int HATE_EVENT_HIDE_SINK = Integer.MIN_VALUE + 5;
    public static final int HATE_EVENT_HIDE_ANTHARAS = Integer.MIN_VALUE + 6;
    public static final int HATE_EVENT_HIDE_FLY = Integer.MIN_VALUE + 7;
    public static final int HATE_EVENT_HIDE_DRAGON_FLY = Integer.MIN_VALUE + 8;
    public static final int HATE_EVENT_CLOAK_FOCUS = Integer.MIN_VALUE + 9;

    /*
     * ATTACKED / CLAN_ATTACKED도 pooled CNPCEvent를 그대로 사용한다.
     * 0x7D = direct ATTACKED, 0x7E = CLAN_ATTACKED, 하위 24bit = damage.
     * 일반 hate 값과 이벤트 입력을 섞지 않는다.
     */
    public static final int HATE_EVENT_DAMAGE_TAG_MASK = 0xFF000000;
    public static final int HATE_EVENT_DAMAGE_VALUE_MASK = 0x00FFFFFF;
    public static final int HATE_EVENT_ATTACKED_TAG = 0x7D000000;
    public static final int HATE_EVENT_CLAN_TAG = 0x7E000000;


    private static final int SEADUN_SHIP_ARRIVAL_Y = 32811;

    /** 지정 구역 이탈 시 귀환시키는 NPC (45912~45916) */
    private static final int RETURN_GUARD_ID_MIN = 45912;
    private static final int RETURN_GUARD_ID_MAX = 45916;

    /** 귀환 구역: 말성 인근 (맵 4) */
    private static final int RETURN_ZONE_MAP_ID = 4;
    private static final int RETURN_ZONE_MIN_X = 32591;
    private static final int RETURN_ZONE_MAX_X = 32644;
    private static final int RETURN_ZONE_MIN_Y = 32643;
    private static final int RETURN_ZONE_MAX_Y = 32688;


    private static final int[] DIR_DX = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] DIR_DY = {-1, -1, 0, 1, 1, 1, 0, -1};

    private CNPCClassConst _npcTemplate;
    private int m_nTemplateAttackBonus;
    private volatile CNpcMaker _spawn;
    private long _spawnEpoch;

    private int _spawnNumber;
    private int _petcost;

    /** NPC별 최소 몬스터 스킬 runtime. 정의/실행 객체는 소유하지 않는다. */
    public long _mobSkillSleepTime;
    public int[] _mobSkillUseCount;

    public boolean firstFound = true;

    private int _drainedMana = 0;

    private static final long REST_INDEFINITELY = Long.MIN_VALUE;
    private static final long DIALOG_REST_NANOS = 10_000_000_000L;
    private static final AtomicLongFieldUpdater<CNPC> REST_UNTIL =
            AtomicLongFieldUpdater.newUpdater(CNPC.class, "_restUntilNanos");
    private volatile long _restUntilNanos;
    private boolean _isResurrect;

    public int _randomMoveDistance = 0;
    public int _randomMoveDirection = 0;

    /** dMoveAround random destination adapter. 0/0 means no active random destination. */
    public int _desireMoveAroundTargetX = 0;
    public int _desireMoveAroundTargetY = 0;

    private boolean _aiRunning = false;
    private boolean _actived = false;
    private boolean _firstAttack = false;
    private long _sleep_time;
    private static final AtomicReferenceFieldUpdater<CNPC, HateInfoList> HATE_LIST =
            AtomicReferenceFieldUpdater.newUpdater(CNPC.class, HateInfoList.class, "hateList");
    private volatile HateInfoList hateList;
    
    private volatile CInventory _inventory;
    // A transferred or disposed inventory must never be recreated by a late reader.
    private volatile boolean inventoryRetired;
	
	public volatile CCreature _target = null;
    public volatile User _master = null;
    private volatile boolean _deathProcessing = false;
    // Only reward-bearing deaths publish their existing worker task here.
    // The existing coalesced NPC wake delivers it after the final hate batch.
    private volatile Runnable _deathSettlement;
    // Allocated lazily for dialogue. The NPC monitor protects schedule changes.
    private volatile NpcChatSchedule _npcChats;
    private static final int TIMER_CORPSE_DELETE = 0x434F5250;
    private static final int TIMER_EXPLOSION_NOTICE = 0x4558504C;
    public static final int TIMER_TIMED_DELETE = 0x54444C54;
    private int _corpseTimerGeneration;
    private int _corpseQueuedGeneration;
    private volatile boolean _corpseDeleteStarted;
    // Group leader succession/deletion can publish from a different owner.
    // Existing packet/AI readers must observe both metadata updates.
    private volatile CMobGroupInfo _mobGroupInfo = null;
    private volatile int _mobGroupId = 0;
    private int _formationIndex = -1;
    private int num; /* 버경 관련 */




    /** 이 몹이 다음 경로탐색을 시도 가능해지는 시각 (경로 실패 시 설정) */
    public long _pathRetryAfter = 0L;
    public  int _stuckCount = 0;
    public volatile long _nextAllowedTickMs = 0L;

    public volatile byte _aiAction = CNpcController.ACTION_THINK;

    public volatile byte _pendingAiAction = CNpcController.ACTION_NONE;

    public byte _moveCollision = 0;
    public byte _moveSide = -1;
    public byte _moveHeading = -1;
    public int _moveTargetId = 0;
    /** Last observed target XY packed as unsigned-16 X/Y; teleport rebase only. */
    public int _moveTargetPos = 0;
    public int _moveContactX = 0;
    public int _moveContactY = 0;

    /*
     * L1 lattice projection of the active CalcMidDest arrival point.
     * Native moves continuously toward an FVector arrival.  Keeping the
     * snapped arrival explicitly prevents timer-based whole-tile overshoot.
     */
    public int _moveSegmentX = 0;
    public int _moveSegmentY = 0;

    // Flat movement Action payload. One actor owns its current movement
    // intent; no shared direct-map slot or per-actor helper allocation.
    public long _actionMoveKey;
    public long _actionMoveAnchorPos;
    public long _actionMoveGoalPos;
    public long _actionMovePassingUntil;
    public long _actionMovePreviousOrigin;
    public long _actionMoveWaitUntil;
    public int _actionMoveAnchorId;
    public byte _actionMoveKind;
    public byte _actionMoveNoProgress;
    public byte _actionMoveRejectedMeleeMask;
    public byte _actionMoveWaitReason;

    // L1 2-D container identity and target identity for native relative chase.
    public int _relativeTargetId = 0;
    public int _relativeMapId = -1;

    public int _waitTargetId = 0;
    public int _waitDistance = 0;
    public byte _waitPendingAction = CNpcController.ACTION_NONE;

    public long _scriptMoveGoalXY;
    public volatile int _scriptMoveTargetId;
    public int _scriptMoveStopDistance;
    public int _scriptMoveMapId = -1;
    // Only explicitly configured patrols allocate this owner-local cursor.
    public transient l1j.server.server.model.npc.ai.CSuperPoint.MoveSuperPointContext _moveSuperPointContext;

    /*
     * Native dPAttack() consecutive path-find failure counter.
     * Shared path-fail flag false => reset to 0.
     * Shared path-fail flag true => ++; fail when count > 30.
     */
    public int _pathFindFailCount = 0;
    public int _ncAttackLeaderTargetId;

    private static final AtomicIntegerFieldUpdater<CNPC> AI_WAKE_QUEUED =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_aiWakeQueued");
    private static final AtomicIntegerFieldUpdater<CNPC> AI_REGISTER_QUEUED =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_aiRegisterQueued");
    private static final AtomicIntegerFieldUpdater<CNPC> AI_UNREGISTER_QUEUED =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_aiUnregisterQueued");

    private static final AtomicIntegerFieldUpdater<CNPC> NPC_ACTION_GENERATION =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcActionTimerGeneration");

    private static final AtomicReferenceFieldUpdater<CNPC, CCreature> NPC_CHASE_RETARGET =
            AtomicReferenceFieldUpdater.newUpdater(
                    CNPC.class, CCreature.class, "_npcChaseRetarget");

    private volatile int _aiRegisterQueued;
    private volatile int _aiUnregisterQueued;
    private volatile int _aiWakeQueued; 
    private volatile int _npcActionTimerGeneration;
    /** 1 while CIO owns the next action deadline. External AI wake must not bypass it. */
    private volatile int _npcActionCadenceOwned;
    // Emergency owner handoff uses the already coalesced AI wake ticket.
    // These primitives are allocated with the NPC, never per queued event.
    private volatile int _npcActionDeferredCancel;
    // ARM only: duplicate requests may coalesce without changing skill edits.
    // The existing NPC owner wake ticket delivers this when event leases are full.
    /** Bounded, non-blocking skill admission for callers that handle overload.
     * A false result leaves the requested mutation unapplied; no side effects
     * should be committed by the caller before admission succeeds.
     */
    public final boolean trySetSkillEffect(int skillId, int timeMillis) {
        return CIOThreadCallback.getInstance().trySubmitNpcSkillSet(this, skillId, timeMillis);
    }

    public final boolean tryRemoveSkillEffect(int skillId, boolean stop) {
        return CIOThreadCallback.getInstance().trySubmitNpcSkillRemove(this, skillId, stop);
    }

    public final boolean tryClearSkillEffect() {
        return CIOThreadCallback.getInstance().trySubmitNpcSkillClear(this);
    }

    public final boolean tryReplaceSkillEffect(int skillId, int timeMillis) {
        return CIOThreadCallback.getInstance().trySubmitNpcSkillReplace(this, skillId, timeMillis);
    }

    // Retired-NPC effect cleanup uses the existing coalesced owner wake,
    // not a bounded skill command lease. One primitive flag per NPC.
    private volatile int _npcSkillDeferredDestroyClear;
    private static final AtomicIntegerFieldUpdater<CNPC> NPC_SKILL_DESTROY_CLEAR =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcSkillDeferredDestroyClear");

    private volatile int _npcSkillHeartbeatDeferredArm;
    // One active skill-expiry generation per NPC. Expiries are dispatched
    // through the existing coalesced owner wake without renting a corpse event.
    private volatile int _npcSkillHeartbeatDeferredTick;
    private static final AtomicIntegerFieldUpdater<CNPC> NPC_SKILL_HEARTBEAT_DEFERRED_TICK =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcSkillHeartbeatDeferredTick");
    private static final AtomicIntegerFieldUpdater<CNPC> NPC_SKILL_HEARTBEAT_DEFERRED_ARM =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcSkillHeartbeatDeferredArm");
    private volatile int _npcActionAdmissionCancelEpoch;
    private static final AtomicIntegerFieldUpdater<CNPC> NPC_ACTION_ADMISSION_EPOCH =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcActionAdmissionCancelEpoch");
    private static final AtomicIntegerFieldUpdater<CNPC> NPC_ACTION_DEFERRED_CANCEL =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_npcActionDeferredCancel");
    private long _npcActionDeferredDue;
    private volatile int _npcActionDeferredGeneration;
    // Action cadence belongs to CNPCServer's existing per-NPC owner wheel.
    // Only the NPC owner thread writes these two primitive fields.
    private long _npcControllerDueMs;
    private int _npcControllerDueGeneration;

    public final void npcControllerArm(long dueMs, int generation) {
        _npcControllerDueGeneration = generation;
        _npcControllerDueMs = dueMs;
    }

    public final void npcControllerDisarm() {
        _npcControllerDueMs = 0L;
    }

    public final long npcControllerDeadlineMs() {
        return _npcControllerDueMs;
    }

    public final int npcControllerDueGeneration() {
        return _npcControllerDueGeneration;
    }

    private volatile CCreature _npcChaseRetarget;
    /** 외부 event가 owner에게 action 재선택을 요청하는 coalesced hint. */
    private volatile int _aiThinkRequested;

    /*
     * owner-side primitive AI event state.
     * 현재는 MOVE body-block -> blocked retarget 사건만 사용한다.
     */
    public int _aiEventFlags;
    public int _aiBlockedTargetId;
    public int _aiBlockedType;
    private volatile long _timedDeleteDeadlineMs;
    private volatile int _timedDeleteGeneration;
    private long _aiEngineDeadlineMs;
    private int _aiEngineWheelBucket = -1;
    private CNPC _aiEngineWheelPrev;
    private CNPC _aiEngineWheelNext;

    // NPC-local recovery deadlines share the existing intrusive owner wheel.
    private volatile long _regenSmartId;
    private volatile long _nextHprAt;
    private volatile long _nextMprAt;

    public CNPC(CNPCClassConst template) {
        setStatus(0);
        setMoveSpeed(0);
        setDead(false);
        setRespawn(false);

        if (template != null) CopyFrom(template);
    }

    @Override
    public boolean isParalyzed() {
        return super.isParalyzed() || CCreatureSkillMod.HasNpcControl(this);
    }

    private String Spawn_Location;

    public String getSpawnLocation() {// 하딘 시스템
        return Spawn_Location;
    }

    public void setSpawnLocation(String st) {
        Spawn_Location = st;
    }

    private double calcRandomVal(int seed, int ranval, double rate) {
        return rate * (ranval - seed);
    }

    // NPC prototype data is shared; only per-creature values are copied.
    // Also used for morphs and the deferred pet/summon/companion construction.
    protected final void CopyFrom(CNPCClassConst template) {
        if (template == null) throw new IllegalArgumentException("Missing NPC template");
        final CNPCClassConst previous = _npcTemplate;
        _npcTemplate = template;

        setName(template.get_name());
        setNameId(template.get_nameid());
        final int baseLevel = template.get_level();
        final int configuredRandomLevel = template.get_randomlevel();
        // Some legacy rows store a nonzero upper bound below their base level.
        final int span = configuredRandomLevel > 0 && configuredRandomLevel > baseLevel
                ? configuredRandomLevel - baseLevel : 0;
        final int rolled = span > 0 ? GameRandom.nextInt(span + 1) : 0;
        final double rate = span > 0 ? (double) rolled / span : 0D;
        final int level = baseLevel + rolled;
        setLevel(level);
        int ac = template.get_ac();
        if (template.get_randomac() != 0) {
            ac = (int) (ac + calcRandomVal(ac, template.get_randomac(), rate));
        }
        int bonus = span;
        CopyBaseParameters(ac, template.get_str() + bonus,
                template.get_con() + bonus, template.get_dex() + bonus,
                template.get_int() + bonus, template.get_wis() + bonus,
                template.get_mr() + bonus);
        SetStatCha(template.get_cha());
        SetTemplateAttackBonus(bonus * 2);
        int hp = template.get_hp();
        if (template.get_randomhp() != 0) {
            hp = (int) (hp + calcRandomVal(hp, template.get_randomhp(), rate));
        }
        setMaxHp(hp);
        setCurrentHp(getMaxHp());

        int mp = template.get_mp();
        if (template.get_randommp() != 0) {
            mp = (int) (mp + calcRandomVal(mp, template.get_randommp(), rate));
        }
        setMaxMp(mp);
        setCurrentMp(mp);
        SetDefaultParameters(template, configuredRandomLevel == 0 ? 0 : level, rate);
        if (previous != null && previous.get_npcId() != template.get_npcId()) {
            if (this instanceof CMonster)
                CNpcSpecialAction.OnTransform(this, previous.get_npcId(), template.get_npcId());
            requestTimedChatRefresh();
        }
    }

    // Initialize the NPC-specific defaults after the common creature parameters.
    private void SetDefaultParameters(CNPCClassConst template, int randomlevel, double rate) {
        setAgro(template.is_agro());
        setAgrocoi(template.is_agrocoi());
        setAgrososc(template.is_agrososc());
        setCurrentSprite(template.get_gfxid());
        if (template.get_randomexp() == 0) {
            setExp(template.get_exp());
        } else {
            setExp(template.get_randomexp() + randomlevel);
        }
        int lawful = template.get_lawful();
        if (template.get_randomlawful() != 0) {
            lawful = (int) (lawful + calcRandomVal(lawful, template.get_randomlawful(), rate));
        }
        setLawful(lawful);
        setTempLawful(lawful);
        setPickupItem(template.is_picupitem());
        setKarma(template.getKarma());
        setLightSize(template.getLightSize());

        CSkillAction2.resetRuntime(this);
    }

    // Replace only the template's own contribution; other modifiers survive.
    private void SetTemplateAttackBonus(int value) {
        final int delta = value - m_nTemplateAttackBonus;
        if (delta == 0) return;
        m_nTemplateAttackBonus = value;
        addHitup(delta);
        addDmgup(delta);
    }

    private static final VarHandle CASTING_SKILL;
    static {
        try {
            CASTING_SKILL = MethodHandles.lookup().findVarHandle(CNPC.class, "castingSkill", boolean.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
    private volatile boolean castingSkill;

    public final boolean isCastingSkill() {
        return castingSkill;
    }

    public boolean tryBeginCast() {
        return CASTING_SKILL.compareAndSet(this, false, true);
    }

    public void endCast() {
        castingSkill = false;
        CNPCServer.getInstance().wake(this);
    }

    protected synchronized void startAI() {
        if (_destroyed || isDead() || getCurrentHp() <= 0 || _aiRunning) return;
        final long now = System.currentTimeMillis();

        setAiRunning(true);
        _aiAction = CNpcController.ACTION_THINK;
        _pendingAiAction = CNpcController.ACTION_NONE;
        _aiEventFlags = 0;
        _aiBlockedTargetId = 0;
        _aiBlockedType = 0;
        _nextAllowedTickMs = now + 1000L;
        _aiEngineDeadlineMs = _nextAllowedTickMs;
        CNPCServer.getInstance().register(this);
    }

    public boolean mobTeleport() {
        return dMoveTo.ReturnStartPoint(this);
    }

    public void TimerExpired(int timerId, int generation) {
        if (timerId == TIMER_EXPLOSION_NOTICE) {
            tickExplosionTime(generation);
            return;
        }
        if (timerId != TIMER_TIMED_DELETE || _destroyed || _timedDeleteGeneration != generation) {
            return;
        }
        final long deadlineMs = _timedDeleteDeadlineMs;
        if (deadlineMs <= 0L || System.currentTimeMillis() < deadlineMs) {
            return;
        }
        _timedDeleteDeadlineMs = 0L;
        final long smartId = CWorld.getInstance().smartIdOf(this);
        if (smartId != 0L && CWorld.getInstance().findObjectBySmartId(smartId) == this) {
            deleteMe();
        }
    }

    /** A deferred timer may outlive this life. Check each state under its
     * own monitor, without acquiring the digest lock under the NPC lock. */
    public final boolean isPendingNpcTimer(int timerId, int generation) {
        if (timerId == TIMER_CORPSE_DELETE) {
            synchronized (this) {
                return generation == _corpseTimerGeneration && (generation & 1) != 0
                        && _corpseQueuedGeneration != generation && !_corpseDeleteStarted
                        && !_destroyed && isDead() && !_deathProcessing;
            }
        }
        if (timerId != CItemDigest.TIMER_DIGEST) return false;
        final CItemDigest digest = _itemDigest;
        return digest != null && digest.isArmed(generation);
    }

    public final boolean handleCorpseDeleteTimer(int timerId, int generation) {
        if (timerId != TIMER_CORPSE_DELETE) {
            return false;
        }

        synchronized (this) {
            if (generation != _corpseTimerGeneration || (generation & 1) == 0
                    || !isDead() || _destroyed || _corpseDeleteStarted) {
                return true;
            }
            if (_corpseQueuedGeneration == generation) {
                return true;
            }

            final long smartId = CWorld.getInstance().smartIdOf(this);
            if (smartId == 0L) {
                return true;
            }

            _corpseQueuedGeneration = generation;
            if (CNPCServer.getInstance().enqueueCorpse(this, generation, smartId)) {
                return true;
            }
            _corpseQueuedGeneration = 0;
        }

        CIOThreadCallback.getInstance().scheduleNpcTimer(
                this, TIMER_CORPSE_DELETE, generation, 250L);
        return true;
    }

    public final void processCorpseDelete(int generation, long smartId) {
        synchronized (this) {
            if (_corpseQueuedGeneration != generation
                    || generation != _corpseTimerGeneration
                    || (generation & 1) == 0 || !isDead()
                    || _destroyed || _corpseDeleteStarted
                    || CWorld.getInstance().findObjectBySmartId(smartId) != this) {
                return;
            }

            _corpseQueuedGeneration = 0;
            ++_corpseTimerGeneration;
            _corpseDeleteStarted = true;
        }

        try {
            deleteMe();
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    public final boolean HasSpecialAction() {
        return CNpcSpecialAction.HasSpecialAction(this);
    }

    public final void ExecuteSpecialAction() {
        CNpcSpecialAction.Execute(this);
    }

    public void onItemUse() {}

    final void useSummonItems() {
        if (!isActived()) {
            useItem(CNpcItemUse.USEITEM_HASTE, 100);
        }
        if (getCurrentHp() * 100 / getMaxHp() < 40) {
            useItem(CNpcItemUse.USEITEM_HEAL, 100);
        }
    }

    final void receiveSummonItem(CItem item) {
        if (getNpcTemplate().get_digestitem() > 0) {
            setDigestItem(item);
        }
        CNpcItemUse.OnGetItem(this, item.getItem().getItemId());
    }

 //   public void searchTarget() {}

    /** Scripted AI gate; companion/servant types retain their own override. */
    public boolean checkCondition() {
        return CNpcSpecialAction.CheckCondition(this);
    }

    public void checkTarget() {
        if (this instanceof CMonster monster && CDesirePQ.refreshCloakFocus(monster)
                && _target != null) return;
        while (true) {
            if (isValidTarget(_target)) {
                return;
            }

            if (_target != null) {
                if (isTemporaryLinkedSightLoss(_target)) {
                    clearTargetReferenceOnly();
                    return;
                }

                // checkTarget() can run in CIO preflight while MOVE_AROUND
                // owns the current action. Discarding a dead/stale enemy must
                // not reset the ongoing 3..6-tile walk or its 6-second rest.
                // Explicit tagertClear()/allTargetClear() retain their normal
                // full action-reset contract outside this validation path.
                if (_aiAction == CNpcController.ACTION_MOVE_AROUND_NATIVE
                        && this instanceof CMonster) {
                    CDesirePQ.removeAttack((CMonster) this, _target);
                    GetHateInfoListOrEmpty().RemoveByCreature(_target);
                    _target = null;
                } else {
                    tagertClear();
                    if (_target != null) return; // A temporary cloak action restored its original.
                }
            }

            if (GetHateInfoListOrEmpty().IsEmpty()) {
                return;
            }

            _target = GetHateInfoListOrEmpty().GetMaxElement();
        }
    }

    private boolean isTemporaryLinkedSightLoss(
            final CCreature target) {

        if (target == null) {
            return false;
        }
        if (this instanceof CMonster
                && CDesirePQ.isActive(
                        (CMonster) this)) {
            return false;
        }

        return NpcEventFactory.usesEventTargeting(this)
                && target.getMapId() == getMapId()
                && !target.isDead()
                && target.getCurrentHp() > 0
                && GetHateInfoListOrEmpty().ContainsNonPositiveHate(target)
                && !isInScreen(target);
    }

    private void clearTargetReferenceOnly() {
        _target = null;
        clearNativeMoveState();
        _aiEventFlags = 0;
        _aiBlockedTargetId = 0;
        _aiBlockedType = 0;
        _pendingAiAction =
                CNpcController.ACTION_NONE;
        _aiAction =
                CNpcController.ACTION_THINK;
    }

    /**
     * 타겟 유효성 판정 
     */
    private boolean isValidTarget(CCreature t) {
        if (t == null) return false;
        if (t.getMapId() != getMapId()) return false;
        if (t.isDead()) return false;
        if (t.getCurrentHp() <= 0) return false;

        if (!(this instanceof CMonster
                && CDesirePQ.isActive(
                        (CMonster) this))
                && NpcEventFactory.usesEventTargeting(this)
                && GetHateInfoListOrEmpty().ContainsNonPositiveHate(t)
                && !isInScreen(t)) {

            return false;
        }

        if (!canSeeCombatTarget(t)) {
            return false;
        }

        if (t instanceof CSummon
                && ((CSummon) t).isDestroyed()) {
            return false;
        }


        if (t instanceof CPet
                && ((CPet) t).isDestroyed()) {
            return false;
        }

        return true;
    }

    public final boolean canSeeCombatTarget(CCreature target) {
        if (this instanceof CMonster monster && target instanceof User pc
                && CDesirePQ.hasCloakFocus(monster, pc)) return CDesirePQ.isCloakFocus(monster, pc);
        return !target.isInvisble() || getNpcTemplate().is_agrocoi();
    }

    /**
     * 타겟 action용 virtual hook.
     * subclass override 계약은 유지하고 기본 dispatch만 Controller로 넘긴다.
     */
    public void onTarget() {
        setActived(true);
        _targetItem = null;

        final CCreature target = _target;
        if (target == null) {
            CNpcController.think(this);
            return;
        }

        if (CCreatureSkillMod.IsAsleep(this)
                && getTileLineDistance(target) > 1) {
            if (_target == target) {
                tagertClear();
            }
            return;
        }

        if (isNoTargetNpc()) {
            if (_target == target) {
                tagertClear();
            }
            return;
        }
        CNpcController.executeTargetAction(this, target);
    }

    private boolean isNoTargetNpc() {
        final int id = getNpcId();
        return id >= 7320012 && id <= 7320017;
    }
    

    protected void onDeath(CCreature lastAttacker) {
    }

    /** Common once-per-life death transition. Subtypes retain their own
     * animation, tile, inventory, reward and corpse policies.
     */
    protected final synchronized boolean Die() {
        if (_destroyed || _corpseDeleteStarted || isDead() || _deathProcessing) return false;
        setDeathProcessing(true);
        setCurrentHp(0);
        setDead(true);
        cancelDigestItems();
        return true;
    }

    /**
     * Normal monster death: caller owns the NPC monitor. Publish the terminal
     * state and invalidate the old action immediately, without entering chat,
     * digest or scheduler cleanup before the death animation.
     * Other NPC subclasses and scripted removal keep Die().
     */
    protected final boolean BeginMonsterDeathTransition() {
        assert Thread.holdsLock(this);
        if (_destroyed || _corpseDeleteStarted || isDead() || _deathProcessing) return false;
        _deathProcessing = true;
        setCurrentHp(0);
        // CMonster.setDead(true) delegates directly to this base state.
        // Its pending-party-drop guard applies only to resurrection.
        super.setDead(true);
        setAiRunning(false);
        return true;
    }

    /** Finish normal monster cleanup on the settlement worker before rewards. */
    protected final void CompleteMonsterDeathTransition() {
        synchronized (this) {
            if (_destroyed || !isDead() || !_deathProcessing) return;
            CleanupDeadNpc(true, false);
        }
        // Digest owns another monitor. Do not nest it inside the NPC monitor;
        // deathProcessing and zero HP already prohibit new digest mutations.
        cancelDigestItems();
    }

    /** Publish completion before admitting a corpse deadline. */
    protected final synchronized void DeathFinished(boolean deleteCorpse) {
        setDeathProcessing(false);
        if ((deleteCorpse || isSpawnRetired()) && isDead() && !_destroyed) startDeleteTimer();
    }

    public final synchronized boolean PublishDeathSettlement(Runnable task) {
        if (task == null || _destroyed || !isDead() || !_deathProcessing
                || _deathSettlement != null) return false;
        _deathSettlement = task;
        return true;
    }

    protected final void SubmitDeathSettlement(Runnable task) {
        if (!CNPCServer.getInstance().postNpcDeath(this, task)) {
            // Existing mandatory worker fallback when the NPC engine is closed.
            ExecuteDeathSettlement(task);
        }
    }

    /** Called only by the existing NPC shard (including its final drain). */
    public final void DispatchDeathSettlement() {
        // Normal wake path: no monitor acquisition or task allocation.
        if (_deathSettlement == null) return;
        final Runnable task;
        synchronized (this) {
            task = _deathSettlement;
            _deathSettlement = null;
        }
        if (task == null) return;
        try {
            if (isDead() && !_destroyed && _deathProcessing) {
                CNpcAI.DrainDeathContribution(this);
            }
        } finally {
            ExecuteDeathSettlement(task);
        }
    }

    private static void ExecuteDeathSettlement(Runnable task) {
        try {
            CWorldWork.execute(task);
        } catch (RejectedExecutionException rejected) {
            // A confirmed death may not lose its mandatory settlement.
            task.run();
        }
    }

    /** Close the inbox without discarding accepted contribution events. */
    public final CNPCEvent TakeDeathEvents() {
        return CNPCEvent.Reverse(NPC_EVENT_INBOX.getAndSet(this, CNPCEvent.CLOSED));
    }

    /** Used by the companion's existing delayed removal, before DB work. */
    protected final synchronized boolean ClaimDeathRemoval(int lifeEpoch, long smartId) {
        if (_destroyed || _corpseDeleteStarted || _deathProcessing || !isDead()
                || getCurrentHp() > 0 || npcEventEpoch() != lifeEpoch
                || smartId == 0L || CWorld.getInstance().findObjectBySmartId(smartId) != this) return false;
        _corpseDeleteStarted = true;
        return true;
    }

    // No eager queue object or per-event queue node. MPSC producers publish
    // their own lease with CAS; only the existing NPC owner consumes a batch.
    private volatile CNPCEvent _npcEventInbox;
    private volatile int _npcEventEpoch = 1;
    private static final AtomicReferenceFieldUpdater<CNPC, CNPCEvent> NPC_EVENT_INBOX =
            AtomicReferenceFieldUpdater.newUpdater(CNPC.class, CNPCEvent.class, "_npcEventInbox");

    public final int npcEventEpoch() {
        return _npcEventEpoch;
    }

    public final boolean PostNpcEvent(CNPCEvent event) {
        for (;;) {
            final CNPCEvent head = _npcEventInbox;
            if (head == CNPCEvent.CLOSED || _destroyed || isDead()
                    || event.epoch != _npcEventEpoch || dMoveTo.isReturningHome(this)
                    || (getHiddenStatus() != HIDDEN_STATUS_NONE
                            && event.value != HATE_EVENT_AIR_FOOD
                            && event.value != HATE_EVENT_AIR_LAND)) {
                CNPCEvent.Release(event);
                return false;
            }
            event.next = head;
            if (NPC_EVENT_INBOX.compareAndSet(this, head, event)) return true;
        }
    }

    /** Owner takes a finite FIFO snapshot; arrivals during handling form the next batch. */
    public final CNPCEvent TakeNpcEvents() {
        for (;;) {
            final CNPCEvent head = _npcEventInbox;
            if (head == null || head == CNPCEvent.CLOSED) return null;
            if (NPC_EVENT_INBOX.compareAndSet(this, head, null)) {
                return CNPCEvent.Reverse(head);
            }
        }
    }

    private void CloseNpcEvents() {
        CNPCEvent.ReleaseChain(NPC_EVENT_INBOX.getAndSet(this, CNPCEvent.CLOSED));
    }

    // Called before a successful corpse resurrection while the existing
    // resurrection monitor is held. Old in-flight producer leases cannot
    // be applied to the new life, even if their CAS races with reopening.
    private void ReopenNpcEvents() {
        CloseNpcEvents();
        ++_npcEventEpoch;
        NPC_EVENT_INBOX.set(this, null);
    }

    /**
     * SeeCreature event. 외부/world thread는 candidate만 queue에 싣고 실제 target 변경은 AI owner가 수행한다.
     */
    public final void seeCreature(CCreature cha) {
        if (cha == null
                || cha.getId() == getId()
                || _destroyed
                || isDead()
                || getCurrentHp() <= 0) {
            return;
        }

        if (!isAiRunning()) {
            onNpcAI();
        }

        CNPCServer.getInstance().HandleEvent(this,
                NpcEventFactory.CreateSeeCreatureEvent(this, cha));
    }

    public void setHate(CCreature cha, int hate) {
        if (cha == null || cha.getId() == getId()) {
            return;
        }
        CNPCServer.getInstance().HandleEvent(this,
                NpcEventFactory.CreateHateEvent(this, cha, hate));
    }

    /**
     * Retail ATTACKED event.
     * 일반 setHate()와 분리해 실제 receiveDamage 입력만 Desire에 반영한다.
     */
    public final void setAttackHate(
            CCreature cha,
            int damage) {

        if (cha == null
                || cha.getId() == getId()
                || damage < 0) {
            return;
        }

        CNPCServer.getInstance().HandleEvent(this,
                NpcEventFactory.CreateAttackedEvent(this, cha, damage));
    }

    /**
     * Retail CLAN_ATTACKED event.
     * damage를 pooled CNPCEvent의 tagged int에 싣고 AI owner에서 해석한다.
     */
    public final void setClanHate(
            CCreature cha,
            int damage) {

        if (cha == null
                || cha.getId() == getId()
                || damage <= 0) {
            return;
        }

        CNPCServer.getInstance().HandleEvent(this,
                NpcEventFactory.CreateClanAttackedEvent(this, cha, damage));
    }

    public static boolean isAttackHateEvent(final int value) {
        return (value & HATE_EVENT_DAMAGE_TAG_MASK)
                == HATE_EVENT_ATTACKED_TAG;
    }

    public static boolean isClanHateEvent(final int value) {
        return (value & HATE_EVENT_DAMAGE_TAG_MASK)
                == HATE_EVENT_CLAN_TAG;
    }

    public static int eventDamage(final int value) {
        return value & HATE_EVENT_DAMAGE_VALUE_MASK;
    }

    public boolean hasPendingHate() {
        final CNPCEvent head = _npcEventInbox;
        return head != null && head != CNPCEvent.CLOSED;
    }

    public void attackTarget(CCreature target) {
        if (target == null) return;

        if (isMasterTeleporting(target)) return;

        if (isMasterTeleporting(this)) return;

        if (target instanceof CNPC) {
            CNPC npc = (CNPC) target;
            if (npc.getHiddenStatus() != HIDDEN_STATUS_NONE) {
                allTargetClear();
                return;
            }
        }
        l1j.server.server.model.character.action.CAttackAction.attackNpcTarget(this, target);
        setSleepTime(getCurrentSpriteInterval(ActionSpriteMapper.forAttack(this)));
    }


    private boolean isMasterTeleporting(CCreature cha) {
        if (cha == null) return false;

        //  직접 PC인 경우
        if (cha instanceof User) {
            return ((User) cha).get_teleport();
        }
        //  펫, 소환수, 컴패니언, 서포트인 경우 마스터 확인
        CCreature master = null;
        if (cha instanceof CSummon) {
            master = ((CSummon) cha).getMaster();
        } else if (cha instanceof CPet) {
            master = ((CPet) cha).get_master();
        } else if (cha instanceof CSupport) {
            master = ((CSupport) cha).getMaster();
        }

        if (master instanceof User) {
            return ((User) master).isFollowerTeleporting();
        }

        return false;
    }


    public volatile CItem _targetItem = null;
    // Command-side reset can race with the existing CIO owner search tick.
    public volatile int _itemSearchCooldown = 0;

    /** GetItemAction용 기존 public API/virtual hook 보존. */
    public void tickItemSearchCooldown() {
        CNpcGetItemAction.tickSearchCooldown(this);
    }

    /** GetItemAction용 기존 public API/virtual hook 보존. */
    public void checkTargetItem() {
        CNpcGetItemAction.checkTarget(this);
    }

    /** GetItemAction용 기존 public API/virtual hook 보존. */
    public void searchTargetItem() {
        CNpcGetItemAction.searchTarget(this);
    }

    public void searchItemFromAir() {
        NpcEventFactory.requestAirFood(this);
    }

    /**
     * 기존 subclass override 계약을 보존하는 virtual hook.
     * 기본 item 접근/획득 구현은 GetItemAction이 담당한다.
     */
    public void onTargetItem() {
        CNpcGetItemAction.onTargetItem(this);
    }

    /**
     * 기존 public/override 계약을 보존한다.
     * 실제 ground inventory transfer는 GetItemAction이 담당한다.
     */
    public void pickupTargetItem(CItem targetItem) {
        CNpcGetItemAction.pickup(this, targetItem);
    }

    public boolean noTarget() {
        return CNpcAI.noTarget(this);
    }

    /**
     * 기존 subclass override 계약을 보존하는 virtual hook.
     * 기본 구현만 MoveAction으로 빠진다.
     */
    public boolean noTargetGroup(CNPC leader) {
        return CNpcMoveAction.followGroup(this, leader);
    }

    /**
     * 기존 subclass override 계약을 보존하는 virtual hook.
     * 기본 wander 구현은 MoveAction이 담당한다.
     */
    public void noTargetNormal() {
        CNpcMoveAction.move(this);
    }

    /**
     * 기존 subclass override 계약을 보존하는 virtual hook.
     * 기본 master follow 구현은 MoveAction이 담당한다.
     */
    public boolean noTargetMaster() {
        return CNpcMoveAction.followMaster(this);
    }

    public void onFinalAction(User pc, String s) {
    }

    public final void clearNativeMoveState() {
        SetMoving.clearActionMoveState(this);
        _moveCollision = 0;
        _moveSide = -1;
        _moveHeading = -1;
        _moveTargetId = 0;
        _moveTargetPos = 0;
        _moveContactX = 0;
        _moveContactY = 0;
        _moveSegmentX = 0;
        _moveSegmentY = 0;

        _relativeTargetId = 0;
        _relativeMapId = -1;
        _waitTargetId = 0;
        _waitDistance = 0;
        _waitPendingAction = CNpcController.ACTION_NONE;

        _scriptMoveGoalXY = 0L;
        _scriptMoveTargetId = 0;
        _scriptMoveStopDistance = 0;
        _scriptMoveMapId = -1;

        _pathFindFailCount = 0;

        _desireMoveAroundTargetX = 0;
        _desireMoveAroundTargetY = 0;
    }

    public void tagertClear() {
        final boolean wasCloak = this instanceof CMonster monster
                && CDesirePQ.releaseCloakFocus(monster);
        if (!wasCloak && _target != null) {
            if (this instanceof CMonster) {
                CDesirePQ.removeAttack(
                        (CMonster) this,
                        _target);
            }
            GetHateInfoListOrEmpty().RemoveByCreature(_target);
        }
        if (!wasCloak) _target = null;
        clearNativeMoveState();
        _aiEventFlags = 0;
        _aiBlockedTargetId = 0;
        _aiBlockedType = 0;
        _pendingAiAction = CNpcController.ACTION_NONE;
        _aiAction = CNpcController.ACTION_THINK;
    }

    public void targetRemove(CCreature target) {
        if (this instanceof CMonster) {
            CDesirePQ.removeAttack(
                    (CMonster) this,
                    target);
        }
        GetHateInfoListOrEmpty().RemoveByCreature(target);
        if (_target != null && _target.equals(target)) {
            _target = null;
            _aiEventFlags = 0;
            _aiBlockedTargetId = 0;
            _aiBlockedType = 0;
            // Removing an obsolete hate entry must not interrupt a random
            // segment/rest already owned by MOVE_AROUND. Full target resets
            // remain unchanged for ATTACK/CHASE and explicit clear-all.
            if (_aiAction != CNpcController.ACTION_MOVE_AROUND_NATIVE
                    || !(this instanceof CMonster)) {
                clearNativeMoveState();
                _pendingAiAction = CNpcController.ACTION_NONE;
                _aiAction = CNpcController.ACTION_THINK;
            }
        }
    }

    public void allTargetClear() {
        if (_destroyed || isDead()) {
            cancelDigestItems();
            CloseNpcEvents();
        }
        if (this instanceof CMonster) {
            CDesirePQ.clear(
                    (CMonster) this);
        }
        GetHateInfoListOrEmpty().RemoveAllCombatInfo();
        _target = null;
        _targetItem = null;
        clearNativeMoveState();
        _aiEventFlags = 0;
        _aiBlockedTargetId = 0;
        _aiBlockedType = 0;
        _pendingAiAction = CNpcController.ACTION_NONE;
        _aiAction = CNpcController.ACTION_THINK;
    }

    public void setMaster(User cha) {
        _master = cha;
        if (_aiRunning) {
            CNPCServer.getInstance().wake(this);
        }
    }

    public CCreature getMaster() {
        return _master;
    }

    public void onNpcAI() {
    }

    public void RefineItem() {
        CItemRefine.RefineItem(this);
    }

    /** Writable list. Queries and removals can use the shared empty view. */
    public HateInfoList GetHateInfoList() {
        final HateInfoList list = hateList;
        return list != null ? list : createHateInfoList();
    }

    public final HateInfoList GetHateInfoListOrEmpty() {
        return HateInfoList.orEmpty(hateList);
    }

    public final HateInfoList.Snapshot CopyDropContributionSnapshot() {
        return GetHateInfoListOrEmpty().CopyDropSnapshot();
    }

    // Keep the published holder stable so an in-flight writer can never lose
    // its update to a detached list when a target is cleared.
    private HateInfoList createHateInfoList() {
        final HateInfoList list = new HateInfoList();
        return HATE_LIST.compareAndSet(this, null, list) ? list : HATE_LIST.get(this);
    }

    private int _paralysisTime = 0;

    public void setParalysisTime(int ptime) {
        _paralysisTime = ptime;
    }

    public int getParalysisTime() {
        return _paralysisTime;
    }

    // Packet command publishers and the CIO NPC owner may differ.
    private volatile boolean _pickupItem;

    public boolean isPickupItem() {
        return _pickupItem;
    }

    public void setPickupItem(boolean flag) {
        _pickupItem = flag;
    }

    @Override
    public CInventory getInventory() {
        CInventory inventory = _inventory;
        if (inventory != null || isInventoryRetired()) return inventory;
        synchronized (this) {
            inventory = _inventory;
            if (inventory == null && !isInventoryRetired()) {
                inventory = new CInventory();
                if (isInventoryRetired()) return null;
                _inventory = inventory;
            }
            return inventory;
        }
    }

    /** Read-only lookup: an unused NPC must not acquire an empty inventory. */
    public final CInventory getInventoryIfPresent() { return _inventory; }

    public final boolean isInventoryRetired() { return inventoryRetired || _destroyed; }


    private static final java.util.logging.Logger DROP_LOG =
            java.util.logging.Logger.getLogger(CNPC.class.getName());
    private static final long MAX_DROP_STACKABLE = 2_000_000_000L;

    /** CNPC-style generation: read the captured class definition and populate the owned inventory. */
    public final void DropItemAdenaToInventory(CInventory inventory, DropDefinition definition) {
        if (inventory != null) RollAdenaDrop(inventory, definition);
    }

    protected final CInventory RollAdenaDrop(CInventory inventory, DropDefinition definition) {
        if (Config.STANDBY_SERVER || definition == null
                || definition.GetAdenaDrop() == null || isResurrect()) return inventory;
        if (Config.RATE_DROP_ADENA <= 0 || Config.RATE_DROP_ITEMS <= 0) return inventory;
        final ItemDropStruct drop = definition.GetAdenaDrop();
        final double amount = DropItemTable.getInstance().getDropAmount(CItemId.ADENA);
        final long min = (long) (drop.dropMin() * amount * Config.RATE_DROP_ADENA);
        final long max = (long) (drop.dropMax() * amount * Config.RATE_DROP_ADENA);
        final long count = RollAmount(min, max);
        return count > 0 ? StoreGeneratedItem(inventory, CItemId.ADENA, count) : inventory;
    }

    public final void DropItemToInventory(CInventory inventory, DropDefinition definition) {
        if (inventory != null) RollItemDrops(inventory, definition);
    }

    protected final CInventory RollItemDrops(CInventory inventory, DropDefinition definition) {
        if (Config.STANDBY_SERVER || definition == null
                || definition.GetItemDropCount() == 0) return inventory;
        double droprate = Config.RATE_DROP_ITEMS;
        double adenarate = Config.RATE_DROP_ADENA;
        if (droprate < 0) droprate = 0;
        if (adenarate < 0) adenarate = 0;
        if (droprate <= 0 && adenarate <= 0) return inventory;
        final double mapRate = MapsTable.getInstance().getDropRate(getMap().getBaseMapId());
        final int dropCount = definition.GetItemDropCount();
        for (int i = 0; i < dropCount; i++) {
            final ItemDropStruct drop = definition.GetItemDrop(i);
            final int itemId = drop.itemClassId();
            if (adenarate == 0 && itemId == CItemId.ADENA) continue;
            final int randomChance = GameRandom.nextInt(0x0f4240) + 1;
            final double rateOfItem = DropItemTable.getInstance().getDropRate(itemId);
            final double chance = drop.dropProb() * droprate * mapRate * rateOfItem;
            if (droprate == 0 || chance < randomChance) continue;
            final double amount = DropItemTable.getInstance().getDropAmount(itemId);
            long min = (long) (drop.dropMin() * amount);
            long max = (long) (drop.dropMax() * amount);
            if (itemId == CItemId.ADENA) {
                min = (long) (min * adenarate);
                max = (long) (max * adenarate);
            }
            final long count = RollAmount(min, max);
            if (count <= 0) continue;
            if (CObjectDB.GetItem(itemId) == null) {
                DROP_LOG.info("[NPC drop] unknown itemId=" + itemId);
                continue;
            }
            inventory = StoreGeneratedItem(inventory, itemId, count);
        }
        return inventory;
    }

    private static long RollAmount(long min, long max) {
        long count = min;
        final long add = max - min + 1;
        if (add > 1) count += GameRandom.nextInt((int) Math.min(Integer.MAX_VALUE, add));
        return Math.min(count, MAX_DROP_STACKABLE);
    }

    /** Retain the existing CreateOrAddItem path and roll semantics. A merged
     * or rejected newly registered object must not remain in CWorld. */
    private CInventory StoreGeneratedItem(CInventory inventory, int itemId, long count) {
        final CItem item = CObjectDB.CreateItem(itemId, false);
        if (item == null) return inventory;
        item.setCount((int) count);
        try {
            if (inventory == null) inventory = getInventory();
            if (inventory != null) inventory.CreateOrAddItem(item);
        } catch (RuntimeException failure) {
            DROP_LOG.log(java.util.logging.Level.WARNING, "NPC drop insertion failed: " + itemId, failure);
        } finally {
            if (inventory == null || !inventory.Have(item)) CWorld.getInstance().removeObject(item);
        }
        return inventory;
    }

    public final void DropItemOnDying(CContributeData contribute, User lastAttacker,
            CParty admittedParty, User[] admittedMembers, CLocation origin) {
        if (Config.STANDBY_SERVER || lastAttacker == null || origin == null) return;
        final CInventory source = this instanceof CMonster
                ? getInventoryIfPresent() : getInventory();
        if (source == null) return;
        final CWorld world = CWorld.getInstance();
        final var log = java.util.logging.Logger.getLogger(CNPC.class.getName());
        try {
            // Monster death preparation owns both reward lanes. Other NPC types
            // retain the original adena entry point.
            if (!(this instanceof CMonster))
                DropItemAdenaToInventory(source, getNpcTemplate().GetDropDefinition());
            final List<CItem> items = source.getItemSnapshot();
            if (items.isEmpty()) return;
            final boolean protectedDrop = contribute != null && contribute.HasGroundPriority();
            if (protectedDrop) {
                contribute.StartDropPeriod();
                for (CItem item : items) {
                    if (item != null) item.SetContributeData(contribute);
                }
            }
            final boolean forceGround = Config.BOSS_DROP_GROUND_ENABLE
                    && CBossNpcMakerDB.isBossTemplate(getNpcId());
            final User primary = contribute == null ? lastAttacker : contribute.GetPrimaryOwner(lastAttacker);
            final boolean hasRoute = contribute != null && contribute.HasRouteCandidates();
            for (CItem item : items) {
                if (item == null) continue;
                try {
                    if (item.getItem().getType2() == 0 && item.getItem().getType() == 2)
                        item.setNowLighting(false);
                    if (forceGround || !IsAutoLootItem(item.getItemId())) {
                        item.setDropMobId(getNpcId());
                        if (!protectedDrop) {
                            if (primary != null) item.startItemOwnerTimer(primary);
                            else if (contribute != null && contribute.GetOfflinePrimaryId() != 0)
                                item.startItemOwnerTimerForOfflinePlayer(contribute.GetOfflinePrimaryId());
                        }
                        world.PutNpcDrop(origin, source, item);
                    } else if (!hasRoute) {
                        world.PickNpcDrop(origin, source, item, null);
                    } else {
                        DropItemToUser(world, origin, source, item, contribute, primary,
                                admittedParty, admittedMembers);
                    }
                } catch (RuntimeException failure) {
                    log.log(java.util.logging.Level.WARNING, "NPC drop routing failed: " + item.getId(), failure);
                }
                if (source.GetByServerID(item.getId()) == item && item.getCount() > 0) {
                    try {
                        if (!world.RecoverNpcDrop(origin, source, item))
                            log.warning("NPC drop remains in source: " + item.getId() + ", count=" + item.getCount());
                    } catch (RuntimeException failure) {
                        log.log(java.util.logging.Level.SEVERE, "NPC drop recovery failed: " + item.getId(), failure);
                    }
                }
            }
            refreshLight();
        } finally {
            if (contribute != null) contribute.FinishRouting();
        }
    }

    private static boolean IsAutoLootItem(int itemId) {
        if (itemId == 810008 || Config.AUTO_LOOT != 0) return true;
        try { return AutoLoot.getInstance().isAutoLoot(itemId); }
        catch (RuntimeException failure) { return false; }
    }

    private static void DropItemToUser(CWorld world, CLocation origin, CInventory source,
            CItem item, CContributeData contribute, User primary,
            CParty admittedParty, User[] admittedMembers) {
        if (admittedParty != null) {
            if (admittedParty.Route(origin, source, item, contribute, primary, admittedMembers)) return;
        } else if (Config.PARTY_LOOT_ENABLE && primary != null) {
            final CParty party = primary.getParty();
            if (party != null && party.Route(origin, source, item, contribute, primary, null)) return;
        }
        world.PickNpcDrop(origin, source, item, primary);
    }

    public synchronized void setInventory(CInventory inventory) {
        inventoryRetired = inventory == null;
        _inventory = inventory;
    }

    public CNPCClassConst getNpcTemplate() {
        return _npcTemplate;
    }

    public int getAttackRange() {
        return getNpcTemplate().get_ranged();
    }

    public int getArrowGfxId() {
        return getNpcTemplate().getBowActId();
    }

    public int getNpcId() {
        return _npcTemplate.get_npcId();
    }

    public void setPetcost(int i) {
        _petcost = i;
    }

    public int getPetcost() {
        return _petcost;
    }

    public void setSpawn(CNpcMaker spawn) {
        _spawn = spawn;
    }

    public CNpcMaker getSpawn() {
        return _spawn;
    }

    /** All actors in one spawned group carry the same Maker slot epoch. */
    public final void assignSpawn(CNpcMaker maker, int slot, long epoch) {
        _spawnNumber = slot;
        _spawnEpoch = epoch;
        _reSpawn = maker != null;
        _spawn = maker;
    }

    public final long getSpawnEpoch() {
        return _spawnEpoch;
    }

    public void setSpawnNumber(int number) {
        _spawnNumber = number;
    }

    public int getSpawnNumber() {
        return _spawnNumber;
    }

    public void onDecay(boolean isReuseId) {
        final CNpcMaker maker = _spawn;
        if (maker != null && _reSpawn && _spawnEpoch != 0L) {
            maker.executeSpawnTask(_spawnNumber, _spawnEpoch, isReuseId ? getId() : 0);
        }
    }

    private boolean isSpawnRetired() {
        final CNpcMaker maker = _spawn;
        return maker != null && maker.isRetired();
    }

    /** A reload removes settled actors. Death completion retires pending settlements. */
    public final void retireSpawnActor() {
        synchronized (this) {
            if (!isSpawnRetired() || _destroyed || _corpseDeleteStarted || _deathProcessing
                    || CWorld.getInstance().findObject(getId()) != this) return;
            _corpseDeleteStarted = true;
        }
        deleteMe();
    }

    public int PASS = 1;

    @Override
    public void onPerceive(User perceivedFrom) {
        perceiveAndWake(perceivedFrom, false);
    }

    final void showWorldObject(User perceivedFrom) {
        if (perceivedFrom != null && SC_WorldPutObject.get(perceivedFrom.getNetConnection(), this)) {
            perceivedFrom.addKnownObject(this);
        }
    }

    final void perceiveAndWake(User perceivedFrom, boolean notifySight) {
        if (perceivedFrom == null) return;
        showWorldObject(perceivedFrom);
        onNpcAI();
        CNPCServer.getInstance().wake(this);
        if (notifySight) {
            NpcEventFactory.seeCreature(this, perceivedFrom);
        }
    }

    @Override
    public void dispose() {
        clearNpcChats();
        StopRegeneration();
        cancelDigestItems();
        _itemDigest = null;
        CloseNpcEvents();
        OnEffectThread.cancelNpc(this);
        _mobGroupInfo = null;
        synchronized (this) {
            inventoryRetired = true;
            _inventory = null;
        }

        if (getNpcTemplate().get_npcId() != 8500138) {
            CSkillAction2.dispose(this);
        }

        _spawn = null;
        super.dispose();
    }

    /** Shared normal attack entry for monster and siege catapult. */
    protected final void attackWhenAlive(User pc) {
        if (pc == null) return;
        if (getCurrentHp() > 0 && !isDead()) {
            CAttackAction.attackPcNpc(pc, this, true);
        }
    }

    protected static void sendLegacyNpcTalk(User pc, CNpcTalkData talking, int objid) {
        if (pc.getLawful() < -1000) {
            SC_NPCTalkReturn.send(pc, talking, objid, 2);
        } else {
            SC_NPCTalkReturn.send(pc, talking, objid, 1);
        }
    }

    /**
     * Direct removals bypass the ordinary death and decay sequence. Publish the
     * terminal state first, then let the NPC owner unlink any pending deadline.
     * A second caller must not run inventory cleanup or send removal twice.
     */
    protected final boolean BeginDirectDelete() {
        synchronized (this) {
            if (_destroyed) return false;
            _destroyed = true;
        }
        CNPCServer.getInstance().unregister(this);
        return true;
    }

    /** Crowns and control towers share the same cleanup and recipient policy. */
    protected final void DeleteCrownOrTower() {
        if (!BeginDirectDelete()) return;
        final var inventory = getInventoryIfPresent();
        if (inventory != null) inventory.clearItems();
        allTargetClear();
        _master = null;
        RemoveRecognizedObject();
    }

    /** Shared legacy removal path for field objects and furniture only. */
    protected final void deleteFieldOrFurnitureObject() {
        _destroyed = true;
        CNPCServer.getInstance().unregister(this);
        final var inventory = getInventoryIfPresent();
        if (inventory != null) inventory.clearItems();
        RemoveRecognizedObject();
    }

    private void RemoveRecognizedObject() {
        CWorld.getInstance().removeVisibleObject(this);
        CWorld.getInstance().removeObject(this);
        try {
            try (var sharedRemove = new CAsyncSendConstBuffer(
                    SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
                    for (int index = 0; index < neighbors.size(); index++) {
                        final User pc = neighbors.get(index);
                        if (pc == null) {
                            continue;
                        }
                        pc.removeKnownObject(this);
                        CSharedBroadcast.sendRecipientBestEffort(sharedRemove, pc);
                    }
                }
            }
        } finally {
            removeAllKnownObjects();
        }
    }

    public void deleteMe() {
        OnEffectThread.cancelNpc(this);
        synchronized (this) {
            if (_destroyed) {
                return;
            }
            _destroyed = true;
            clearNpcChats();
            _corpseDeleteStarted = true;
            cancelCorpseTimer();
        }
        // Retire the owner wheel even when no regen/chat deadline was active.
        CNPCServer.getInstance().unregister(this);

        cancelDigestItems();
        CInventory inv = _inventory;
        if (inv != null) {
            inv.clearItems();
        }
        allTargetClear();
        
        try (var players = CWorld.getInstance().GetNeighborUsers(this, -1)) {
            CWorld.getInstance().leaveAndRemoveObject(this);

            try {
                if (players.size() != 0) {
                    try (var shared = new CAsyncSendConstBuffer(
                            SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                        for (int index = 0; index < players.size(); index++) {
                            User pc = players.get(index);
                            if (pc == null) continue;
                            try {
                                pc.removeKnownObject(this);
                                final var client = pc.getNetConnection();
                                if (client != null && client.isConnected() && client.isClientConnected()) {
                                    shared.send(client, pc.getId());
                                }
                            } catch (RuntimeException noticeFailure) {
                                java.util.logging.Logger.getLogger(CNPC.class.getName()).log(
                                        java.util.logging.Level.WARNING, "NPC removal recipient failed", noticeFailure);
                            }
                        }
                    }
                }
            } catch (RuntimeException noticeFailure) {
                java.util.logging.Logger.getLogger(CNPC.class.getName()).log(
                        java.util.logging.Level.WARNING, "NPC removal broadcast failed", noticeFailure);
            } finally {
                try {
                    removeAllKnownObjects();
                } finally {
                    try {
                        CMobGroupInfo.onDelete(this);
                    } finally {
                        dispose();
                    }
                }
            }
        }
    }

    public void NpcDie() {
        try {
            synchronized (this) {
                if (_destroyed) return;
                // Explicit scripted removal retains its original force semantics.
                if (!isDead() && !Die()) return;
                setExp(0);
                setKarma(0);
                setLawful(0);
                allTargetClear();
                DeathFinished(false);
            }
            deleteMe();
        } catch (Exception e) {
        }
    }
    
    public int receiveManaDrain(CCreature attacker, int amount) {
        return drainWeaponProcMp(amount);
    }

    public void receiveCounterBarrierDamage(CCreature attacker, int damage) {
        receiveDamageWithMotion(attacker, damage);
    }

    public void receiveDamage(CCreature attacker, int damage) {
    }

    /** Inanimate/unsupported NPCs retain their existing damage behavior, without HP credit. */
    public void receiveSpellHpDrain(CCreature attacker, int damage, boolean showDamageMotion) {
        if (showDamageMotion) receiveDamageWithMotion(attacker, damage);
        else receiveDamage(attacker, damage);
    }
    public void onMoveToFinished(final int x, final int y) {
    }

    public void onGetItem(CItem item) {
        RefineItem();
        final CInventory inventory = getInventoryIfPresent();
        if (inventory == null) return;
        inventory.shuffle();
        if (getNpcTemplate().get_digestitem() > 0) {
            setDigestItem(item);
        }
    }

    /** Preserve the existing virtual callback for pet/summon/companion. */
    public void onGetItem(CItem item, int acquiredCount) {
        onGetItem(item);
    }
    
    public void approachPlayer(User pc) {
        if (pc == null)
            return;
        if (pc.hasSkillEffect(60) || pc.hasSkillEffect(97)) {
            return;
        }
        if (getHiddenStatus() == HIDDEN_STATUS_SINK) {
            if (getCurrentHp() == getMaxHp()) {
                if (pc.getTileLineDistance(this) <= 2) {
                    appearOnGround(pc);
                }
            }
        } else if (getHiddenStatus() == HIDDEN_STATUS_FLY) {
            if (getCurrentHp() == getMaxHp()) {
                if (pc.getTileLineDistance(this) <= 1) {
                    appearOnGround(pc);
                }
            } else {
                searchItemFromAir();
            }
        }

    }

    public void appearOnGround(User pc) {
        NpcEventFactory.requestAirLanding(this, pc);
    }

    protected void on_moved(){}

    public long setDirectionMove(int dir) { 
        if (dir < 0 || dir > 7 || isDead() || _destroyed) {
            return getCurrentSpriteInterval(EActionCodes.walk);
        }

        long bornInterval = getNpcTemplate().doProbabilityBornNpc(this);
        if (bornInterval > 0) {
            return bornInterval;
        }

        final long walkInterval = getCurrentSpriteInterval(EActionCodes.walk);

        final CMap terrain = getMap();
        if (terrain == null) return walkInterval;
        final int fromMap = terrain.getId();
        final int fromX = getX();
        final int fromY = getY();
        final int toX = fromX + DIR_DX[dir];
        final int toY = fromY + DIR_DY[dir];

        setHeading(dir);

        if (!reserveNpcDest(terrain, toX, toY)) {
            return walkInterval;
        }

        boolean moved = false;
        try {
            moved = CWorld.getInstance().commitNpcWalk(this, terrain, fromX, fromY, toX, toY);
            if (!moved) return walkInterval;
            // A death/teleport may win while the post-commit AOI is running.
            if (isDead() || _destroyed || getMap() != terrain || getX() != toX || getY() != toY)
                return walkInterval;
            NpcEventFactory.onNpcWorldEvent(this);
            SC_MoveChar.broadcast(this);
            if (this instanceof CMonster monster && fromMap != 5153
                    && terrain.isSafetyZone(fromX, fromY) != terrain.isSafetyZone(toX, toY))
                PlaySupport2019.broadcastMonsterHuntState(monster);
            if (handleSeadunShipIfArrived()) {
                return dir;
            }
            teleportHomeIfTooFar();
            teleportHomeIfEscapedZone();
        } finally {
            if (!moved) {
                cancelNpcDestReserve(terrain, toX, toY);
            }
        }
        return walkInterval;
    }

    /** 씨던 호선 NPC — 배 운항 특수 처리 대상 */
    private static final boolean isSeadunShip(int npcId) {
        return npcId == 91234 || npcId == 91236 || npcId == 91237;
    }

    private boolean handleSeadunShipIfArrived() {
        if (!isSeadunShip(getNpcId())) {
            return false;
        }
        if (getY() == SEADUN_SHIP_ARRIVAL_Y) {
            Config.seadunship = 0;
        }
        return true;
    }

    /** 이동 반경 제한 NPC(경비/성경비/상인/몬스터)가 집에서 너무 멀어지면 귀환 */
    private void teleportHomeIfTooFar() {
        if (getMovementDistance() <= 0) {
            return;
        }
        if (!(this instanceof CGuard)
                && !(this instanceof CCastleGuard)
                && !(this instanceof CShopKeeper)) {
            return;
        }
        if (getLineDistance(getHomeX(), getHomeY()) > getMovementDistance()) {
            teleport(getHomeX(), getHomeY(), getHeading());
        }
    }

    /** 지정 구역 담당 NPC(45912~45916)가 구역을 이탈하면 귀환 */
    private void teleportHomeIfEscapedZone() {
        final int npcId = getNpcTemplate().get_npcId();
        if (npcId < RETURN_GUARD_ID_MIN || npcId > RETURN_GUARD_ID_MAX) {
            return;
        }
        final boolean inZone = getMapId() == RETURN_ZONE_MAP_ID
                && getX() >= RETURN_ZONE_MIN_X && getX() <= RETURN_ZONE_MAX_X
                && getY() >= RETURN_ZONE_MIN_Y && getY() <= RETURN_ZONE_MAX_Y;

                if (inZone) {
                    teleport(getHomeX(), getHomeY(), getHeading());
                }
    }

    public int moveDirection(int x, int y) {
        return CNpcMoveAction.direction(this, x, y);
    }

    public int moveDirection(int x, int y, double d) {
        return CNpcMoveAction.direction(this, x, y, d);
    }


    public int targetReverseDirection(int tx, int ty) {
        int dir = targetDirection(tx, ty);
        dir += 4;
        if (dir > 7) {
            dir -= 8;
        }
        return dir;
    }

    public void useItem(int type, int chance) {
        CNpcItemUse.UseItem(this, type, chance);
    }

    public boolean nearTeleport(int nx, int ny) {
        if (getCurrentMp() < 10 || isDestroyed() || isDead()
                || getCurrentHp() <= 0 || getHiddenStatus() != HIDDEN_STATUS_NONE) {
            return false;
        }
        final int rdir = GameRandom.nextInt(8);
        for (int i = 0; i < 8; i++) {
            final int dir = (rdir + i) & 7;
            if (TeleportToLocation(nx + DIR_DX[dir], ny + DIR_DY[dir], (dir + 4) & 7, 10)) {
                return true;
            }
        }
        return false;
    }

    public final boolean TeleportToLocation(int nx, int ny, int dir, int mpCost) {
        if (!CNPCServer.getInstance().isOwnerThread(this)) return false;
        final CWorld world = CWorld.getInstance();
        List<User> previousViewers = null;
        try {
            synchronized (this) {
                if (_destroyed
                        || isDead() || getCurrentHp() <= 0
                        || getHiddenStatus() != HIDDEN_STATUS_NONE
                        || mpCost < 0 || getCurrentMp() < mpCost
                        || getMap() == null || !getMap().isInMap(nx, ny) || !getMap().isPassable(nx, ny)) {
                    return false;
                }
                final int oldX = getX(), oldY = getY(), mapId = getMapId();
                if (oldX == nx && oldY == ny) return false;
                if (WorldCollisionHash.getInstance().testStep((short) mapId, nx, ny, getId())
                        != WorldCollisionHash.MOVE_CLEAR) return false;

                previousViewers = borrowTeleportViewers(world);
                if (!world.teleportVisibleObject(this, nx, ny, getMap())) return false;
                ResetPassingPos(nx, ny, mapId);
                setHeading(dir);
                if (mpCost != 0) setCurrentMp(getCurrentMp() - mpCost);
            }
            publishTeleport(world, previousViewers);
            return true;
        } finally {
            if (previousViewers != null) world.releaseVisiblePlayerFast(previousViewers);
        }
    }

    private List<User> borrowTeleportViewers(CWorld world) {
        final int range = Config.PC_RECOGNIZE_RANGE;
        // The default screen shape is asymmetric. Collect the full radius and
        // let the viewer's known-object list identify who actually saw us.
        return world.borrowVisiblePlayerFast(this, range < 0 ? Point.SCREEN_RADIUS : range);
    }

    private void publishTeleport(CWorld world, List<User> previousViewers) {
        // Notify the old audience only after a successful move. A packet
        // failure must not repeat the teleport or charge MP a second time.
        try {
            broadcastTeleportDeparture(previousViewers);
        } catch (RuntimeException failure) {
            java.util.logging.Logger.getLogger(CNPC.class.getName())
                    .log(java.util.logging.Level.WARNING, "NPC teleport departure failed", failure);
        }
        try {
            world.reconcileNpcTeleportArrival(this);
        } catch (RuntimeException failure) {
            java.util.logging.Logger.getLogger(CNPC.class.getName())
                    .log(java.util.logging.Level.WARNING, "NPC teleport arrival failed", failure);
        }
        try {
            NpcEventFactory.onNpcWorldEvent(this);
        } catch (RuntimeException failure) {
            java.util.logging.Logger.getLogger(CNPC.class.getName())
                    .log(java.util.logging.Level.WARNING, "NPC teleport visibility event failed", failure);
        }
    }

    private void broadcastTeleportDeparture(List<User> previousViewers) {
        try (var effectShared = new CAsyncSendConstBuffer(
                    SC_SkillSound.nativeWriter(getId(), 169), Integer.MIN_VALUE, Integer.MAX_VALUE);
             var shared = new CAsyncSendConstBuffer(
                    SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (User pc : previousViewers) {
                if (!pc.knownsObject(this)) continue;
                try {
                    final var socket = pc.getNetConnection();
                    if (socket != null && socket.isConnected() && socket.isCurrentCharacter(pc)) {
                        CSharedBroadcast.sendRecipientBestEffort(effectShared, pc);
                        shared.send(socket, pc.getId());
                    }
                } catch (RuntimeException failure) {
                    java.util.logging.Logger.getLogger(CNPC.class.getName())
                            .log(java.util.logging.Level.WARNING, "NPC teleport departure recipient failed", failure);
                } finally {
                    pc.removeKnownObject(this);
                }
            }
        }
    }

    public void teleport(int nx, int ny, int dir) {
        final CWorld world = CWorld.getInstance();
        List<User> previousViewers = null;
        try {
            synchronized (this) {
                if (_destroyed || !getMap().isInMap(nx, ny)) return;
                previousViewers = borrowTeleportViewers(world);
                if (!world.teleportVisibleObject(this, nx, ny, getMap())) return;
                ResetPassingPos(nx, ny, getMapId());
                setHeading(dir);
            }
            publishTeleport(world, previousViewers);
        } finally {
            if (previousViewers != null) world.releaseVisiblePlayerFast(previousViewers);
        }
    }

    // ----------From CCreature-------------
    private String _nameId;
    private boolean _Agro;
    private boolean _Agrocoi;
    private boolean _Agrososc;
    private int _homeX;
    private int _homeY;
    private volatile boolean _reSpawn;
    private int _lightSize;
    private boolean _weaponBreaked;
    private volatile int _hiddenStatus;
    private static final AtomicIntegerFieldUpdater<CNPC> HIDDEN_STATUS =
            AtomicIntegerFieldUpdater.newUpdater(CNPC.class, "_hiddenStatus");
    private int _movementDistance = 0;
    private int _tempLawful = 0;

    @Override
    public void setName(String name) {
        super.setName(name);
        // CopyFrom also calls this after assigning a new prototype.
        CWorld.npcIdentityChanged(this);
    }

    public String getNameId() {
        return _nameId;
    }

    public void setNameId(String s) {
        _nameId = s;
    }

    public boolean isAgro() {
        return _Agro;
    }

    public void setAgro(boolean flag) {
        _Agro = flag;
    }

    public boolean isAgrocoi() {
        return _Agrocoi;
    }

    public void setAgrocoi(boolean flag) {
        _Agrocoi = flag;
    }

    public boolean isAgrososc() {
        return _Agrososc;
    }

    public void setAgrososc(boolean flag) {
        _Agrososc = flag;
    }

    public int getHomeX() {
        return _homeX;
    }

    public void setHomeX(int i) {
        _homeX = i;
    }

    public int getHomeY() {
        return _homeY;
    }

    public void setHomeY(int i) {
        _homeY = i;
    }

    public boolean isReSpawn() {
        return _reSpawn;
    }

    public void setRespawn(boolean flag) {
        _reSpawn = flag;
    }

    public int getLightSize() {
        return _lightSize;
    }

    public void setLightSize(int i) {
        _lightSize = i;
    }

    public boolean isWeaponBreaked() {
        return _weaponBreaked;
    }

    public void setWeaponBreaked(boolean flag) {
        _weaponBreaked = flag;
    }

    public int getHiddenStatus() {
        return _hiddenStatus;
    }

    public void setHiddenStatus(int i) {
        final int previous = HIDDEN_STATUS.getAndSet(this, i);
        if (previous != i) requestTimedChatRefresh();
    }

    /** A live NPC changes runtime hide state only on its existing AI owner. */
    public final boolean tryChangeHiddenStatus(int expected, int next) {
        if (!CNPCServer.getInstance().isOwnerThread(this)
                || isDestroyed() || isDead() || isDeathProcessing()
                || getCurrentHp() <= 0
                || !HIDDEN_STATUS.compareAndSet(this, expected, next)) {
            return false;
        }
        // Retire commands admitted for the preceding visible/hidden state.
        NPC_ACTION_ADMISSION_EPOCH.incrementAndGet(this);
        requestTimedChatRefresh();
        return true;
    }

    public final boolean tryLandFromAir() {
        return tryChangeHiddenStatus(HIDDEN_STATUS_FLY, HIDDEN_STATUS_NONE);
    }

    public int getMovementDistance() {
        return _movementDistance;
    }

    public void setMovementDistance(int i) {
        _movementDistance = i;
    }

    public int getTempLawful() {
        return _tempLawful;
    }

    public void setTempLawful(int i) {
        _tempLawful = i;
    }

    public void setAiRunning(boolean aiRunning) {
        _aiRunning = aiRunning;
        if (!aiRunning) {
            npcActionInvalidateGeneration();
            npcActionReleaseCadence();
        }
    }

    protected boolean isAiRunning() {
        return _aiRunning;
    }

    protected void setActived(boolean actived) {
        _actived = actived;
    }

    protected boolean isActived() {
        return _actived;
    }

    public void setFirstAttack(boolean firstAttack) {
        _firstAttack = firstAttack;
    }

    public boolean isFirstAttack() {
        return _firstAttack;
    }

    public void setSleepTime(long sleep_time) {
        _sleep_time = sleep_time;
    }

    public long getSleepTime() {
        return _sleep_time;
    }

    public final int getAiActionState() {
        return _aiAction;
    }

    // ---------------------------------------------------------------------
    // NpcAiEngine bridge. Wheel mutation is performed only by the shard owner.
    // ---------------------------------------------------------------------
    // No more than one outstanding register/unregister ticket of each type
    // per NPC. Deadline/state are read when the owner drains the ticket.
    public final boolean aiEngineTryQueueRegister() {
        return AI_REGISTER_QUEUED.compareAndSet(this, 0, 1);
    }

    public final void aiEngineClearQueuedRegister() {
        _aiRegisterQueued = 0;
    }

    public final boolean aiEngineTryQueueUnregister() {
        return AI_UNREGISTER_QUEUED.compareAndSet(this, 0, 1);
    }

    public final void aiEngineClearQueuedUnregister() {
        _aiUnregisterQueued = 0;
    }

    public final boolean aiEngineTryQueueWake() {
        // 외부 producer는 AI decision만 요청한다. action state는 CIO owner만 바꾼다.
        _aiThinkRequested = 1;
        return AI_WAKE_QUEUED.compareAndSet(this, 0, 1);
    }

    public final void startTimedDelete(int delayMs) {
        if (delayMs > 0) {
            CNPCServer.getInstance().scheduleDelete(this, delayMs);
        }
    }

    public final long npcDeleteDeadlineMs() {
        return _timedDeleteDeadlineMs;
    }

    public final void npcDeleteDeadlineMs(long deadlineMs) {
        ++_timedDeleteGeneration;
        _timedDeleteDeadlineMs = deadlineMs;
    }

    public final int npcDeleteGeneration() {
        return _timedDeleteGeneration;
    }

    public final boolean aiEngineIsRunning() {
        return _aiRunning && !_destroyed && !isDead();
    }

    public final int npcActionNextGeneration() {
        int next = NPC_ACTION_GENERATION.incrementAndGet(this);
        if (next == 0) {
            next = NPC_ACTION_GENERATION.incrementAndGet(this);
        }
        return next;
    }

    public final int npcActionGeneration() {
        return _npcActionTimerGeneration;
    }

    public final void npcActionInvalidateGeneration() {
        npcActionNextGeneration();
    }

    public final int npcActionAdmissionEpoch() {
        return _npcActionAdmissionCancelEpoch;
    }

    public final void npcSkillRequestDestroyClear() {
        NPC_SKILL_DESTROY_CLEAR.set(this, 1);
    }

    public final boolean npcSkillConsumeDestroyClear() {
        return NPC_SKILL_DESTROY_CLEAR.getAndSet(this, 0) != 0;
    }

    public final void npcSkillHeartbeatRequestDeferredArm() {
        NPC_SKILL_HEARTBEAT_DEFERRED_ARM.set(this, 1);
    }

    public final boolean npcSkillHeartbeatConsumeDeferredArm() {
        return NPC_SKILL_HEARTBEAT_DEFERRED_ARM.getAndSet(this, 0) != 0;
    }

    public final void npcSkillHeartbeatClearDeferredArm() {
        NPC_SKILL_HEARTBEAT_DEFERRED_ARM.set(this, 0);
    }

    public final void npcSkillHeartbeatRequestDeferredTick(int generation) {
        // Only one generation may be live. An out-of-order stale CIO timer
        // must never overwrite a newer expiration already published.
        if (generation == 0) return;
        for (;;) {
            if (!skillEffectHeartbeatValid(generation)) return;
            final int pending = NPC_SKILL_HEARTBEAT_DEFERRED_TICK.get(this);
            if (pending == generation) return;
            if (pending != 0 && skillEffectHeartbeatValid(pending)) return;
            if (NPC_SKILL_HEARTBEAT_DEFERRED_TICK.compareAndSet(this,
                    pending, generation)) return;
        }
    }

    public final int npcSkillHeartbeatConsumeDeferredTick() {
        return NPC_SKILL_HEARTBEAT_DEFERRED_TICK.getAndSet(this, 0);
    }

    public final void npcSkillHeartbeatClearDeferredTick() {
        NPC_SKILL_HEARTBEAT_DEFERRED_TICK.set(this, 0);
    }

    public final void npcActionRequestDeferredCancel() {
        NPC_ACTION_ADMISSION_EPOCH.incrementAndGet(this);
        _npcActionDeferredCancel = 1;
    }

    public final boolean npcActionHasDeferredCancel() {
        return _npcActionDeferredCancel != 0;
    }

    public final boolean npcActionConsumeDeferredCancel() {
        return NPC_ACTION_DEFERRED_CANCEL.getAndSet(this, 0) != 0;
    }

    public final synchronized void npcActionDeferArm(int generation, long deadlineMs) {
        // An older producer must not overwrite a newer timer that already
        // reached the owner fallback while the event pool was saturated.
        if (generation == 0 || generation != npcActionGeneration()) return;
        _npcActionDeferredDue = deadlineMs;
        _npcActionDeferredGeneration = generation;
    }

    // Called by the NPC owner in the coalesced wake drain.
    public final void npcActionApplyDeferredArm() {
        if (_npcActionDeferredGeneration == 0) return;
        synchronized (this) {
            final int generation = _npcActionDeferredGeneration;
            if (generation == 0) return;
            final long deadline = _npcActionDeferredDue;
            _npcActionDeferredGeneration = 0;
            _npcActionDeferredDue = 0L;
            if (generation == npcActionGeneration() && aiEngineIsRunning()) {
                npcControllerArm(deadline, generation);
            }
        }
    }

    public final synchronized void npcActionClearDeferredCommands() {
        _npcActionDeferredCancel = 0;
        _npcActionDeferredGeneration = 0;
        _npcActionDeferredDue = 0L;
    }

    public final void npcActionClaimCadence() {
        _npcActionCadenceOwned = 1;
    }

    public final void npcActionReleaseCadence() {
        _npcActionCadenceOwned = 0;
    }

    public final boolean npcActionOwnsCadence() {
        return _npcActionCadenceOwned != 0;
    }

    public final void npcChaseRetargetRequest(final CCreature target) {
        _npcChaseRetarget = target;
    }

    public final CCreature npcChaseRetargetConsume() {
        return NPC_CHASE_RETARGET.getAndSet(this, null);
    }

    public final long aiEngineStep(long nowMs) {
        if (!_aiRunning || _destroyed || isDead()) {
            return -1L;
        }

        if (waitingForOwnerTeleport()) return nowMs + 40L;

        if (_aiThinkRequested != 0) {
            _aiThinkRequested = 0;
        }
        return CNpcAI.tick(this, nowMs);
    }

    public final boolean waitingForOwnerTeleport() {
        final CCreature master = this instanceof CPet follower ? follower.get_master() : _master;
        return master instanceof User owner && owner.isFollowerTeleporting();
    }

    public final long aiEngineDeadlineMs() {
        return _aiEngineDeadlineMs;
    }

    public final void aiEngineDeadlineMs(long deadlineMs) {
        _aiEngineDeadlineMs = deadlineMs;
    }

    public final int aiEngineWheelBucket() {
        return _aiEngineWheelBucket;
    }

    public final void aiEngineWheelBucket(int bucket) {
        _aiEngineWheelBucket = bucket;
    }

    public final CNPC aiEngineWheelPrev() {
        return _aiEngineWheelPrev;
    }

    public final void aiEngineWheelPrev(CNPC prev) {
        _aiEngineWheelPrev = prev;
    }

    public final CNPC aiEngineWheelNext() {
        return _aiEngineWheelNext;
    }

    public final void aiEngineWheelNext(CNPC next) {
        _aiEngineWheelNext = next;
    }

    @Override
    public void healHp(int amount) {
        if (amount > 0) applyNpcHpDelta(amount);
    }

    public final int applyNpcHpDelta(long delta) {
        return applyNpcHpDelta(delta, false);
    }

    protected final int applyNpcHpDelta(long delta, boolean showDamageMotion) {
        // A miss/zero delta has no mutation to serialize. Keep the existing
        // clamp path if a concurrent max-HP change has not yet converged.
        if (delta == 0L) {
            if (_destroyed || isDead()) return -1;
            final int current = getCurrentHp();
            if (current <= 0) return -1;
            if (current <= getMaxHp()) {
                onNpcAtomicHpChanged(current);
                return current;
            }
        }
        final int hp;
        // A companion's lethal HP change shares its regeneration monitor.
        final boolean monster = this instanceof CMonster;
        if (monster || this instanceof CPet) {
            synchronized (this) {
                if (_destroyed || isDead() || (monster && delta < 0 && dMoveTo.isReturningHome(this))) return -1;
                hp = changeHpAtomic(delta);
            }
        } else {
            if (_destroyed || isDead()) return -1;
            hp = changeHpAtomic(delta);
        }
        if (hp >= 0) {
            onNpcAtomicHpChanged(hp);
            if (showDamageMotion && delta < 0L) showAcceptedDamageMotion();
        }
        return hp;
    }

    /** The drain-only path retains both HP values from the actual atomic debit. */
    protected final int applyNpcHpDelta(long delta, boolean showDamageMotion, CCreature drainCaster) {
        if (drainCaster == null || delta >= 0L) return applyNpcHpDelta(delta, showDamageMotion);
        final long sourceLife = l1j.server.server.model.character.skill.CSkillEffect_i_heal.drainLifeOf(drainCaster);
        final long change;
        final boolean monster = this instanceof CMonster;
        if (monster || this instanceof CPet) {
            synchronized (this) {
                if (_destroyed || isDead() || (monster && dMoveTo.isReturningHome(this))) return -1;
                change = changeHpAtomicPair(delta);
            }
        } else {
            if (_destroyed || isDead()) return -1;
            change = changeHpAtomicPair(delta);
        }
        if (change < 0L) return -1;
        final int hp = (int) change;
        onNpcAtomicHpChanged(hp);
        if (showDamageMotion) showAcceptedDamageMotion();
        final int hpLoss = Math.max(0, (int) (change >>> 32) - hp);
        l1j.server.server.model.character.skill.CSkillEffect_i_heal.creditSpellDrain(drainCaster,
                this, (int) Math.min(-delta, Integer.MAX_VALUE), hpLoss, sourceLife);
        return hp;
    }

    @Override
    public synchronized void setCurrentMp(int mp) {
        super.setCurrentMp(mp);
    }

    @Override
    public synchronized void setMaxMp(int mp) {
        super.setMaxMp(mp);
    }

    @Override
    public synchronized void addMaxMp(int delta) {
        super.addMaxMp(delta);
    }

    public final synchronized void changeNpcMp(long delta) {
        if (_destroyed || isDead() || (delta < 0 && dMoveTo.isReturningHome(this))) return;
        final long next = (long) getCurrentMp() + delta;
        setCurrentMp((int) Math.max(0L, Math.min((long) getMaxMp(), next)));
    }

    protected void onNpcAtomicHpChanged(int hp) {
    }

    public synchronized void setDeathProcessing(boolean deathProcessing) {
        final boolean wasProcessing = _deathProcessing;
        _deathProcessing = deathProcessing;
        if (wasProcessing && !deathProcessing && isDead() && !_destroyed) {
            // Explicit completion, not a repeated wait for the reward worker.
            // The existing owner cancellation path also works with AI stopped.
            CIOThreadCallback.getInstance().cancelNpcAction(this);
        }
    }

    public boolean isDeathProcessing() {
        return _deathProcessing;
    }

    @Override
    public synchronized int drainWeaponProcMp(int amount) {
        if (amount <= 0 || _destroyed || isDead() || getCurrentHp() <= 0) return 0;
        return super.drainWeaponProcMp(drainMana(amount));
    }

    public synchronized int drainMana(int drain) {
        if (dMoveTo.isReturningHome(this)) return 0;
        if (_drainedMana >= Config.MANA_DRAIN_LIMIT_PER_NPC) {
            return 0;
        }
        int result = Math.min(drain, getCurrentMp());
        if (_drainedMana + result > Config.MANA_DRAIN_LIMIT_PER_NPC) {
            result = Config.MANA_DRAIN_LIMIT_PER_NPC - _drainedMana;
        }
        _drainedMana += result;
        return result;
    }

    public volatile boolean _destroyed = false;

    public boolean isDestroyed() {
        return _destroyed;
    }

    @Override
    public synchronized void setDead(boolean dead) {
        final boolean wasDead = isDead();
        if (wasDead && !dead) {
            // Direct life resets bypass resurrectNpc. Retire both deadlines
            // before publishing a live actor to the digest owner.
            cancelCorpseTimer();
            cancelDigestItems();
        }
        super.setDead(dead);
        if (dead) {
            CleanupDeadNpc(!wasDead, true);
        } else if (wasDead) {
            // Retire old death commands before the next life starts.
            NPC_ACTION_ADMISSION_EPOCH.incrementAndGet(this);
            npcActionClearDeferredCommands();
            npcActionInvalidateGeneration();
            // Death cancellation may not have reached the owner yet. Preserve
            // the previous life's skill and movement cleanup before reopening.
            CSkillAction2.resetAllSkillUseCount(this);
            CNpcMoveAction.resetMoveBlockedState(this);
            firstFound = true;
            ReopenNpcEvents();
            clearNpcChats();
            StartRegeneration();
            requestTimedChatRefresh();
        }
    }

    /** Caller owns the NPC monitor. The fast monster path already stopped AI. */
    private void CleanupDeadNpc(boolean firstDeath, boolean stopAi) {
        StopRegeneration();
        if (!firstDeath) return;
        if (_npcChats != null) _npcChats.prune(this);
        requestTimedChatRefresh();
        // A dead NPC is excluded from ordinary wheel ticks. Invalidate its
        // action before the animation; normal setDead keeps its original order.
        if (stopAi) setAiRunning(false);
        CIOThreadCallback.getInstance().cancelNpcAction(this);
        CNPCServer.getInstance().unregister(this);
    }

    protected void transform(CNPCClassConst npcTemplate) {
        int transformGfxId = getNpcTemplate().getTransformGfxId();
        if (transformGfxId != 0) {
            SC_SkillSound.broadcast(this, getId(), transformGfxId);
        }
        StopRegeneration();
        CopyFrom(npcTemplate);
        StartRegeneration();
        sendShape(getCurrentSpriteId());
        try (var neighbors = CWorld.getInstance().GetNeighborUsers(this, -1)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                if (pc != null) {
                    onPerceive(pc);
                }
            }
        }
    }

    public void setRest(boolean resting) {
        _restUntilNanos = resting ? REST_INDEFINITELY : 0L;
    }

    protected final void pauseForDialog() {
        long previous;
        long deadline;
        do {
            previous = _restUntilNanos;
            deadline = System.nanoTime() + DIALOG_REST_NANOS;
            if (deadline == 0L || deadline == REST_INDEFINITELY) ++deadline;
        } while (!REST_UNTIL.compareAndSet(this, previous, deadline));
    }

    public boolean isRest() {
        for (;;) {
            final long deadline = _restUntilNanos;
            if (deadline == 0L) return false;
            if (deadline == REST_INDEFINITELY || System.nanoTime() - deadline < 0L) return true;
            if (REST_UNTIL.compareAndSet(this, deadline, 0L)) return false;
        }
    }

    public boolean isResurrect() {
        return _isResurrect;
    }

    public void setResurrect(boolean flag) {
        _isResurrect = flag;
    }

    @Override
    public synchronized void resurrect(int hp) {
        // Do not reopen a life while its XP/drop/inventory settlement owns it.
        if (_destroyed || _corpseDeleteStarted || _deathProcessing || isSpawnRetired()) {
            return;
        }
        if (isDead() && CDominanceSpawn.IsConfiguredBoss(this)) {
            CDominanceSpawn.Resurrect(this, () -> resurrectNpc(hp));
        } else {
            resurrectNpc(hp);
        }
    }

    // Caller owns the NPC monitor. Only odd generations have an armed timer.
    private void cancelCorpseTimer() {
        if ((_corpseTimerGeneration & 1) != 0) {
            ++_corpseTimerGeneration;
        }
        _corpseQueuedGeneration = 0;
    }

    private void resurrectNpc(int hp) {
        if (isDead()) {
            // Retire the previous life's targets before reopening its inbox.
            // A delayed owner cancellation must not clear a resurrected NPC.
            allTargetClear();
            _deathProcessing = false;
            clearNpcChats();
        }
        super.resurrect(hp);        
        CSkillUse.cast(
                null,
                CSkillId.CANCELLATION,
                 getId(), getX(), getY(),
                null,
                0,
                CSkillUse.TYPE_LOGIN, this);
    }

    protected void startDeleteTimer() {
        final int generation;
        synchronized (this) {
            if (_destroyed || _corpseDeleteStarted || !isDead() || _deathProcessing
                    || (_corpseTimerGeneration & 1) != 0) {
                return;
            }
            generation = ++_corpseTimerGeneration;
        }

        final long delayMs = isSpawnRetired() ? 1L
                : Math.max(1L, (long) MapsTable.getInstance().get_monster_respawn_seconds(getMapId()));
        CIOThreadCallback.getInstance().scheduleNpcTimer(this, TIMER_CORPSE_DELETE, generation, delayMs);
    }

    private volatile CItemDigest _itemDigest;

    private CItemDigest GetItemDigest() {
        if (_destroyed || isDead() || isDeathProcessing() || getCurrentHp() <= 0
                || getInventoryIfPresent() == null) return null;
        CItemDigest d = _itemDigest;
        if (d == null) {
            synchronized (this) {
                if (_destroyed || isDead() || isDeathProcessing() || getCurrentHp() <= 0
                        || getInventoryIfPresent() == null) return null;
                d = _itemDigest;
                if (d == null) _itemDigest = d = new CItemDigest(this);
            }
        }
        return d;
    }

    public void setDigestItem(CItem item) {
        if (item == null) return;
        final int seconds = getNpcTemplate().get_digestitem();
        if (seconds <= 0) return;
        final CItemDigest d = GetItemDigest();
        if (d != null) d.Add(item, seconds);
    }

    public void setDigestItem(CItem item, int acquiredCount) {
        if (item == null || acquiredCount <= 0) return;
        final int seconds = getNpcTemplate().get_digestitem();
        if (seconds <= 0) return;
        final CItemDigest d = GetItemDigest();
        if (d != null) d.Add(item, acquiredCount, seconds);
    }

    /** NPC owner dispatch also covers subclasses with their own TimerExpired. */
    public final boolean handleDigestTimer(int timerId, int generation) {
        if (timerId != CItemDigest.TIMER_DIGEST) return false;
        final CItemDigest d = _itemDigest;
        if (d != null) d.TimerExpired(generation);
        return true;
    }

    public final void cancelDigestItems() {
        final CItemDigest d = _itemDigest;
        if (d != null) d.Clear();
    }

    public void checkDigestExpiry() {
        final CItemDigest d = _itemDigest;
        if (d != null) d.CheckExpired();
    }

    public boolean isInMobGroup() {
        return getMobGroupInfo() != null;
    }

    public CMobGroupInfo getMobGroupInfo() {
        return _mobGroupInfo;
    }

    public void setMobGroupInfo(CMobGroupInfo m) {
        _mobGroupInfo = m;
    }

    // Published before the volatile group reference by CMobGroupInfo.
    // Slots do not change while a member is attached.
    public int getFormationIndex() {
        return _formationIndex;
    }

    public void setFormationIndex(int index) {
        _formationIndex = index;
    }

    public int getMobGroupId() {
        final CMobGroupInfo group = _mobGroupInfo;
        return group != null ? group.getGroupId() : _mobGroupId;
    }

    public void setMobGroupId(int i) {
        _mobGroupId = i;
    }

    public void startChat(int chatTiming) {
        if (chatTiming == CHAT_TIMING_GAME_TIME) {
            requestTimedChatRefresh();
            return;
        }
        final CNpcChat definition = NpcChatTable.getInstance().find(getNpcTemplate().get_npcId(), chatTiming);
        if (definition == null) return;

        synchronized (this) {
            final long smartId = CWorld.getInstance().smartIdOf(this);
            if (_destroyed || getHiddenStatus() != HIDDEN_STATUS_NONE || smartId == 0L) return;
            if ((chatTiming == CHAT_TIMING_APPEARANCE || chatTiming == CHAT_TIMING_HIDE) && isDead()) return;
            if (chatTiming == CHAT_TIMING_DEAD && !isDead()) return;
            if (_npcChats == null) _npcChats = new NpcChatSchedule();
            _npcChats.AddTimerEx(new TimerData(definition, npcEventEpoch(), System.currentTimeMillis(), smartId));
        }
        CNPCServer.getInstance().register(this);
    }

    /** Publish through the existing coalesced NPC register command. No work for ordinary NPCs. */
    public final void requestTimedChatRefresh() {
        final var table = NpcChatTable.current();
        final CNPCClassConst template = getNpcTemplate();
        final boolean configured = getId() > 0 && table != null && template != null
                && table.getTemplateGameTime(template.get_npcId()) != null;
        requestTimedChatRefresh(configured);
    }

    /** Invalidate the prior SmartID without allocating state when an NPC is removed. */
    public final void retireTimedChatRegistration() {
        requestTimedChatRefresh(false);
    }

    private void requestTimedChatRefresh(boolean configured) {
        if (!configured && _npcChats == null) return;
        synchronized (this) {
            if (_destroyed) return;
            if (_npcChats == null) {
                if (!configured) return;
                _npcChats = new NpcChatSchedule();
            } else if (!configured && !_npcChats.hasTimedState()) {
                return;
            }
            _npcChats.requestRefresh();
        }
        CNPCServer.getInstance().register(this);
    }

    /** Called by the owner when draining its existing register queue. */
    public final void refreshTimedChatFromOwner(long nowMs) {
        final NpcChatSchedule pending = _npcChats;
        if (pending == null || !pending.needsRefresh()) return;
        synchronized (this) {
            final NpcChatSchedule current = _npcChats;
            if (current == null || !current.needsRefresh()) return;
            current.refresh(this, nowMs);
            if (current.isEmpty()) _npcChats = null;
        }
    }

    private synchronized void clearNpcChats() {
        final NpcChatSchedule previous = _npcChats;
        _npcChats = null;
        if (previous != null && previous.hasTimedState()) CNPCServer.getInstance().register(this);
    }

    public final long npcChatDeadlineMs() {
        final NpcChatSchedule schedule = _npcChats;
        return schedule == null || _destroyed ? 0L : schedule.deadline();
    }

    /** The daily trigger and one due line share the NPC's existing wheel visit. */
    public final void tickNpcChat(long nowMs) {
        if (!CNPCServer.getInstance().isOwnerThread(this)) return;
        final NpcChatSchedule schedule;
        final TimerData timer;
        final long smartId;
        synchronized (this) {
            schedule = _npcChats;
            if (schedule == null || _destroyed) return;
            smartId = CWorld.getInstance().smartIdOf(this);
            if (smartId == 0L) {
                _npcChats = null;
                return;
            }
            timer = schedule.takeDue(this, nowMs);
            if (timer == null) {
                if (schedule.isEmpty()) _npcChats = null;
                return;
            }
        }
        final long delay = timer.TimerExpired(this);
        synchronized (this) {
            if (_npcChats != schedule) return;
            if (delay > 0L && timer.isValid(this) && CWorld.getInstance().smartIdOf(this) == smartId) {
                timer.deadlineMs = System.currentTimeMillis() + delay;
                schedule.AddTimerEx(timer);
            }
            if (schedule.isEmpty()) _npcChats = null;
        }
    }

    public void set_num(int num) {
        this.num = num;
    }

    public int get_num() {
        return num;
    }

    public void deleteRe() {
        synchronized (this) {
            if (_destroyed) {
                return;
            }
            _destroyed = true;
            clearNpcChats();
            _corpseDeleteStarted = true;
            cancelCorpseTimer();
        }

        final CMobGroupInfo group = getMobGroupInfo();
        if (group != null) {
            group.removeMember(this);
        }

        // Retire the owner wheel even when no regen/chat deadline was active.
        CNPCServer.getInstance().unregister(this);

        cancelDigestItems();
        CInventory inv = _inventory;
        if (inv != null) {
            inv.clearItems();
        }
        allTargetClear();
        _master = null;

        CWorld.getInstance().leaveAndRemoveObject(this);
        try (var players = CWorld.getInstance().GetRecognizeUsers(this)) {
            if (players.size() > 0) {
                try (var shared = new CAsyncSendConstBuffer(
                        SC_RemoveObject.nativeWriter(getId()), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                    for (int index = 0; index < players.size(); index++) {
                        final User pc = players.get(index);
                        if (pc == null) continue;
                        pc.removeKnownObject(this);
                        final var client = pc.getNetConnection();
                        if (client != null && client.isConnected() && client.isClientConnected())
                            shared.send(client, pc.getId());
                    }
                }
            }
        }
        removeAllKnownObjects();
    }

    private boolean _isPassObject = true;

    public boolean isPassObject() {
        return _isPassObject;
    }

    public void setPassObject(boolean b) {
        _isPassObject = b;
    }

    private volatile long _explosion_remain_time;
    private int explosionTimerGeneration;
    private boolean explosionNoticeSent;

    public long getExplosionTime() {
        return _explosion_remain_time;
    }

    public void setExplosionTime(long l) {
        _explosion_remain_time = l;
    }

    public synchronized void startExplosionTime(long l) {
        int generation = explosionTimerGeneration + 1;
        if (generation == 0) generation = 1;
        if (!CIOThreadCallback.getInstance().tryScheduleNpcTimer(
                this, TIMER_EXPLOSION_NOTICE, generation, 1000L)) {
            throw new RejectedExecutionException("Explosion timer unavailable: " + getId());
        }
        explosionTimerGeneration = generation;
        explosionNoticeSent = false;
        setExplosionTime(l);
    }

    private void tickExplosionTime(int generation) {
        final long remaining;
        final boolean sendNotice;
        synchronized (this) {
            if (_destroyed || explosionTimerGeneration != generation) return;
            remaining = _explosion_remain_time - 1000L;
            sendNotice = !explosionNoticeSent && remaining <= 30_000L;
            explosionNoticeSent |= sendNotice;
            if (remaining > 0L && !isDead() && CIOThreadCallback.getInstance()
                    .tryScheduleNpcTimer(this, TIMER_EXPLOSION_NOTICE, generation, 1000L)) {
                setExplosionTime(remaining);
            } else {
                setExplosionTime(0L);
            }
        }
        if (sendNotice) SC_ExplosionNoti.broadcast(this, getId(), remaining);
    }

    public String getShopName() {
        return null;
    }

    public boolean isMovable() {
        return _npcTemplate.isMovable();
    }
    public boolean isActionable() {
        return _npcTemplate.isActionable();
    }
    public boolean isDynamic() {
        return _npcTemplate.isDynamic();
    }

    private short occMapId() {
        return (short) getMapId();
    }

    public void occupyNpcTileNow() {
        if (!shouldUseNpcOccupancy()) {
            return;
        }
        TileOccupancyNpc.getInstance().tryOccupyNow(getMap(), getX(), getY(), getId());
    }

    public void releaseNpcTileNow() {
        if (!shouldUseNpcOccupancy()) {
            return;
        }
        TileOccupancyNpc.getInstance().releaseNow(getMap(), getX(), getY(), getId());
    }

    private boolean reserveNpcDest(CMap terrain, int x, int y) {
        if (isPassableNpc() || isDead() || _destroyed) {
            return true;
        }
        return TileOccupancyNpc.getInstance().canMoveTo((short) terrain.getId(), x, y, getId(), 140L);
    }

    private void cancelNpcDestReserve(CMap terrain, int x, int y) {
        if (isPassableNpc()) {
            return;
        }
        TileOccupancyNpc.getInstance().cancelMove(terrain, x, y, getId());
    }

    /** Called by CWorld under the NPC/identity locks, after all move admission checks. */
    public final boolean commitNpcMove(int sx, int sy, int dx, int dy) {
        assert Thread.holdsLock(this);
        if (isPassableNpc()) {
            return true;
        }
        return TileOccupancyNpc.getInstance().commitMove(occMapId(), sx, sy, dx, dy, getId());
    }

    public boolean teleportNpcOcc(int oldMapId, int oldX, int oldY, int newMapId, int newX, int newY) {
        if (isPassableNpc()) {
            return true;
        }
        return TileOccupancyNpc.getInstance().teleportRelaxed(
                (short) oldMapId, oldX, oldY, (short) newMapId, newX, newY, getId());
    }

    public static final Class<?>[] OCCUPANCY_CLASSES = {
            CMonster.class, CSummon.class,  CCastleGuard.class, CGuardian.class, CGuard.class,
            CShopKeeper.class, CTeleporter.class, CDwarf.class, CPet.class, CPeople.class
    };
    
    public boolean shouldUseNpcOccupancy() {
        if (isPassableNpc()) {
            return false;
        }
        for (final Class<?> c : OCCUPANCY_CLASSES) {
            if (c.isInstance(this)) {
                return true;
            }
        }
        return false;
    }

    public boolean isPassableNpc() {
        return false;
    }

    /** Register only after the NPC has a canonical world identity. */
    public final synchronized void StartRegeneration() {
        if (_destroyed || isDead() || getId() <= 0) return;
        final CNPCClassConst template = getNpcTemplate();
        if (template == null) return;
        final long smartId = CWorld.getInstance().smartIdOf(this);
        if (smartId == 0L || _regenSmartId == smartId) return;

        final long now = System.currentTimeMillis();
        final int hpInterval = template.get_hprinterval();
        final int mpInterval = template.get_mprinterval();
        _nextHprAt = hpInterval > 0 && template.get_hpr() > 0 ? now + hpInterval : 0L;
        _nextMprAt = mpInterval > 0 && template.get_mpr() > 0 ? now + mpInterval : 0L;
        final long extra = this instanceof CPet companion
                ? companion.startCompanionRegeneration(now) : 0L;
        _regenSmartId = (_nextHprAt != 0L || _nextMprAt != 0L || extra != 0L) ? smartId : 0L;
        if (_regenSmartId != 0L) CNPCServer.getInstance().register(this);
    }

    public final synchronized void StopRegeneration() {
        if (_regenSmartId == 0L) return;
        _regenSmartId = 0L;
        _nextHprAt = 0L;
        _nextMprAt = 0L;
        if (this instanceof CPet companion) companion.stopCompanionRegeneration();
        // Recompute the existing wheel link, even when AI is asleep.
        CNPCServer.getInstance().register(this);
    }

    /** World removal/replacement can race a fresh registration. */
    public final synchronized void StopRegenerationIfUnregistered() {
        if (_regenSmartId != 0L && CWorld.getInstance().smartIdOf(this) != _regenSmartId) {
            StopRegeneration();
        }
    }

    public final long npcRegenerationDeadlineMs() {
        if (_regenSmartId == 0L || _destroyed || isDead()) return 0L;
        final long hp = _nextHprAt;
        final long mp = _nextMprAt;
        final long templateDeadline = hp == 0L ? mp : mp == 0L ? hp : Math.min(hp, mp);
        if (this instanceof CPet companion) {
            final long extra = companion.companionRegenerationDeadlineMs();
            if (extra != 0L && (templateDeadline == 0L || extra < templateDeadline)) return extra;
        }
        return templateDeadline;
    }

    /** Only the NPC owner may advance recovery deadlines or mutate resources. */
    public final synchronized void tickRegeneration(long nowMs) {
        if (!CNPCServer.getInstance().isOwnerThread(this) || _regenSmartId == 0L) return;
        if (_destroyed || isDead()
                || CWorld.getInstance().smartIdOf(this) != _regenSmartId) {
            StopRegeneration();
            return;
        }
        final CNPCClassConst template = getNpcTemplate();
        if (template == null) {
            StopRegeneration();
            return;
        }
        final long smartId = _regenSmartId;
        final CPet companion = this instanceof CPet companionNpc ? companionNpc : null;
        final int companionGeneration = companion == null ? 0 : companion.companionRegenerationGeneration();

        if (_nextHprAt != 0L && nowMs >= _nextHprAt) {
            final int interval = template.get_hprinterval();
            final int amount = template.get_hpr();
            _nextHprAt = interval > 0 && amount > 0 ? nowMs + interval : 0L;
            if (_nextHprAt != 0L && !isDeathProcessing()
                    && getCurrentHp() > 0 && getCurrentHp() < getMaxHp()) {
                applyNpcHpDelta(amount);
            }
        }

        // HP callbacks may change the NPC's incarnation or template.
        if (_regenSmartId != smartId || getNpcTemplate() != template || _destroyed || isDead()) return;
        if (companion != null && !companion.hasCompanionRegeneration(smartId, template, companionGeneration)) return;
        if (_nextMprAt != 0L && nowMs >= _nextMprAt) {
            final int interval = template.get_mprinterval();
            final int amount = template.get_mpr();
            _nextMprAt = interval > 0 && amount > 0 ? nowMs + interval : 0L;
            if (_nextMprAt != 0L && !isDeathProcessing() && getCurrentHp() > 0
                    && getCurrentMp() < getMaxMp()) {
                changeNpcMp(amount);
            }
        }
        if (companion != null) {
            companion.tickCompanionRegeneration(nowMs, smartId, template, companionGeneration);
        } else if (_nextHprAt == 0L && _nextMprAt == 0L) {
            StopRegeneration();
        }
    }
    
    public final void aiEngineClearQueuedWake() {
        _aiWakeQueued = 0;
    }

    public CCreature getTarget() { return _target; }

    private static int _instanceType = -1;

    @Override
    public int getObjectTypeMask() {
        return _instanceType == -1 ? _instanceType = super.getObjectTypeMask() | CObjectType.NPC : _instanceType;
    }

}
