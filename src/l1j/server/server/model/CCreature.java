package l1j.server.server.model;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;

import l1j.server.Config;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.animation.CSpriteTiming;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathInfo;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeShape;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Lawful;
import l1j.server.server.model.network.core.sc.packet.SC_PinkName;
import l1j.server.server.model.network.core.sc.packet.SC_Poison;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.packet.CServerPacket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.character.effect.poison.PoisonEffect;
import l1j.server.server.model.shop.dynamic.DynamicShopItem;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.utils.CPCParamDB;
import l1j.server.server.utils.IntRange;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_Weight;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_CHAR_STAT;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPECIAL_RESISTANCE_NOTI;
import l1j.server.server.utils.eKind;
import l1j.server.server.model.inventory.CInventory;
public class CCreature extends CWorldObject {
	private static final long serialVersionUID = 1L;
    private transient volatile int teleportPublicationRevision;

    public final int teleportPublicationRevision() { return teleportPublicationRevision; }
    final void advanceTeleportPublicationRevision() { ++teleportPublicationRevision; }

    private static final java.util.logging.Logger STAT_NOTICE_LOG =
            java.util.logging.Logger.getLogger(CCreature.class.getName());

    /** Notification failure never reverses or interrupts an already applied stat. */
    protected final void statNoticeFailed(String notice, RuntimeException failure) {
        STAT_NOTICE_LOG.log(java.util.logging.Level.WARNING,
                "Stat notice failed: " + notice + " actor=" + getId(), failure);
    }

    private void notifySpecialResistance(User pc) {
        try { SC_SPECIAL_RESISTANCE_NOTI.sendConstructed(pc, pc); }
        catch (RuntimeException failure) { statNoticeFailed("special-resistance", failure); }
    }

    private void notifyStatWeight(User pc) {
        try { SC_Weight.send(pc); }
        catch (RuntimeException failure) { statNoticeFailed("weight", failure); }
    }

    private static final int[] NO_ACQUIRED_SKILLS = {};
    private static final AtomicReferenceFieldUpdater<CCreature, int[]> ACQUIRED_SKILLS =
            AtomicReferenceFieldUpdater.newUpdater(CCreature.class, int[].class, "acquiredSkills");

    // Immutable, sorted snapshots let casts read without allocating or taking the user lock.
    private volatile int[] acquiredSkills = NO_ACQUIRED_SKILLS;

    public final boolean HaveSkill(int skillId) {
        return Arrays.binarySearch(acquiredSkills, skillId) >= 0;
    }

    /** L1 assigns one id per learnable skill, with no per-character upgrade level. */
    public final int GetAcquiredSkillLevel(int skillId) {
        return HaveSkill(skillId) ? 1 : 0;
    }

    public final boolean AcquireSkill(int skillId) {
        if (skillId <= 0) return false;
        int[] current;
        int[] updated;
        do {
            current = acquiredSkills;
            int found = Arrays.binarySearch(current, skillId);
            if (found >= 0) return false;
            int index = -found - 1;
            updated = new int[current.length + 1];
            System.arraycopy(current, 0, updated, 0, index);
            updated[index] = skillId;
            System.arraycopy(current, index, updated, index + 1, current.length - index);
        } while (!ACQUIRED_SKILLS.compareAndSet(this, current, updated));
        return true;
    }

    public final void AcquireSkills(int[] skillIds) {
        int[] current;
        int[] updated;
        do {
            current = acquiredSkills;
            updated = Arrays.copyOf(current, current.length + skillIds.length);
            System.arraycopy(skillIds, 0, updated, current.length, skillIds.length);
            updated = normalizeAcquiredSkills(updated);
        } while (!ACQUIRED_SKILLS.compareAndSet(this, current, updated));
    }

    public final int[] CopyAcquiredSkills() {
        return acquiredSkills.clone();
    }

    public final boolean DeleteAcquireSkill(int skillId) {
        int[] current;
        int[] updated;
        do {
            current = acquiredSkills;
            int index = Arrays.binarySearch(current, skillId);
            if (index < 0) return false;
            updated = current.length == 1 ? NO_ACQUIRED_SKILLS : new int[current.length - 1];
            System.arraycopy(current, 0, updated, 0, index);
            System.arraycopy(current, index + 1, updated, index, current.length - index - 1);
        } while (!ACQUIRED_SKILLS.compareAndSet(this, current, updated));
        return true;
    }

    /** Install a complete persisted snapshot on the owner during login or class change. */
    public final void RestoreAcquiredSkills(int[] skillIds) {
        if (skillIds.length == 0) {
            acquiredSkills = NO_ACQUIRED_SKILLS;
            return;
        }
        acquiredSkills = normalizeAcquiredSkills(skillIds.clone());
    }

    private static int[] normalizeAcquiredSkills(int[] sorted) {
        Arrays.sort(sorted);
        int count = 0;
        for (int skillId : sorted) {
            if (count == 0 || sorted[count - 1] != skillId) sorted[count++] = skillId;
        }
        return count == sorted.length ? sorted : Arrays.copyOf(sorted, count);
    }

    public final void DeleteAllAcquireSkills() {
        acquiredSkills = NO_ACQUIRED_SKILLS;
    }

	// 캐릭터 기본
	private String _name;
	private String _title;
	private int _level;
	private int _exp;
	private volatile int _currentHp;
    private static final AtomicIntegerFieldUpdater<CCreature> CURRENT_HP =
            AtomicIntegerFieldUpdater.newUpdater(CCreature.class, "_currentHp");
	private volatile int _currentMp;
    private static final AtomicIntegerFieldUpdater<CCreature> CURRENT_MP =
            AtomicIntegerFieldUpdater.newUpdater(CCreature.class, "_currentMp");


	// Common creature base, non-skill additions and cached effective limits.
	private int m_nBaseHP;
	private int m_nAddedHP;
	private volatile int m_nMaxHP;
	private int m_nBaseMP;
	private int m_nAddedMP;
	private volatile int m_nMaxMP;
	private int _lawful;
	private int _karma;
	private int m_nOrgMHit;
	private int m_nAddedMHit;
	private int m_nAddedMCriticalProb;
	// Signed 16-bit carry limit and armor reduction; signed 32-bit base magic hit.
	protected volatile long pumpedCarryArmorAndAccuracy;
	// 상태
	private int _heading; // ● 방향 0. 좌상 1. 상 2. 우상 3. 오른쪽 4. 우하 5. 하 6. 좌하 7. 좌
	private volatile int _moveSpeed; // ● 스피드 0. 통상 1. 헤이 파업 2. 슬로우
	private volatile int _braveSpeed; // ● 치우침 이브 상태 0. 통상 1. 치우침 이브
	private volatile PoisonEffect _poison;
	private static final AtomicReferenceFieldUpdater<CCreature, PoisonEffect> POISON =
			AtomicReferenceFieldUpdater.newUpdater(CCreature.class, PoisonEffect.class, "_poison");
	private volatile boolean _paralyzed;
	private volatile boolean curseParalyzed;
	private volatile boolean poisonParalyzed;
	private volatile CParalysis _paralysis;
	private static final AtomicReferenceFieldUpdater<CCreature, CParalysis> PARALYSIS =
			AtomicReferenceFieldUpdater.newUpdater(CCreature.class, CParalysis.class, "_paralysis");
	private volatile boolean _isDead;

	private volatile int lightRadius;
	private volatile boolean disposed;
	// CStats: original, permanent and equipment sources, shared by every creature.
	// Primary byte lanes store unsigned 0..255; PC and legacy NPC caps remain 127.
	volatile byte m_OriginalStatStr, m_StatStr;
	volatile byte m_OriginalStatDex, m_StatDex;
	volatile byte m_OriginalStatInt, m_StatInt;
	volatile byte m_OriginalStatWis, m_StatWis;
	volatile byte m_OriginalStatCon, m_StatCon;
	volatile byte m_OriginalStatCha, m_StatCha;
	// Keep exact non-skill sums. Equipment and world aura apply on different owners.
	private volatile int m_AddedStatStr, m_AddedStatDex, m_AddedStatInt;
	private volatile int m_AddedStatWis, m_AddedStatCon, m_AddedStatCha;
	private static final java.util.concurrent.atomic.AtomicIntegerFieldUpdater<CCreature>
			ADDED_STAT_STR = statAccumulator("m_AddedStatStr"),
			ADDED_STAT_DEX = statAccumulator("m_AddedStatDex"),
			ADDED_STAT_INT = statAccumulator("m_AddedStatInt"),
			ADDED_STAT_WIS = statAccumulator("m_AddedStatWis"),
			ADDED_STAT_CON = statAccumulator("m_AddedStatCon"),
			ADDED_STAT_CHA = statAccumulator("m_AddedStatCha");

	private static java.util.concurrent.atomic.AtomicIntegerFieldUpdater<CCreature> statAccumulator(String field) {
		return java.util.concurrent.atomic.AtomicIntegerFieldUpdater.newUpdater(CCreature.class, field);
	}
	volatile long m_SkillPrimaryStats;
	int m_nStatSp;
	volatile int m_nSkillSp;
	// BEGIN shared resistance sources (CCreature)
	volatile int m_nOrgMDefend;
	volatile int m_nAddedMDefend;
    // Base MR and skill publications stay inline. Equipment and other non-skill
    // resistance modifiers are uncommon on NPCs and start at zero.
    private volatile CSharedCreatureData m_data;
    private static final AtomicReferenceFieldUpdater<CCreature, CSharedCreatureData> CREATURE_DATA =
            AtomicReferenceFieldUpdater.newUpdater(CCreature.class, CSharedCreatureData.class, "m_data");

    private static final class CSharedCreatureData implements java.io.Serializable {
        private static final long serialVersionUID = 1L;

        // Retain full signed sums. Only the public getters apply combat caps.
        volatile int m_nFireResist, m_nWaterResist, m_nWindResist, m_nEarthResist;
        volatile int m_nPvpDamageReduction, m_nPvpDamage, m_nFouDamage, m_nAinEfficiency;
        volatile int m_nPotionRecoveryAmount, m_nPotionRecoveryRate, m_nHealDefence;
        volatile int m_nResistAbility, m_nResistSpirit, m_nResistDragon, m_nResistFear, m_nResistAll;
        volatile int m_nPierceAbility, m_nPierceSpirit, m_nPierceDragon, m_nPierceFear, m_nPierceAll;

        synchronized void Reset() {
            m_nFireResist = m_nWaterResist = m_nWindResist = m_nEarthResist = 0;
            m_nPvpDamageReduction = m_nPvpDamage = m_nFouDamage = m_nAinEfficiency = 0;
            m_nPotionRecoveryAmount = m_nPotionRecoveryRate = m_nHealDefence = 0;
            m_nResistAbility = m_nResistSpirit = m_nResistDragon = m_nResistFear = m_nResistAll = 0;
            m_nPierceAbility = m_nPierceSpirit = m_nPierceDragon = m_nPierceFear = m_nPierceAll = 0;
        }
    }

    // One stable holder per modified creature. Reset in place so a writer
    // waiting on this holder can never apply its change to a detached copy.
    private CSharedCreatureData WritableCreatureData() {
        CSharedCreatureData data = m_data;
        if (data != null) return data;
        data = new CSharedCreatureData();
        return CREATURE_DATA.compareAndSet(this, null, data) ? data : m_data;
    }

	volatile int m_nSkillMDefend;
	volatile int m_nSkillPvp;
	volatile long m_SkillSpecialResistance;
	volatile int m_nSkillSpecialPenalty;
	volatile int m_nSkillSpecialPierce;
	volatile long m_SkillElemental;
	// END shared resistance sources
	private volatile int m_nBasePDefend;
	private int m_nAddedPDefend;
	private volatile int m_nSkillPDefend;
	private volatile int m_nPDefend;
	
	private int _status;
	// 대미지
	private int m_nOrgMeleeDamage;
	private int m_nOrgRangedDamage;
	private int m_nOrgMeleeHit;
	// Signed 16-bit values from low to high: melee hit, melee damage, ranged damage, ranged hit.
	private volatile long m_SkillWeapon;
	// Signed 16-bit ranged critical, magic critical, magic hit, and weapon hit rate.
	private volatile long m_SkillCombatRates;
	private int m_nOrgRangedHit;


	private int m_nOrgRangedCriticalProb = 0;
	private int m_nOrgMeleeCriticalProb = 0;
	private int m_nOrgMCriticalProb = 0;
	private int _summonre = 0;

	private volatile SkillEffectContainer _skillEffects;
	private int retiredSkillHeartbeatGeneration;
	
	private transient volatile CKnownObjectContainer _knownContainer;
	private static final AtomicReferenceFieldUpdater<CCreature, CKnownObjectContainer> KNOWN_CONTAINER =
			AtomicReferenceFieldUpdater.newUpdater(CCreature.class, CKnownObjectContainer.class, "_knownContainer");
	private CKnownObjectContainer knownContainer(boolean create) {
		CKnownObjectContainer index = _knownContainer;
		if (index != null || !create) return index;
		final CKnownObjectContainer fresh = new CKnownObjectContainer();
		return KNOWN_CONTAINER.compareAndSet(this, null, fresh) ? fresh : _knownContainer;
	}

	public boolean isPassive(int passiveId) {
		return false;
	}

	// Keep the two L1 magic channels separate: configured class/gear
	// bonuses and direct combat modifiers have different formula consumers.
	public final void addBaseMagicHitUp(int i) {
		m_nAddedMHit += i;
	}

	public final int getBaseMagicHitUp() {
		return m_nAddedMHit + (int) (pumpedCarryArmorAndAccuracy >>> 32);
	}

	public final int getTotalMagicHitup() {
		final int base = this instanceof User pc
				? pc.getBaseMagicHitByLevelClass() + pc.getMagicHitByInt() : 0;
		return base + getBaseMagicHitUp();
	}

	public final void addBaseMagicCritical(int i) {
		m_nAddedMCriticalProb += i;
	}

	public final int getBaseMagicCritical() {
		final int base = this instanceof User pc ? pc.getBaseMagicCriByLevelClass() : 0;
		return base + m_nAddedMCriticalProb;
	}

	public int getMagicHit() {
		return m_nOrgMHit + (short) (m_SkillCombatRates >>> 32);
	}

	protected final int getPumpedWeaponHitRate() {
		return (short) (m_SkillCombatRates >>> 48);
	}
	
	public void addMagicHit(int i) {
		this.m_nOrgMHit += i;
	}

	public void dispose() {
        synchronized (this) {
            _ncPassingPos = null;
            _ncPassingNext = 0;
            _ncPassingCount = 0;
        }
        _ncAttackLeaderId = null;
		clearSkillEffectTimer();
		final CKnownObjectContainer known = KNOWN_CONTAINER.getAndSet(this, CKnownObjectContainer.CLOSED);
		if (known != null && known != CKnownObjectContainer.CLOSED) known.close();

		disposed = true;
		disposeShopInfo();
	}

	public CCreature() {
		_level = 1;
	}


    // Allocate only when a creature actually moves or is chased. All movement
    // history reads/writes are protected by this character's monitor; leader
    // CAS uses an int-array VarHandle for cross-CIO owner safety.
    private static final int NC_PASSING_CAPACITY = 15;
    private static final VarHandle NC_LEADER_SLOT =
            MethodHandles.arrayElementVarHandle(int[].class);
    // Most NPC tile coordinates fit in two unsigned 16-bit halves.
    private transient Object _ncPassingPos; // int[] for compact tiles, long[] for full coordinates
    private transient int _ncPassingNext;
    private transient int _ncPassingCount;
    private transient int _ncPassingMap = -1;
    private transient volatile int[] _ncAttackLeaderId;

    public final synchronized void ResetPassingPos(
            final int x, final int y, final int mapId) {
        if (_ncPassingPos != null) {
            _ncPassingNext = 0;
            _ncPassingCount = 0;
            _ncPassingMap = mapId;
        }
    }

    public final synchronized void AddPassingPos(final int fromX,
            final int fromY, final int toX, final int toY, final int mapId) {
        if (fromX == toX && fromY == toY) return;
        Object passing = _ncPassingPos;
        final boolean fits = ((fromX | fromY | toX | toY) >>> 16) == 0;
        if (passing == null) {
            passing = fits && this instanceof CNPC
                    ? new int[NC_PASSING_CAPACITY] : new long[NC_PASSING_CAPACITY];
            _ncPassingPos = passing;
        } else if (!fits && passing instanceof int[] compact) {
            final long[] wide = new long[NC_PASSING_CAPACITY];
            for (int i = 0; i < wide.length; i++) {
                wide[i] = unpackPassingTile(compact[i]);
            }
            passing = wide;
            _ncPassingPos = passing;
        }
        final long from = PathNodeWorld.pack(fromX, fromY);
        final long to = PathNodeWorld.pack(toX, toY);
        final int previous = (_ncPassingNext + NC_PASSING_CAPACITY - 1)
                % NC_PASSING_CAPACITY;
        if (_ncPassingMap != mapId || _ncPassingCount == 0
                || readPassingPos(passing, previous) != from) {
            // A teleport or an intervening relocation invalidates old paths.
            _ncPassingMap = mapId;
            _ncPassingNext = 1;
            _ncPassingCount = 1;
            writePassingPos(passing, 0, from);
        }

        final int prev = (_ncPassingNext + NC_PASSING_CAPACITY - 1)
                % NC_PASSING_CAPACITY;
        final int older = (_ncPassingNext + NC_PASSING_CAPACITY - 2)
                % NC_PASSING_CAPACITY;
        if (_ncPassingCount >= 2) {
            final long olderPos = readPassingPos(passing, older);
            final int olderX = PathNodeWorld.unpackX(olderPos);
            final int olderY = PathNodeWorld.unpackY(olderPos);
            final long dx = (long) fromX - toX;
            final long dy = (long) fromY - toY;
            // The original threshold is 1024 world units, or 64 L1 tiles.
            if (dx * dx + dy * dy < 64L * 64L) {
                final CMap map = getMap();
                if (map != null && PathNodeWorld.moveStraight(
                        map, olderX, olderY, toX, toY)) {
                    writePassingPos(passing, prev, to);
                    return;
                }
            }
        }

        writePassingPos(passing, _ncPassingNext, to);
        _ncPassingNext = (_ncPassingNext + 1) % NC_PASSING_CAPACITY;
        if (_ncPassingCount < NC_PASSING_CAPACITY) ++_ncPassingCount;
    }

    private static long unpackPassingTile(int tile) {
        return PathNodeWorld.pack(tile >>> 16, tile & 0xffff);
    }

    private static long readPassingPos(Object passing, int index) {
        return passing instanceof int[] compact
                ? unpackPassingTile(compact[index]) : ((long[]) passing)[index];
    }

    private static void writePassingPos(Object passing, int index, long position) {
        if (passing instanceof int[] compact) {
            compact[index] = (PathNodeWorld.unpackX(position) << 16) | PathNodeWorld.unpackY(position);
        } else {
            ((long[]) passing)[index] = position;
        }
    }

    public final synchronized int GetPassingPosList(final long[] output) {
        final Object passing = _ncPassingPos;
        if (output == null || output.length < NC_PASSING_CAPACITY
                || passing == null || _ncPassingCount == 0
                || _ncPassingMap != getMapId()) {
            return 0;
        }
        final int last = (_ncPassingNext + NC_PASSING_CAPACITY - 1)
                % NC_PASSING_CAPACITY;
        final long current = readPassingPos(passing, last);
        // Do not surface pre-teleport history if relocation skipped Reset().
        if (Math.max(Math.abs(PathNodeWorld.unpackX(current) - getX()),
                     Math.abs(PathNodeWorld.unpackY(current) - getY())) > 1) {
            return 0;
        }
        int index = last;
        for (int i = 0; i < _ncPassingCount; i++) {
            output[i] = readPassingPos(passing, index);
            index = (index + NC_PASSING_CAPACITY - 1) % NC_PASSING_CAPACITY;
        }
        return _ncPassingCount;
    }

    public final int GetMyPositionFrom(final CCreature other) {
        if (other == null) return 1;
        final double angle = Math.atan2(
                (double) getY() - other.getY(),
                (double) getX() - other.getX());
        final int pos = 2 - (int) (angle / Math.PI * -2.0d);
        return Math.max(1, Math.min(4, pos));
    }

    public final int GetAttackLeaderId(final int position) {
        final int[] leaders = _ncAttackLeaderId;
        return leaders != null && position >= 1 && position <= 4
                ? (int) NC_LEADER_SLOT.getVolatile(leaders, position) : 0;
    }

    public final boolean SetAttackLeaderRelated(final CNPC actor,
            final int expectedId) {
        if (actor == null || actor.getId() == 0) return false;
        final int position = actor.GetMyPositionFrom(this);
        int[] leaders = _ncAttackLeaderId;
        if (leaders == null) {
            synchronized (this) {
                leaders = _ncAttackLeaderId;
                if (leaders == null) {
                    leaders = new int[5];
                    _ncAttackLeaderId = leaders;
                }
            }
        }
        return NC_LEADER_SLOT.compareAndSet(
                leaders, position, expectedId, actor.getId());
    }

    public final void AbandonAttackLeaderOf(final CNPC actor) {
        if (actor == null) return;
        final int[] leaders = _ncAttackLeaderId;
        if (leaders == null) return;
        final int id = actor.getId();
        for (int position = 1; position <= 4; position++) {
            NC_LEADER_SLOT.compareAndSet(leaders, position, id, 0);
        }
    }

    public final boolean IsCloserThan(final CCreature leader,
            final CCreature target) {
        if (leader == null) return true;
        if (target == null || getMapId() != target.getMapId()
                || leader.getMapId() != target.getMapId()) return false;
        final long dx = (long) getX() - target.getX();
        final long dy = (long) getY() - target.getY();
        final long bx = (long) leader.getX() - target.getX();
        final long by = (long) leader.getY() - target.getY();
        return dx * dx + dy * dy < bx * bx + by * by
                && PathNodeWorld.moveStraight(
                        getMap(), getX(), getY(), leader.getX(), leader.getY());
    }

    public final long GetPassingPosOnSight(final CNPC actor,
            final int destinationX, final int destinationY,
            final long[] targetPassing, final long[] leaderPassing) {
        if (actor == null || targetPassing == null || leaderPassing == null
                || actor.isDead() || isDead()
                || actor.getMapId() != getMapId()) {
            return PathNodeWorld.NO_PATH;
        }
        final CMap map = actor.getMap();
        if (map == null || map.isNull()) return PathNodeWorld.NO_PATH;
        final int mapId = actor.getMapId();
        final int sx = actor.getX();
        final int sy = actor.getY();
        final int tx = getX();
        final int ty = getY();
        final int actorId = actor.getId();
        final WorldCollisionHash collision = WorldCollisionHash.getInstance();

        if (PathNodeWorld.moveStraight(
                map, sx, sy, destinationX, destinationY)
                && collision.canEnter(
                        (short) mapId, destinationX, destinationY, actorId)
                && (sx != destinationX || sy != destinationY)) {
            return PathNodeWorld.pack(destinationX, destinationY);
        }

        final int count = GetPassingPosList(targetPassing);
        for (int i = 0; i < count; i++) {
            final long point = targetPassing[i];
            final int x = PathNodeWorld.unpackX(point);
            final int y = PathNodeWorld.unpackY(point);
            if ((x != sx || y != sy) && map.isPassable(x, y)
                    && collision.canEnter((short) mapId, x, y, actorId)
                    && PathNodeWorld.moveStraight(map, sx, sy, x, y)
                    && PathNodeWorld.moveStraight(map, x, y, tx, ty)) {
                return point;
            }
        }

        int goalX = tx;
        int goalY = ty;
        if (actor instanceof CMonster) {
            final int position = actor.GetMyPositionFrom(this);
            final int leaderId = GetAttackLeaderId(position);
            final CWorldObject leaderObject = leaderId == 0
                    ? null : CWorld.getInstance().findObject(leaderId);
            if (leaderObject instanceof CMonster
                    && leaderObject != actor) {
                final CMonster leader = (CMonster) leaderObject;
                if (!leader.isDead() && leader.getCurrentHp() > 0
                        && leader.isMovable()
                        && leader.getMapId() == mapId
                        && leader.getTarget() == this) {
                    final int n = leader.GetPassingPosList(leaderPassing);
                    for (int i = 0; i < n; i++) {
                        final long point = leaderPassing[i];
                        final int x = PathNodeWorld.unpackX(point);
                        final int y = PathNodeWorld.unpackY(point);
                        if ((x != sx || y != sy) && map.isPassable(x, y)
                                && collision.canEnter((short) mapId,
                                        x, y, actorId)
                                && PathNodeWorld.moveStraight(
                                        map, sx, sy, x, y)) {
                            return point;
                        }
                    }
                    if (n != 0) {
                        goalX = PathNodeWorld.unpackX(leaderPassing[0]);
                        goalY = PathNodeWorld.unpackY(leaderPassing[0]);
                    }
                }
            }
        }

        final long graphPoint = PathNodeWorld.getInstance().pathFind(
                mapId, sx, sy, goalX, goalY,
                PathNodeWorld.SEARCH_LIMIT_LONG);
        if (graphPoint != PathNodeWorld.NO_PATH) {
            return graphPoint;
        }
        for (int i = 0; i < count; i++) {
            final long point = targetPassing[i];
            final int x = PathNodeWorld.unpackX(point);
            final int y = PathNodeWorld.unpackY(point);
            if ((x != sx || y != sy) && map.isPassable(x, y)
                    && collision.canEnter((short) mapId, x, y, actorId)
                    && PathNodeWorld.moveStraight(map, sx, sy, x, y)) {
                return point;
            }
        }
        return PathNodeWorld.NO_PATH;
    }

	public double getCurrentHpPercent() {
		return (100D / (double) getMaxHp()) * (double) getCurrentHp();
	}

	public double getCurrentMpPercent() {
		return (100D / (double) getMaxMp()) * (double) getCurrentMp();
	}

	public int getLongLocation() {
		int pt = (getX() << 16) & 0xffff0000;
		pt |= (getY() & 0x0000ffff);
		return pt;
	}

	public int getLongLocationReverse() {
		int pt = (getY() << 16) & 0xffff0000;
		pt |= (getX() & 0x0000ffff);
		return pt;
	}

	private int _effectedDG = 0;
	private int _effectedER = 0;
	// ER in the low half, DG in the high half.
	private volatile int pumpedEvasion;

	public void addDg(int i) {
		_effectedDG += i;
	}
	

	public int getDg() {
		return _effectedDG + GetPDefendEvasion(m_nPDefend) + (pumpedEvasion >> 16);
	}



	// Intrinsic L1 stat contributions, shared by PC and NPC. Equipment,
	// class/level, target-dependent effects and random rolls remain with their owners.
	// Class/level parameters are immutable shared rows in CPCParamDB.
	// NPCs retain their template-owned values; they do not receive PC class bonuses.
	private int GetBaseParam(int field) {
		return this instanceof User pc
				? CPCParamDB.GetBaseParam(field, pc.getType(), getLevel()) : 0;
	}
	public final int getBaseMeleeDmgByLevelClass() { return GetBaseParam(CPCParamDB.BASE_PATTACK); }
	public final int getBaseBowDmgByLevelClass() { return GetBaseParam(CPCParamDB.BASE_RANGED_PATTACK); }
	public final int getBaseMagicDmgByLevelClass() { return GetBaseParam(CPCParamDB.BASE_MATTACK); }
	public final int getBaseMeleeHitByLevelClass() { return GetBaseParam(CPCParamDB.BASE_PHIT); }
	public final int getBaseBowHitByLevelClass() { return GetBaseParam(CPCParamDB.BASE_RANGED_PHIT); }
	public final int getBaseMagicHitByLevelClass() { return GetBaseParam(CPCParamDB.BASE_MHIT); }
	public final int getBaseMeleeCriByLevelClass() { return GetBaseParam(CPCParamDB.BASE_PCRITICAL); }
	public final int getBaseBowCriByLevelClass() { return GetBaseParam(CPCParamDB.BASE_RANGED_PCRITICAL); }
	public final int getBaseMagicCriByLevelClass() { return GetBaseParam(CPCParamDB.BASE_MCRITICAL); }
	public final int getBasePvpDrByLevelClass() { return GetBaseParam(CPCParamDB.BASE_PVP_DR); }
	public final int getBaseMLByLevelClass() { return GetBaseParam(CPCParamDB.BASE_MAGIC_LEVEL); }

	public final int GetStatPAttack(boolean ranged) {
		if (this instanceof User) {
			return ranged ? CPCParamDB.rangedDamage(GetTotalStatDex(), GetStatDex())
					: CPCParamDB.meleeDamage(GetTotalStatStr(), GetStatStr());
		}
		return ranged ? CPCParamDB.원거리대미지(GetTotalStatDex())
				: CPCParamDB.근거리대미지(GetTotalStatStr());
	}

	public final int GetStatMCriticalProb() {
		return this instanceof User pc ? CPCParamDB.마법치명타(pc.GetTotalStatInt(), pc.GetStatInt())
				: CPCParamDB.마법치명타(GetTotalStatInt());
	}

	public final int GetStatCarryWeight() {
		return CPCParamDB.최대소지무게(GetTotalStatStr(), GetTotalStatCon());
	}

	public final int GetStatPDefend() {
		return CPCParamDB.물리방어력(GetTotalStatDex());
	}

	public final int GetStatMDefend(int classType) {
		return CPCParamDB.마법방어(classType, GetTotalStatWis());
	}

	public final int GetStatHPRegen() {
		return CPCParamDB.피회복틱(GetStatCon());
	}

	public final int GetStatMPRegen() {
		return CPCParamDB.naturalMpRegen(getLevel(), GetTotalStatWis(), GetStatWis());
	}

	private int getDefaultER() {
		return CPCParamDB.원거리회피(GetTotalStatDex());
	}

	private int getEffectedER() {
		return _effectedER + (short) pumpedEvasion;
	}

	public void addEffectedER(int i) {
		_effectedER += i;
	}

	public int getTotalER() {
		int er = 0;
		er += getDefaultER();
		er += getEffectedER();
		er += GetPDefendEvasion(m_nPDefend);
		if (er < 0) {
			er = 0;
		} else {
			if (hasSkillEffect(CSkillId.STRIKER_GALE)) {
				er = er / 3;
			}
		}
		return er;
	}

	public void resurrect(int hp) {
	    if (!isDead()) {
	        return;
	    }

	    if (hp <= 0) {
	        hp = 1;
	    }

	    setCurrentHp(hp);
	    setDead(false);
	    setStatus(0);
	    this.CancelTransform();

        try (var neighbors = CWorld.getInstance().GetRecognizeUsers(this)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                if (pc == null) {
                    continue;
                }
                pc.outOfSight(this);
                if (pc.canSeeObject(this)) {
                    pc.inSight(this);
                }
            }
        }
	}

	public int getCurrentHp() {
		return _currentHp;
	}

	public void setCurrentHp(int i) {
        CURRENT_HP.set(this, Math.max(0, Math.min(i, getMaxHp())));
    }

    protected final int changeHpAtomic(long delta) {
        for (;;) {
            final int oldHp = CURRENT_HP.get(this);
            if (oldHp <= 0) return -1;
            final long value = (long) oldHp + delta;
            final int maxHp = getMaxHp();
            final int next = value <= 0 ? 0 : value >= maxHp ? maxHp : (int) value;
            if (CURRENT_HP.compareAndSet(this, oldHp, next)) return next;
        }
    }

    // Existing primitive HP atomic state, with the previous value retained in
    // the high word for callers that must keep health-change side effects.
    // No boxing or allocation. A negative result means HP was already zero.
    protected final long changeHpAtomicPair(long delta) {
        for (;;) {
            final int oldHp = CURRENT_HP.get(this);
            if (oldHp <= 0) return -1L;
            final long value = (long) oldHp + delta;
            final int maxHp = getMaxHp();
            final int next = value <= 0 ? 0 : value >= maxHp ? maxHp : (int) value;
            if (CURRENT_HP.compareAndSet(this, oldHp, next))
                return ((long) oldHp << 32) | (next & 0xFFFFFFFFL);
        }
    }

    protected static final long HP_DIVINE_THRESHOLD = -2L;
    protected static final long HP_DIVINE_RECOVERED = 1L << 31;
    protected static final long HP_DIVINE_HP_MASK = HP_DIVINE_RECOVERED - 1;

    /** Check the lethal boundary without writing HP until a recovery has been authorized. */
    protected final long changeHpAtomicPairForDivine(int damage, int threshold, boolean commitRecovery) {
        for (;;) {
            final int before = CURRENT_HP.get(this);
            if (before <= 0) return -1L;
            final int max = getMaxHp();
            final int projected = Math.clamp((long) before - damage, 0, max);
            final boolean rescued = damage > 0 && projected < before && projected <= threshold;
            if (rescued && !commitRecovery) return HP_DIVINE_THRESHOLD;
            final int after = rescued ? max : projected;
            if (CURRENT_HP.compareAndSet(this, before, after))
                return ((long) before << 32) | after | (rescued ? HP_DIVINE_RECOVERED : 0L);
        }
    }

	public int getCurrentMp() {
		return _currentMp;
	}

	public void setCurrentMp(int i) {
        _currentMp = Math.max(0, Math.min(i, getMaxMp()));
	}

    protected final void restoreLoginMpOverflow(int amount) {
        increaseMpAtomic(amount);
    }

    protected final boolean increaseMpAtomic(int amount) {
        if (amount <= 0) return false;
        int oldMp, next;
        do {
            oldMp = CURRENT_MP.get(this);
            next = Math.clamp((long) oldMp + amount, 0, getMaxMp());
            if (next == oldMp) return false;
        } while (!CURRENT_MP.compareAndSet(this, oldMp, next));
        return true;
    }

	public boolean isSleeped() {
		return CCreatureSkillMod.IsAsleep(this);
	}

	public boolean isParalyzed() {
		return _paralyzed || curseParalyzed || poisonParalyzed;
	}

	public void setParalyzed(boolean paralyzed) {
		_paralyzed = paralyzed;
	}

	public void setCurseParalyzed(boolean paralyzed) {
		curseParalyzed = paralyzed;
	}

	public void setPoisonParalyzed(boolean paralyzed) {
		poisonParalyzed = paralyzed;
	}

	public CParalysis getParalysis() {
		return _paralysis;
	}

	/** Claim one curse-paralysis lifetime before sending it to the owner. */
	public boolean claimParalysis(CParalysis effect) {
		return effect != null && PARALYSIS.compareAndSet(this, null, effect);
	}

	/** A late timer must never clear a newer paralysis lifetime. */
	public boolean clearParalysisIfSame(CParalysis effect) {
		return effect != null && PARALYSIS.compareAndSet(this, effect, null);
	}

	public void cureParalaysis() {
		final CParalysis effect = _paralysis;
		if (effect != null) effect.cure();
	}

	

	

	
	
	

	

	

	

	
	
	/**
	 * 시야 검색 순회 나중에 브로드캐스트 다 바꿀것 전체 순회가 아니라 시야 순회라 부하 급감.
	 * 
	 */
    

	

	public int[] getFrontLoc() {
		int[] loc = new int[2];
		int x = getX();
		int y = getY();
		int heading = getHeading();
		switch (heading) {
		case 0: { y--; } break;
		case 1: { x++; y--; } break;
		case 2: { x++; } break;
		case 3: { x++; y++; } break;
		case 4: { y++; } break;
		case 5: { x--; y++; } break;
		case 6: { x--; } break;
		case 7: { x--; y--; } break;
		default: break;
		}
		loc[0] = x;
		loc[1] = y;
		return loc;
	}

	public int targetDirection(int tx, int ty) {
		return targetDirection(getX(), getY(), tx, ty);
	}

	public int targetDirection(int fromX, int fromY, int tx, int ty) {
		float dis_x = Math.abs(fromX - tx);
		float dis_y = Math.abs(fromY - ty);
		float dis = Math.max(dis_x, dis_y);

		if (dis == 0)
			return getHeading();

		int avg_x = (int) Math.floor((dis_x / dis) + 0.59f);
		int avg_y = (int) Math.floor((dis_y / dis) + 0.59f);

		int dir_x = 0;
		int dir_y = 0;

		if (fromX < tx) dir_x = 1;
		if (fromX > tx) dir_x = -1;

		if (fromY < ty) dir_y = 1;
		if (fromY > ty) dir_y = -1;

		if (avg_x == 0) dir_x = 0;
		if (avg_y == 0) dir_y = 0;

		if (dir_x == 1 && dir_y == -1) return 1;
		if (dir_x == 1 && dir_y == 0) return 2;
		if (dir_x == 1 && dir_y == 1) return 3;
		if (dir_x == 0 && dir_y == 1) return 4;
		if (dir_x == -1 && dir_y == 1) return 5;
		if (dir_x == -1 && dir_y == 0) return 6;
		if (dir_x == -1 && dir_y == -1) return 7;
		if (dir_x == 0 && dir_y == -1) return 0;

		return getHeading();
	}

	public boolean glanceCheck(int targetX, int targetY) {
		if (this.getX() == targetX && this.getY() == targetY) {
			return true;
		}
		CMap map = getMap();
		if (map == null) return false;
		return map.isRayTraceable(this.getX(), this.getY(), targetX, targetY);
	}

	public boolean isAttackPosition(int x, int y, int range) {
		if (range >= 7) {
			if (getTileDistance(x, y) > range)
				return false;
		} else {
			if (getTileLineDistance(x, y) > range)
				return false;
		}
		return glanceCheck(x, y);
	}

	public boolean isAttackPosition(CCreature target, int range) {
		if (range >= 7) {
			if (getTileDistance(target) > range)
				return false;
		} else {
			if (getTileLineDistance(target) > range)
				return false;
		}
		return glanceCheck(target.getX(), target.getY()) && target.glanceCheck(getX(), getY());
	}

	public CInventory getInventory() {
		return null;
	}

	private SkillEffectContainer skillEffects(boolean create) {
		SkillEffectContainer effects = _skillEffects;

		if (effects == null && create) {
			/*
			 * create=true is reached only from the character CIO owner path
			 * (or the no-owner bootstrap/teardown fallback).
			 */
			effects = new SkillEffectContainer(this, retiredSkillHeartbeatGeneration);
			_skillEffects = effects;
		}

		return effects;
	}

	public void setSkillEffect(int skillId, int timeMillis) {
		CIOThreadCallback.getInstance()
				.submitCharacterSkillSet(this, skillId, timeMillis);
	}

	public void removeSkillEffect(int skillId) {
		CIOThreadCallback.getInstance()
				.submitCharacterSkillRemove(this, skillId, true);
	}

	public void killSkillEffectTimer(int skillId) {
		CIOThreadCallback.getInstance()
				.submitCharacterSkillRemove(this, skillId, false);
	}

	public void clearSkillEffectTimer() {
		CIOThreadCallback.getInstance()
				.submitCharacterSkillClear(this);
	}

	public boolean hasSkillEffect(int skillId) {
		final SkillEffectContainer effects = skillEffects(false);
		return effects != null && effects.contains(skillId);
	}

	public final long armorBreakSource() {
		final SkillEffectContainer effects = skillEffects(false);
		return effects == null ? 0L : effects.armorBreakSource();
	}

	/** Experience rewards read each flag in their original order, including across owners. */
	public final boolean hasExperienceBonusSkill(int bit) {
		return hasIndexedSkillEffect(bit);
	}

	/** Probe the existing effect index without creating a container on an idle creature. */
	public final boolean hasIndexedSkillEffect(long mask) {
		final SkillEffectContainer effects = skillEffects(false);
		return effects != null && effects.containsActiveSkillFlag(mask);
	}

    public final boolean hasIndexedStunExcept(int skillId) {
        final SkillEffectContainer effects = skillEffects(false);
        return effects != null && effects.containsStunExcept(skillId);
    }

    /** Character owner only. Query up to 64 consecutive IDs without creating a container. */
    public final long GetInfectedSkillMaskFromOwner(int first, int last) {
        final SkillEffectContainer effects = skillEffects(false);
        return effects == null ? 0L : effects.GetInfectedSkillMaskFromOwner(first, last);
    }

    public SkillEffectContainer.ActiveSnapshot snapshotSkillEffects(java.util.function.IntPredicate include,
            int firstSpriteEffect, int secondSpriteEffect) {
        final SkillEffectContainer effects = skillEffects(false);
        return effects == null ? SkillEffectContainer.ActiveSnapshot.EMPTY
                : effects.snapshotActive(include, firstSpriteEffect, secondSpriteEffect);
    }

	public int getSkillEffectTimeSec(int skillId) {
		final SkillEffectContainer effects = skillEffects(false);
		return effects == null ? -1 : effects.getRemainingTimeSec(skillId);
	}

	public void applySkillModifierFromOwner(int skillId, long captured) {
		ApplyInfectedSkillModifier(skillId, captured);
	}

    public final int ApplyInfectedSkillModifier(int skillId, long captured) {
        return skillEffects(true).ApplyInfectedSkillModifier(skillId, captured);
    }

    public final int RemoveInfectedSkillModifier(int skillId) {
        final SkillEffectContainer effects = skillEffects(false);
        return effects == null ? 0 : effects.RemoveInfectedSkillModifier(skillId);
    }

    public final CSkillEffect_p_aura getActiveAura() {
        var effects = skillEffects(false);
        return effects == null ? null : effects.getActiveAura();
    }

    public final CSkillEffect_p_aura getReceivedAura() {
        var effects = skillEffects(false);
        return effects == null ? null : effects.getReceivedAura();
    }

    public final void setActiveAuraFromOwner(CSkillEffect_p_aura source) {
        var effects = skillEffects(source != null);
        if (effects != null) effects.setActiveAura(source);
    }

    public final void setReceivedAuraFromOwner(CSkillEffect_p_aura source) {
        var effects = skillEffects(source != null);
        if (effects != null) effects.setReceivedAura(source);
    }

	public void applyPotentialModifierFromOwner(int hp, int mp, int mr, int sp, int er, int dg) {
		skillEffects(true).applyPotentialModifier(hp, mp, mr, sp, er, dg);
	}

	public boolean removeSkillModifierFromOwner(int skillId) {
		SkillEffectContainer effects = skillEffects(false);
		return effects != null && effects.removeSkillModifier(skillId, true);
	}

	public void validateSkillModifiersFromOwner() {
		SkillEffectContainer effects = skillEffects(false);
		if (effects != null) effects.validateSkillMod(true);
	}

	/**
	 * CIO owner-only mutation entry points.
	 */
	public void skillEffectSetFromOwner(int skillId, int timeMillis) {
		final SkillEffectContainer effects = skillEffects(true);

		if (effects.contains(skillId)) {
			// Widen before multiplying to keep this duration comparison safe
			// if the stored remaining-second range grows.
			final long remainingTimeMillis =
					(long) effects.getRemainingTimeSec(skillId) * 1000L;

			if (remainingTimeMillis >= 0
					&& (remainingTimeMillis < timeMillis || timeMillis == 0)) {

				if (skillId == CSkillId.DESPERADO) {
					effects.remove(skillId, true);
				} else if (!CSkillInfo.isManaged(skillId)) {
					effects.remove(skillId, false);
				}

				putSkillEffectFromOwner(effects, skillId, timeMillis);
			}
			return;
		}

		putSkillEffectFromOwner(effects, skillId, timeMillis);
	}

	/** Replace the lifetime of a recast effect without running its expiration handler. */
	public final void skillEffectRefreshFromOwner(int skillId, int timeMillis) {
		putSkillEffectFromOwner(skillEffects(true), skillId, timeMillis);
	}

    /** Preserve the Berserkers source together with its existing owner timer. */
    public final void applyBerserkersFromOwner(int timeMillis, boolean support) {
        if (timeMillis < 0) throw new IllegalArgumentException("Negative Berserkers lifetime");
        final SkillEffectContainer effects = skillEffects(true);
        effects.putBerserkers(timeMillis, support);
        effects.applySkillModifier(CSkillId.BERSERKERS, CSkillInfo.berserkersModifier(support));
        if (timeMillis > 0) CIOThreadCallback.getInstance().ensureCharacterSkillHeartbeatFromOwner(this);
    }

	public final void applyArmorBreakFromOwner(int timeMillis, long source) {
		skillEffects(true).putArmorBreak(timeMillis, source);
		CIOThreadCallback.getInstance().ensureCharacterSkillHeartbeatFromOwner(this);
	}

	private void putSkillEffectFromOwner(SkillEffectContainer effects, int skillId, int timeMillis) {
		effects.put(skillId, timeMillis);

		if (timeMillis > 0) {
			CIOThreadCallback.getInstance()
					.ensureCharacterSkillHeartbeatFromOwner(this);
		}
	}

    /** NPC transform applies neither its timer nor its sprite when deadline admission fails. */
    public final boolean replaceNpcTransformEffectFromOwner(int timeMillis) {
        if (!(this instanceof CNPC npc)) return false;
        SkillEffectContainer effects = skillEffects(true);
        if (timeMillis > 0) {
            int generation = effects.reserveTransformHeartbeat();
            if (generation != 0
                    && !CIOThreadCallback.getInstance().tryScheduleTransformHeartbeat(npc, generation)) {
                effects.releaseHeartbeat(generation);
                return false;
            }
        } else {
            effects.remove(CSkillId.SHAPE_CHANGE, false);
        }
        effects.put(CSkillId.SHAPE_CHANGE, timeMillis);
        return true;
    }

	public void skillEffectRemoveFromOwner(int skillId, boolean stop) {
		final SkillEffectContainer effects = skillEffects(false);
		if (effects != null && effects.remove(skillId, stop)
				&& (skillId == CSkillId.INVISIBILITY
						|| skillId == CSkillId.BLIND_HIDING)
				&& this instanceof User pc && !pc.isInvisble()) {
			NpcEventFactory.onPlayerVisibilityRestored(pc);
		}
	}

	public final void finishWardClaimFromOwner(int skillId, int generation) {
        final SkillEffectContainer effects = skillEffects(false);
        if (effects != null) effects.finishWardClaim(skillId, generation);
    }

    private boolean claimWard(int skillId, boolean stop) {
        final SkillEffectContainer effects = skillEffects(false);
        if (effects == null) return false;
        final int generation = effects.claimWard(skillId);
        if (generation == 0) return false;
        // A full owner queue may defer cleanup to the heartbeat. The ward is already inactive.
        CIOThreadCallback.getInstance().submitCharacterWardClaim(this, skillId, stop ? generation : -generation);
        return true;
    }

    public void skillEffectClearFromOwner() {
		final SkillEffectContainer effects = skillEffects(false);
		if (effects != null) {
			retiredSkillHeartbeatGeneration = effects.clear();
			_skillEffects = null;
		}
	}

	public int skillEffectHeartbeatTryArm() {
		final SkillEffectContainer effects = skillEffects(false);
		return effects == null ? 0 : effects.tryArmHeartbeat();
	}

	public boolean skillEffectHeartbeatValid(int generation) {
		final SkillEffectContainer effects = skillEffects(false);
		return effects != null && effects.isHeartbeatValid(generation);
	}

	public long skillEffectHeartbeatTick(int generation) {
		final SkillEffectContainer effects = skillEffects(false);
		return effects == null ? 0L : effects.onHeartbeat(generation);
	}

	public void skillEffectHeartbeatRelease(int generation) {
		final SkillEffectContainer effects = skillEffects(false);
		if (effects != null) {
			effects.releaseHeartbeat(generation);
		}
	}


	private volatile long _nextSkillTimeNs;

	public boolean isSkillDelay() {
	    final long until = _nextSkillTimeNs;
	    return until != 0L && System.nanoTime() - until < 0L;
	}

	public void setNextSkillDelay(int delayMs) {
	    if (delayMs <= 0) {
	        return;
	    }
	    _nextSkillTimeNs = System.nanoTime() + (long) delayMs * 1_000_000L;
	}
	
	/** CAS claim is the only cross-owner poison admission step. */
	public boolean claimPoison(PoisonEffect poison) {
		return poison != null && POISON.compareAndSet(this, null, poison);
	}

	/** Reject delayed effects for an earlier player session or an NPC that has already left the world. */
	public static boolean isStaleEffectTarget(CCreature target, int sessionStamp) {
		if (target instanceof User pc) {
			return pc.getSessionStamp() != sessionStamp
					|| pc.getCreatureController() == null
					|| pc.getCreatureController().actor() != pc;
		}
		return target instanceof CNPC npc && npc.isDestroyed();
	}

	/** A stale expiration must never remove a newer poison. */
	public boolean clearPoisonIfSame(PoisonEffect poison) {
		return poison != null && POISON.compareAndSet(this, poison, null);
	}

	public void setPoison(PoisonEffect poison) {
		_poison = poison;
	}

	public void curePoison() {
		final PoisonEffect poison = _poison;
		if (poison != null) poison.cure();
	}

	public PoisonEffect getPoison() {
		return _poison;
	}

	public void setPoisonEffect(int effectId) {
		SC_Poison.broadcastFast(this, getId(), effectId);
	}

	public int getZoneType() {
		return AreaBasedRule.zoneType(this);
	}

	public int getExp() {
		return _exp;
	}

	public void setExp(int exp) {
		_exp = exp;
	}

	public boolean knownsObject(CWorldObject obj) {
		final CKnownObjectContainer known = knownContainer(false);
		return known != null && known.contains(obj);
	}
	public Set<CWorldObject> getKnownObjects() {
		final CKnownObjectContainer known = knownContainer(false);
		return known == null ? Collections.emptySet() : known.objectsView();
	}
	public Set<User> getKnownPlayers() {
		final CKnownObjectContainer known = knownContainer(false);
		return known == null ? Collections.emptySet() : known.playersView();
	}
	/** Scoped recognition scan. Always release in finally on this thread. */
	public List<CWorldObject> borrowKnownObjects() {
		final CKnownObjectContainer index = knownContainer(false);
		return (index == null ? CKnownObjectContainer.CLOSED : index).borrowObjects();
	}

	public void releaseKnownObjects(List<CWorldObject> items) {
		CKnownObjectContainer.releaseObjects(items);
	}

	public List<User> borrowKnownPlayers() {
		final CKnownObjectContainer index = knownContainer(false);
		return (index == null ? CKnownObjectContainer.CLOSED : index).borrowPlayers();
	}

	public void releaseKnownPlayers(List<User> players) {
		CKnownObjectContainer.releasePlayers(players);
	}

	public void addKnownObject(CWorldObject obj) {
		if (obj == null) return;
		knownContainer(true).add(obj);
	}
	public void removeKnownObject(CWorldObject obj) {
		forgetKnownObject(obj);
	}
	protected final boolean forgetKnownObject(CWorldObject obj) {
		final CKnownObjectContainer known = knownContainer(false);
		return known != null && known.remove(obj);
	}
	public void removeAllKnownObjects() {
		final CKnownObjectContainer known = knownContainer(false);
		if (known != null) known.clear();
	}

	public String getName() {
		return _name;
	}

	public void setName(String s) {
		_name = s;
	}

	public int getLevel() {
		return _level;
	}

	public synchronized void setLevel(long level) {
		_level = (int) level;
		ValidateParameters(VB_MDEFEND | VB_PDEFEND);
	}

	private short m_sOrgHPRegen;
	private short m_sOrgMPRegen;
	// Signed 16-bit HP regen, MP regen, weapon damage rate, Impact probability.
	protected volatile long pumpedRegenAndWeaponRates;

	public final void setPumpedRegenAndWeaponRates(long value) {
		if (pumpedRegenAndWeaponRates != value) pumpedRegenAndWeaponRates = value;
	}

	public final short getHpr() {
		return (short) Math.max(0, m_sOrgHPRegen + (short) pumpedRegenAndWeaponRates);
	}

	public final void addHpr(int i) {
		m_sOrgHPRegen += i;
	}

	public final short getMpr() {
		return (short) Math.max(0, m_sOrgMPRegen + (short) (pumpedRegenAndWeaponRates >>> 16));
	}

	public final void addMpr(int i) {
		m_sOrgMPRegen += i;
	}

	private volatile long m_SkillHPMP;

	public final int setPumpedSkillModifiers(int hp, int mp, int ac, int mr,
            long primaryStats, long elementalResistance, int evasion, long weapon, long combatRates, int sp) {
        final boolean player = this instanceof User;
        final int oldMaxHp = player ? getMaxHp() : 0;
        final int oldMaxMp = player ? getMaxMp() : 0;
        final int oldAc = m_nPDefend;
        int notifications = 0;
        if (m_nSkillMDefend != mr || m_nSkillSp != sp) notifications |= NOTIFY_MAGIC;
        if (m_SkillElemental != elementalResistance || pumpedEvasion != evasion)
            notifications |= NOTIFY_DEFENSE;
        if ((short) pumpedEvasion != (short) evasion) notifications |= NOTIFY_ER;
        final long previous = m_SkillHPMP;
        final long updated = ((long) mp << 32) | Integer.toUnsignedLong(hp);
        if (previous != updated) m_SkillHPMP = updated;
        final long changedPrimary = m_SkillPrimaryStats ^ primaryStats;
        // Both lanes must be published before clamping a combined modifier.
        SetSkillPrimaryStats(primaryStats, false);
        if ((int) previous != hp) clampCurrentHp();
        if ((int) (previous >>> 32) != mp) clampCurrentMp();
        ApplySkillAc(ac);
        SetSkillMDefend(mr);
        SetSkillElemental(elementalResistance);
        if (pumpedEvasion != evasion) pumpedEvasion = evasion;
        if (m_SkillWeapon != weapon) m_SkillWeapon = weapon;
        if (m_SkillCombatRates != combatRates) m_SkillCombatRates = combatRates;
        SetSkillSp(sp);
        if (oldAc != m_nPDefend) notifications |= NOTIFY_DEFENSE;
        if (player && oldMaxHp != getMaxHp()) notifications |= NOTIFY_HP;
        if (player && oldMaxMp != getMaxMp()) notifications |= NOTIFY_MP;
        return ChangedPrimaryStats(changedPrimary) | notifications;
    }

	public final void NotifyPumpedSkillModifiers(int changedStats, boolean specialChanged, boolean carryChanged) {
        SendSkillStatusUpdate(changedStats, specialChanged, carryChanged);
    }

    public final int SendSkillStatusUpdate(int changedStats, boolean specialChanged, boolean carryChanged) {
        if (!(this instanceof User pc)) return 0;
        final int handled = NotifyStatBonuses(changedStats);
		if (specialChanged && !disposed) notifySpecialResistance(pc);
		if (carryChanged && (changedStats & (NOTIFY_STR | NOTIFY_CON)) == 0) notifyStatWeight(pc);
        return handled;
	}

    public record StatResetVitals(int hp, int mp) {}

    /** Project the normal maximums from a detached reset while preserving active bonuses. */
    public final StatResetVitals projectStatResetVitals(int baseHp, int baseMp, int con, int wis) {
        final long skill = m_SkillHPMP;
        int hp = Math.clamp((long) baseHp + m_nAddedHP + (int) skill, 1, 10_000_000);
        int mp = Math.clamp((long) baseMp + m_nAddedMP + (int) (skill >>> 32), 0, 10_000_000);
        if (this instanceof User) {
            hp += playerVitalBonus(ValidateStat(con, 0), GetAddedStatCon());
            mp += playerVitalBonus(ValidateStat(wis, 0), effectiveAddedStat(m_AddedStatWis, 24));
        }
        return new StatResetVitals(hp, mp);
    }

    private static int playerVitalBonus(int pureStat, int addedStat) {
        return CPCParamDB.pureHpMpBonus(pureStat) + temporaryVitalBonus(pureStat, addedStat);
    }

    /** Positive temporary CON/WIS adds half the pure stat per effective point. */
    public static int temporaryVitalBonus(int pureStat, int addedStat) {
        return pureStat / 2 * Math.clamp(addedStat, 0, 127 - pureStat);
    }

	public int getMaxHp() {
		final int delta = (int) m_SkillHPMP;
		int maxhp = delta == 0 ? m_nMaxHP : Math.clamp((long) m_nBaseHP + m_nAddedHP + delta, 1, 10_000_000);

        if (this instanceof User) maxhp += playerVitalBonus(GetStatCon(), GetAddedStatCon());
		return maxhp;
	}

	public final int getBaseMaxHp() {
		return m_nBaseHP;
	}

	/** Includes permanent companion growth, before transient skill and stat bonuses. */
	protected final int getBaseAndAddedMaxHp() {
		return m_nMaxHP;
	}

	public final void addBaseMaxHp(short i) {
        addBaseMaxHp(i, true);
	}

    /** Suppress intermediate packets for staged reset and multi-level growth. */
    public final void addBaseMaxHp(short i, boolean notify) {
        final int oldMax = notify && this instanceof User ? getMaxHp() : 0;
        m_nBaseHP = Math.max(1, Math.min(32767, m_nBaseHP + i));
        ValidateMaxHP();
        if (notify && this instanceof User pc && oldMax != getMaxHp())
            pc.PublishVitalChanges(true, false);
    }

	public void addMaxHp(int i) {
        final int oldMax = this instanceof User ? getMaxHp() : 0;
        m_nAddedHP += i;
        ValidateMaxHP();
        if (this instanceof User pc && oldMax != getMaxHp())
            pc.PublishVitalChanges(true, false);
    }

	public void setMaxHp(int hp) {
        final int oldMax = this instanceof User ? getMaxHp() : 0;
        if (this instanceof User) {
            m_nAddedHP = hp - m_nBaseHP;
        } else {
            m_nBaseHP = hp;
            m_nAddedHP = 0;
        }
        ValidateMaxHP();
        if (this instanceof User pc && oldMax != getMaxHp())
            pc.PublishVitalChanges(true, false);
    }

	private void ValidateMaxHP() {
		refreshMaxHp();
		clampCurrentHp();
	}

	private void refreshMaxHp() {
		m_nMaxHP = Math.clamp((long) m_nBaseHP + m_nAddedHP, 1, 10_000_000);
	}

	protected final void clampCurrentHp() {
        for (;;) {
            final int oldHp = CURRENT_HP.get(this);
            final int next = Math.min(oldHp, getMaxHp());
            if (next == oldHp || CURRENT_HP.compareAndSet(this, oldHp, next)) break;
        }
	}

	public int getMaxMp() {
		final int delta = (int) (m_SkillHPMP >>> 32);
		int maxmp = delta == 0 ? m_nMaxMP : Math.clamp((long) m_nBaseMP + m_nAddedMP + delta, 0, 10_000_000);

        if (this instanceof User)
            maxmp += playerVitalBonus(GetStatWis(), effectiveAddedStat(m_AddedStatWis, 24));
		return maxmp;
	}

	public final int getBaseMaxMp() {
		return m_nBaseMP;
	}

	protected final int getBaseAndAddedMaxMp() {
		return m_nMaxMP;
	}

	public final void addBaseMaxMp(int i) {
        addBaseMaxMp(i, true);
	}

    public final void addBaseMaxMp(int i, boolean notify) {
        final int oldMax = notify && this instanceof User ? getMaxMp() : 0;
        m_nBaseMP = Math.clamp((long) m_nBaseMP + i, 0, 32767);
        ValidateMaxMP();
        if (notify && this instanceof User pc && oldMax != getMaxMp())
            pc.PublishVitalChanges(false, true);
    }

	public void setMaxMp(int mp) {
        final int oldMax = this instanceof User ? getMaxMp() : 0;
        if (this instanceof User) {
            m_nAddedMP = mp - m_nBaseMP;
        } else {
            m_nBaseMP = mp;
            m_nAddedMP = 0;
        }
        ValidateMaxMP();
        if (this instanceof User pc && oldMax != getMaxMp())
            pc.PublishVitalChanges(false, true);
    }

	public void addMaxMp(int i) {
        final int oldMax = this instanceof User ? getMaxMp() : 0;
        m_nAddedMP += i;
        ValidateMaxMP();
        if (this instanceof User pc && oldMax != getMaxMp())
            pc.PublishVitalChanges(false, true);
    }

	private void ValidateMaxMP() {
		refreshMaxMp();
		clampCurrentMp();
	}

	private void refreshMaxMp() {
		m_nMaxMP = Math.clamp((long) m_nBaseMP + m_nAddedMP, 0, 10_000_000);
	}

	private void clampCurrentMp() {
		if (this instanceof CNPC) {
			synchronized (this) {
				_currentMp = Math.min(_currentMp, getMaxMp());
			}
		} else {
            for (;;) {
                final int oldMp = CURRENT_MP.get(this);
                final int next = Math.min(oldMp, getMaxMp());
                if (next == oldMp || CURRENT_MP.compareAndSet(this, oldMp, next)) break;
            }
		}
	}

	public void healHp(int pt) {
		setCurrentHp(getCurrentHp() + pt);
	}

	public int getDmgup() {
		return Math.clamp((long) m_nOrgMeleeDamage + (short) (m_SkillWeapon >>> 16), -128, 127);
	}

	public void addDmgup(int i) {
		m_nOrgMeleeDamage += i;
	}

	public int getBowDmgup() {
		return Math.clamp((long) m_nOrgRangedDamage + (short) (m_SkillWeapon >>> 32), -128, 127);
	}

	public void addBowDmgup(int i) {
		m_nOrgRangedDamage += i;
	}

	public int getHitup() {
		return Math.clamp((long) m_nOrgMeleeHit + (short) m_SkillWeapon, -128, 127);
	}

	public void addHitup(int i) {
		m_nOrgMeleeHit += i;
	}

	public int get_Summonre() {
		return _summonre;
	}

	public void set_Summonre(int sum) {
		_summonre = sum;
	}

	public int getBowHitup() {
		return Math.clamp((long) m_nOrgRangedHit + (short) (m_SkillWeapon >>> 48), -128, 127);
	}

	public void addBowHitup(int i) {
		m_nOrgRangedHit += i;
	}

	public int getMagicLevel() {
        if (this instanceof CNPC npc) {
            final var template = npc.getNpcTemplate();
            if (template != null && template.hasNcMagicStats()) return template.getMagicLevel();
        }
        return getLevel() / 4;
    }

	public boolean isDead() {
		return _isDead;
	}

	public void setDead(boolean flag) {
		_isDead = flag;
	}

	public int getStatus() {
		return _status;
	}

	private int _monCount;

	public int get_monCount() {
		return _monCount;
	}

	public void set_monCount(int i) {
		_monCount = i;
	}

	public void setStatus(int i) {
		_status = i;
	}

	public String getTitle() {
		return _title;
	}

	public void setTitle(String s) {
		_title = s;
	}

	public int getLawful() {
		return _lawful;
	}

	public void setLawful(int i) {
		_lawful = i;
	}

	public synchronized void addLawful(int i) {
		if (Config.STANDBY_SERVER)
			return;

		_lawful += i;
		if (_lawful > 32767) {
			_lawful = 32767;
		} else if (_lawful < -32768) {
			_lawful = -32768;
		}
	}

	public int getHeading() {
		return _heading;
	}

	public void setHeading(int i) {
		_heading = i;
	}

	public int getMoveSpeed() {
		return _moveSpeed;
	}

	public void setMoveSpeed(int i) {
		_moveSpeed = i;
	}

	public int getBraveSpeed() {
		return _braveSpeed;
	}

	public void setBraveSpeed(int i) {
		_braveSpeed = i;
	}

	public boolean isInvisble() {
		return (hasSkillEffect(CSkillId.INVISIBILITY) || hasSkillEffect(CSkillId.BLIND_HIDING));
	}

	public int getKarma() {
		return _karma;
	}

	public void setKarma(int karma) {
		_karma = karma;
	}

	private volatile CUserKillDeathInfo _killDeathInfo;

	public CUserKillDeathInfo getKillDeathInfo() {
		return _killDeathInfo;
	}

	public void setKillDeathInfo(CUserKillDeathInfo info) {
		_killDeathInfo = info;
	}

	private int _buffnoch;

	public int getBuffnoch() {
		return _buffnoch;
	}

	public void setBuffnoch(int buffnoch) {
		_buffnoch = buffnoch;
	}

	public final int getOwnLightSize() {
		return disposed ? 0 : lightRadius;
	}

	public final int getVisibleLightSize() {
		return disposed || isInvisble() ? 0 : lightRadius;
	}

	public final boolean refreshLight() {
		if (disposed) return false;
		final int radius = CLight.calculate(this);
		if (disposed) return false;
		CLight.send(this, radius);
		lightRadius = radius;
		return true;
	}

	// CStats lane operations. No new object, array or temporary allocation.
	// L1 validation groups: preserve existing vital clamp and defense ownership.
	// These are local masks, not the L2 protocol flag values.
	protected static final int VB_HP = 1;
	protected static final int VB_MP = 2;
	protected static final int VB_MDEFEND = 4;
	protected static final int VB_PDEFEND = 8;

	protected final void ValidateParameters(int parameter) {
		if ((parameter & VB_HP) != 0) clampCurrentHp();
		if ((parameter & VB_MP) != 0) clampCurrentMp();
		if ((parameter & (VB_MDEFEND | VB_PDEFEND)) != 0 && this instanceof User pc) {
			if ((parameter & VB_MDEFEND) != 0) pc.RefreshBaseMDefend();
			if ((parameter & VB_PDEFEND) != 0) pc.RefreshBasePDefend();
		}
	}

	final byte ValidateStat(int value, int minimum) {
		return (byte) IntRange.ensure(value, minimum, 127);
	}
    private int primaryStatLimit() {
        if (this instanceof CNPC npc) {
            final var template = npc.getNpcTemplate();
            if (template != null && template.hasNcMagicStats()) return 255;
        }
        return 127;
    }

    private int validatePrimaryStat(int value, int minimum) {
        final int limit = primaryStatLimit();
        return Math.clamp(value, Math.min(minimum, limit), limit);
    }

	protected final int getNonSkillAddedStatStr() { return m_AddedStatStr; }
	protected final int getNonSkillAddedStatCon() { return m_AddedStatCon; }
	protected final int getNonSkillAddedStatInt() { return m_AddedStatInt; }

	private byte effectiveAddedStat(int nonSkill, int shift) {
		// Project each source to its existing signed byte boundary, then combine.
		return ValidateStat(ValidateStat(nonSkill, -128) + (byte) (m_SkillPrimaryStats >>> shift), -128);
	}
	public final int GetStatStr() { return Byte.toUnsignedInt(m_StatStr); }
	public final int GetOriginalStatStr() { return Byte.toUnsignedInt(m_OriginalStatStr); }
	public final void SetStatStr(int value) { m_StatStr = (byte) validatePrimaryStat(value, GetOriginalStatStr()); }
	public final byte GetAddedStatStr() { return effectiveAddedStat(m_AddedStatStr, 0); }
	final void AddAddedStatStr(int value) { ADDED_STAT_STR.getAndAdd(this, value); }
	public final int GetTotalStatStr() { return validatePrimaryStat(GetStatStr() + GetAddedStatStr(), 0); }
	public final int GetStatDex() { return Byte.toUnsignedInt(m_StatDex); }
	public final int GetOriginalStatDex() { return Byte.toUnsignedInt(m_OriginalStatDex); }
	public final void SetStatDex(int value) {
		m_StatDex = (byte) validatePrimaryStat(value, GetOriginalStatDex());
		ValidateParameters(VB_PDEFEND);
	}
	public final byte GetAddedStatDex() { return effectiveAddedStat(m_AddedStatDex, 8); }
	final void AddAddedStatDex(int value) {
		ADDED_STAT_DEX.getAndAdd(this, value);
		ValidateParameters(VB_PDEFEND);
	}
	public final int GetTotalStatDex() { return validatePrimaryStat(GetStatDex() + GetAddedStatDex(), 0); }
	public final int GetStatInt() { return Byte.toUnsignedInt(m_StatInt); }
	public final int GetOriginalStatInt() { return Byte.toUnsignedInt(m_OriginalStatInt); }
	public final void SetStatInt(int value) { m_StatInt = (byte) validatePrimaryStat(value, GetOriginalStatInt()); }
	public final byte GetAddedStatInt() { return effectiveAddedStat(m_AddedStatInt, 16); }
	final void AddAddedStatInt(int value) { ADDED_STAT_INT.getAndAdd(this, value); }
	public final int GetTotalStatInt() { return validatePrimaryStat(GetStatInt() + GetAddedStatInt(), 0); }
	public final int GetStatWis() { return Byte.toUnsignedInt(m_StatWis); }
	public final int GetOriginalStatWis() { return Byte.toUnsignedInt(m_OriginalStatWis); }
	public final void SetStatWis(int value) {
		final boolean player = this instanceof User;
		final int previous = player ? getMaxMp() : 0;
		m_StatWis = (byte) validatePrimaryStat(value, GetOriginalStatWis());
		if (player) ValidateParameters(VB_MDEFEND | (getMaxMp() < previous ? VB_MP : 0));
	}
	public final byte GetAddedStatWis() {
		final int regular = m_AddedStatWis;
		final int total = this instanceof User pc
				? Math.clamp((long) regular + pc.getWisdomExcludedFromMaxMp(), -128, 127) : regular;
		return effectiveAddedStat(total, 24);
	}
	final void AddAddedStatWis(int value) {
		final boolean player = this instanceof User;
		final int previous = player ? getMaxMp() : 0;
		ADDED_STAT_WIS.getAndAdd(this, value);
		if (player) ValidateParameters(VB_MDEFEND | (getMaxMp() < previous ? VB_MP : 0));
	}
	public final int GetTotalStatWis() { return validatePrimaryStat(GetStatWis() + GetAddedStatWis(), 0); }
	public final int GetStatCon() { return Byte.toUnsignedInt(m_StatCon); }
	public final int GetOriginalStatCon() { return Byte.toUnsignedInt(m_OriginalStatCon); }
	public final void SetStatCon(int value) {
		final boolean player = this instanceof User;
		final int previous = player ? getMaxHp() : 0;
		m_StatCon = (byte) validatePrimaryStat(value, GetOriginalStatCon());
		if (player && getMaxHp() < previous) ValidateParameters(VB_HP);
	}
	public final byte GetAddedStatCon() { return effectiveAddedStat(m_AddedStatCon, 32); }
	final void AddAddedStatCon(int value) {
        final boolean player = this instanceof User;
        final int previous = player ? getMaxHp() : 0;
        ADDED_STAT_CON.getAndAdd(this, value);
        if (player && getMaxHp() < previous) ValidateParameters(VB_HP);
    }
	public final int GetTotalStatCon() { return validatePrimaryStat(GetStatCon() + GetAddedStatCon(), 0); }
	public final int GetStatCha() { return Byte.toUnsignedInt(m_StatCha); }
	public final int GetOriginalStatCha() { return Byte.toUnsignedInt(m_OriginalStatCha); }
	public final void SetStatCha(int value) { m_StatCha = (byte) validatePrimaryStat(value, GetOriginalStatCha()); }
	public final byte GetAddedStatCha() { return effectiveAddedStat(m_AddedStatCha, 40); }
	final void AddAddedStatCha(int value) { ADDED_STAT_CHA.getAndAdd(this, value); }
	public final int GetTotalStatCha() { return validatePrimaryStat(GetStatCha() + GetAddedStatCha(), 0); }

	// BEGIN direct primary-stat operations
	public final void SetSkillPrimaryStats(long value, boolean notify) {
        final long changed = m_SkillPrimaryStats ^ value;
        if (changed == 0) return;
        final boolean player = this instanceof User;
        final int oldHp = player && (changed & 0xff00000000L) != 0 ? getMaxHp() : 0;
        final int oldMp = player && (changed & 0xff000000L) != 0 ? getMaxMp() : 0;
        m_SkillPrimaryStats = value;
        int parameter = 0;
        int notifications = ChangedPrimaryStats(changed);
        if (player && (changed & 0xff000000L) != 0) {
            parameter |= VB_MDEFEND;
            final int mp = getMaxMp();
            if (mp < oldMp) parameter |= VB_MP;
            if (mp != oldMp) notifications |= NOTIFY_MP;
        }
        if (player && (changed & 0xff00000000L) != 0) {
            final int hp = getMaxHp();
            if (hp < oldHp) parameter |= VB_HP;
            if (hp != oldHp) notifications |= NOTIFY_HP;
        }
        if ((changed & 0x0000ff00L) != 0) parameter |= VB_PDEFEND;
        if (parameter != 0) ValidateParameters(parameter);
        if (notify) NotifyStatBonuses(notifications);
    }

	private static final int NOTIFY_STR = 1, NOTIFY_DEX = 2, NOTIFY_CON = 4, NOTIFY_INT = 8,
			NOTIFY_WIS = 16, NOTIFY_DEFENSE = 32, NOTIFY_MAGIC = 64,
            NOTIFY_CHA = 128, NOTIFY_HP = 256, NOTIFY_MP = 512, NOTIFY_ER = 1024;
    private static final int NOTIFY_PRIMARY = NOTIFY_STR | NOTIFY_DEX | NOTIFY_CON
            | NOTIFY_INT | NOTIFY_WIS | NOTIFY_CHA;

	private static int ChangedPrimaryStats(long changed) {
		int notifications = 0;
		if ((changed & 0x000000ffL) != 0) notifications |= NOTIFY_STR;
		if ((changed & 0x0000ff00L) != 0) notifications |= NOTIFY_DEX;
		if ((changed & 0xff00000000L) != 0) notifications |= NOTIFY_CON;
		if ((changed & 0x00ff0000L) != 0) notifications |= NOTIFY_INT;
		if ((changed & 0xff000000L) != 0) notifications |= NOTIFY_WIS;
        if ((changed & 0xff0000000000L) != 0) notifications |= NOTIFY_CHA;
		return notifications;
	}

	/** Applies one equipment source and sends each dependent display once. */
	public final void AddStatBonuses(int str, int dex, int con, int intelligence, int wis, int cha,
			boolean magicChanged) {
		AddStatBonuses(str, dex, con, intelligence, wis, cha, magicChanged, false);
	}

	public final void AddStatBonuses(int str, int dex, int con, int intelligence, int wis, int cha,
			boolean magicChanged, boolean excludeWisdomFromMaxMp) {
		addStatBonuses(str, dex, con, intelligence, wis, cha, magicChanged ? NOTIFY_MAGIC : 0,
				excludeWisdomFromMaxMp);
	}

	/** Replace the total set receipt before clamping current vitals against the final limits. */
	public final void AddSetReloadBonuses(int ac, int hp, int mp, int str, int dex, int con, int intelligence,
			int wis, int cha, boolean magicChanged, boolean resistanceChanged) {
		final int oldHp = getMaxHp();
		final int oldMp = getMaxMp();
		if (hp != 0) {
			m_nAddedHP += hp;
			refreshMaxHp();
		}
		if (mp != 0) {
			m_nAddedMP += mp;
			refreshMaxMp();
		}
		if (con != 0) ADDED_STAT_CON.getAndAdd(this, con);
		if (wis != 0) ADDED_STAT_WIS.getAndAdd(this, wis);
		final int newHp = getMaxHp();
		final int newMp = getMaxMp();
		ValidateParameters((newHp < oldHp ? VB_HP : 0) | (newMp < oldMp ? VB_MP : 0)
				| (wis != 0 ? VB_MDEFEND : 0));
		final boolean defenseChanged = ac != 0 && applyAddedAc(ac);
		final int notifications = (magicChanged ? NOTIFY_MAGIC : 0) | (con != 0 ? NOTIFY_CON : 0)
				| (defenseChanged || resistanceChanged ? NOTIFY_DEFENSE : 0)
				| (wis != 0 ? NOTIFY_WIS : 0) | (newHp != oldHp ? NOTIFY_HP : 0) | (newMp != oldMp ? NOTIFY_MP : 0);
		addStatBonuses(str, dex, 0, intelligence, 0, cha, notifications, false);
	}

	private void addStatBonuses(int str, int dex, int con, int intelligence, int wis, int cha,
			int notifications, boolean excludeWisdomFromMaxMp) {
		if (str != 0) {
			AddAddedStatStr(str);
			notifications |= NOTIFY_STR;
		}
		if (dex != 0) {
			AddAddedStatDex(dex);
			notifications |= NOTIFY_DEX;
		}
		if (con != 0) {
            final int old = getMaxHp();
			AddAddedStatCon(con);
			notifications |= NOTIFY_CON;
            if (old != getMaxHp()) notifications |= NOTIFY_HP;
		}
		if (intelligence != 0) {
			AddAddedStatInt(intelligence);
			notifications |= NOTIFY_INT;
		}
		if (wis != 0) {
            final int old = getMaxMp();
			if (excludeWisdomFromMaxMp && this instanceof User pc) {
				pc.addWisdomExcludedFromMaxMp(wis);
				ValidateParameters(VB_MDEFEND);
			} else {
				AddAddedStatWis(wis);
			}
			notifications |= NOTIFY_WIS;
            if (old != getMaxMp()) notifications |= NOTIFY_MP;
		}
		if (cha != 0) {
            AddAddedStatCha(cha);
            notifications |= NOTIFY_CHA;
        }
		NotifyStatBonuses(notifications);
	}

	private int NotifyStatBonuses(int changed) {
        if (changed == 0 || disposed || !(this instanceof User pc)
                || pc.getNetConnection() == null) return 0;
        if ((changed & NOTIFY_PRIMARY) != 0) {
            try { SC_OwnCharStatus2.send(pc); }
            catch (RuntimeException failure) { statNoticeFailed("primary", failure); }
        }
        if ((changed & (NOTIFY_STR | NOTIFY_CON)) != 0) {
            try { SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Str); }
            catch (RuntimeException failure) { statNoticeFailed("str", failure); }
            try { SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Con); }
            catch (RuntimeException failure) { statNoticeFailed("con", failure); }
            notifyStatWeight(pc);
        }
        if ((changed & (NOTIFY_DEX | NOTIFY_ER)) != 0) {
            try { SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER()); }
            catch (RuntimeException failure) { statNoticeFailed("er", failure); }
        }
        if ((changed & NOTIFY_DEX) != 0) {
            try { SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Dex); }
            catch (RuntimeException failure) { statNoticeFailed("dex", failure); }
        }
        if ((changed & (NOTIFY_DEFENSE | NOTIFY_DEX | NOTIFY_ER)) != 0) {
            try { SC_OwnCharAttrDef.send(pc); }
            catch (RuntimeException failure) { statNoticeFailed("defense", failure); }
        }
        if ((changed & NOTIFY_INT) != 0) {
            try { SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Int); }
            catch (RuntimeException failure) { statNoticeFailed("int", failure); }
        }
        if ((changed & NOTIFY_WIS) != 0) {
            try { SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Wis); }
            catch (RuntimeException failure) { statNoticeFailed("wis", failure); }
        }
        if ((changed & (NOTIFY_INT | NOTIFY_WIS | NOTIFY_MAGIC)) != 0) {
            try { SC_SPMR.send(pc); }
            catch (RuntimeException failure) { statNoticeFailed("spmr", failure); }
        }
        if ((changed & (NOTIFY_HP | NOTIFY_MP)) != 0) {
            try { return pc.SendStatusUpdate((changed & NOTIFY_HP) != 0, (changed & NOTIFY_MP) != 0); }
            catch (RuntimeException failure) { statNoticeFailed("vital", failure); }
        }
        return 0;
    }

	// Stat redistribution resets permanent allocations only; equipment and
	// skill sources remain owned by their original apply/remove paths.
	public final void ResetPrimaryStats(int str, int dex, int con, int intel, int wis, int cha) {
		m_StatStr = m_OriginalStatStr = (byte) validatePrimaryStat(str, 0);
		m_StatDex = m_OriginalStatDex = (byte) validatePrimaryStat(dex, 0);
		m_StatCon = m_OriginalStatCon = (byte) validatePrimaryStat(con, 0);
		m_StatInt = m_OriginalStatInt = (byte) validatePrimaryStat(intel, 0);
		m_StatWis = m_OriginalStatWis = (byte) validatePrimaryStat(wis, 0);
		m_StatCha = m_OriginalStatCha = (byte) validatePrimaryStat(cha, 0);
		ValidateParameters(VB_HP | VB_MP | VB_MDEFEND | VB_PDEFEND);
	}

	public final int GetOriginalStatAmount() {
		return GetOriginalStatStr() + GetOriginalStatCon() + GetOriginalStatDex() + GetOriginalStatCha() + GetOriginalStatInt() + GetOriginalStatWis();
	}

	public final int GetStatAmount() {
		return GetStatStr() + GetStatCon() + GetStatDex() + GetStatCha() + GetStatInt() + GetStatWis();
	}

	public final void SetSkillSp(int value) {
		if (m_nSkillSp != value) m_nSkillSp = value;
	}

	public final void AddStatSp(int i) {
		m_nStatSp += i;
	}

	public final int GetStatSp() {
		return GetStatBaseSp() + m_nStatSp + m_nSkillSp;
	}

	public final int GetStatBaseSp() {
		return GetStatMagicLevel() + GetStatMagicBonus();
	}

	public final int GetStatMagicLevel() {
        return getMagicLevel();
    }

	public final int GetStatMagicBonus() {
        if (this instanceof CNPC npc) {
            final var template = npc.getNpcTemplate();
            if (template != null && template.hasNcMagicStats()) return template.getMagicBonus();
        }
        int i = GetTotalStatInt();
		final int classType = (this instanceof User)
                ? ((User) this).getType() : 0;
        return CPCParamDB.마법보너스(classType, i);
		/*
		 * if (i <= 5) return -2; else if (i <= 8) return -1; else if (i <= 11)
		 * return 0; else if (i <= 14) return 1; else if (i <= 17) return 2;
		 * else if (i <= 24) return i - 15; else if (i <= 35) return 10; else if
		 * (i <= 42) return 11; else if (i <= 49) return 12; else if (i <= 50)
		 * return 13; else return i - 25;
		 */
	}

	public final void AddStatStr(int i) {
		SetStatStr(GetStatStr() + i);
		NotifyPermanentStat(SC_CHAR_STAT.Stat_Str);
	}

	public final void AddOriginalStatStr(int i) {
		SetOriginalStatStr(GetOriginalStatStr() + i);
	}

	public final void SetOriginalStatStr(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatStr();
		m_OriginalStatStr = (byte) newBase;
		AddStatStr(delta);
	}

	public final void AddStatBonusStr(int i) {
		AddAddedStatStr(i);
		NotifyStatBonusStr();
	}

	private void NotifyStatBonusStr() {
		NotifyStatBonuses(NOTIFY_STR);
	}

	public final void AddStatCon(int i) {
		SetStatCon(GetStatCon() + i);
		NotifyPermanentStat(SC_CHAR_STAT.Stat_Con);
	}

	public final void AddOriginalStatCon(int i) {
		SetOriginalStatCon(GetOriginalStatCon() + i);
	}

	public final void SetOriginalStatCon(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatCon();
		m_OriginalStatCon = (byte) newBase;
		AddStatCon(delta);
	}

	public final void AddStatBonusCon(int i) {
        if (i != 0) AddStatBonuses(0, 0, i, 0, 0, 0, false);
	}

	public final void AddStatDex(int i) {
		SetStatDex(GetStatDex() + i);
		NotifyPermanentStat(SC_CHAR_STAT.Stat_Dex);
	}

	public final void AddOriginalStatDex(int i) {
		SetOriginalStatDex(GetOriginalStatDex() + i);
	}

	public final void SetOriginalStatDex(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatDex();
		m_OriginalStatDex = (byte) newBase;
		AddStatDex(delta);
	}

	public final void AddStatBonusDex(int i) {
		AddAddedStatDex(i);
		NotifyStatBonusDex();
	}

	private void NotifyStatBonusDex() {
		NotifyStatBonuses(NOTIFY_DEX);
	}

	public final void AddStatCha(int i) {
		SetStatCha(GetStatCha() + i);
        if (i != 0) NotifyPermanentStat(SC_CHAR_STAT.Stat_Cha);
	}

	public final void AddOriginalStatCha(int i) {
		SetOriginalStatCha(GetOriginalStatCha() + i);
	}

	public final void SetOriginalStatCha(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatCha();
		m_OriginalStatCha = (byte) newBase;
		AddStatCha(delta);
	}

	public final void AddStatBonusCha(int i) {
		AddAddedStatCha(i);
        if (i != 0) NotifyStatBonuses(NOTIFY_CHA);
	}

	public final void AddStatInt(int i) {
		SetStatInt(GetStatInt() + i);
		NotifyPermanentStat(SC_CHAR_STAT.Stat_Int);
	}

	public final void AddOriginalStatInt(int i) {
		SetOriginalStatInt(GetOriginalStatInt() + i);
	}

	public final void SetOriginalStatInt(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatInt();
		m_OriginalStatInt = (byte) newBase;
		AddStatInt(delta);
	}

	public final void AddStatBonusInt(int i) {
		AddAddedStatInt(i);
		NotifyStatBonusInt();
	}

	private void NotifyStatBonusInt() {
		NotifyStatBonuses(NOTIFY_INT);
	}

	public final void AddStatWis(int i) {
		SetStatWis(GetStatWis() + i);
		NotifyPermanentStat(SC_CHAR_STAT.Stat_Wis);
	}

	public final void AddOriginalStatWis(int i) {
		SetOriginalStatWis(GetOriginalStatWis() + i);
	}

	public final void SetOriginalStatWis(int i) {
		final int newBase = validatePrimaryStat(i, 0);
		final int delta = newBase - GetOriginalStatWis();
		m_OriginalStatWis = (byte) newBase;
		AddStatWis(delta);
	}

	public final void AddStatBonusWis(int i) {
        if (i != 0) AddStatBonuses(0, 0, 0, 0, i, 0, false);
	}

	/** Publishes the committed permanent stat using its original packet mode and order. */
	public final void NotifyPermanentStat(int statType) {
        if (disposed || !(this instanceof User pc) || pc.getNetConnection() == null) return;
        switch (statType) {
        case SC_CHAR_STAT.Stat_Str:
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            SC_Weight.send(pc);
            SC_CHAR_STAT.sendCreate(pc, pc, 2, statType);
            SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Con);
            break;
        case SC_CHAR_STAT.Stat_Dex:
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            SC_PacketBox.send(pc, SC_PacketBox.ER_UpDate, pc.getTotalER());
            SC_CHAR_STAT.sendCreate(pc, pc, 8, statType);
            SC_OwnCharAttrDef.send(pc);
            break;
        case SC_CHAR_STAT.Stat_Con:
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            SC_Weight.send(pc);
            SC_CHAR_STAT.sendCreate(pc, pc, 8, statType);
            SC_CHAR_STAT.sendCreate(pc, pc, 8, SC_CHAR_STAT.Stat_Str);
            break;
        case SC_CHAR_STAT.Stat_Int:
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            SC_SPMR.send(pc);
            SC_CHAR_STAT.sendCreate(pc, pc, 8, statType);
            break;
        case SC_CHAR_STAT.Stat_Wis:
            SC_CHAR_STAT.sendCreate(pc, pc, 8, statType);
            SC_SPMR.send(pc);
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            break;
        case SC_CHAR_STAT.Stat_Cha:
            // CHA has no derived-detail schema in this client.
            SC_CHAR_STAT.sendCreate(pc, pc, SC_CHAR_STAT.STAT_REFRESH);
            break;
        default:
            return;
        }
        SC_OwnCharStatus2.send(pc);
        if (statType == SC_CHAR_STAT.Stat_Con || statType == SC_CHAR_STAT.Stat_Wis)
            pc.PublishVitalChanges(statType == SC_CHAR_STAT.Stat_Con, statType == SC_CHAR_STAT.Stat_Wis);
    }

	public final int[] GetOriginalStatDiff(int[] value) {
		int[] returnValue = new int[6];
		returnValue[0] = GetOriginalStatStr() - value[0];
		returnValue[1] = GetOriginalStatDex() - value[1];
		returnValue[2] = GetOriginalStatCon() - value[2];
		returnValue[3] = GetOriginalStatWis() - value[3];
		returnValue[4] = GetOriginalStatCha() - value[4];
		returnValue[5] = GetOriginalStatInt() - value[5];

		return returnValue;
	}

	public final int[] GetMinStat(final int classId) {
		int[] minabllity = new int[6];
		// int minStr, minDex, minCon, minWis, minCha, minInt, remainStats;
		switch (classId) {
		case User.CLASSID_PRINCE:
		case User.CLASSID_PRINCESS:
			minabllity[0] = 13;
			minabllity[1] = 9;
			minabllity[2] = 11;
			minabllity[3] = 11;
			minabllity[4] = 13;
			minabllity[5] = 9;
			break;
		case User.CLASSID_KNIGHT_MALE:
		case User.CLASSID_KNIGHT_FEMALE:
			minabllity[0] = 16;
			minabllity[1] = 12;
			minabllity[2] = 16;
			minabllity[3] = 9;
			minabllity[4] = 10;
			minabllity[5] = 8;
			break;
		case User.CLASSID_WIZARD_MALE:
		case User.CLASSID_WIZARD_FEMALE:
			minabllity[0] = 8;
			minabllity[1] = 7;
			minabllity[2] = 12;
			minabllity[3] = 14;
			minabllity[4] = 8;
			minabllity[5] = 14;
			break;
		case User.CLASSID_ELF_MALE:
		case User.CLASSID_ELF_FEMALE:
			minabllity[0] = 10;
			minabllity[1] = 12;
			minabllity[2] = 12;
			minabllity[3] = 12;
			minabllity[4] = 9;
			minabllity[5] = 12;
			break;
		case User.CLASSID_DARK_ELF_MALE:
		case User.CLASSID_DARK_ELF_FEMALE:
			minabllity[0] = 15;
			minabllity[1] = 12;
			minabllity[2] = 12;
			minabllity[3] = 10;
			minabllity[4] = 8;
			minabllity[5] = 11;
			break;
		case User.CLASSID_DRAGONKNIGHT_MALE:
		case User.CLASSID_DRAGONKNIGHT_FEMALE:
			minabllity[0] = 13;
			minabllity[1] = 11;
			minabllity[2] = 14;
			minabllity[3] = 10;
			minabllity[4] = 8;
			minabllity[5] = 10;
			break;
		case User.CLASSID_BLACKWIZARD_MALE:
		case User.CLASSID_BLACKWIZARD_FEMALE:
			minabllity[0] = 9;
			minabllity[1] = 10;
			minabllity[2] = 12;
			minabllity[3] = 14;
			minabllity[4] = 8;
			minabllity[5] = 12;
			break;
		case User.CLASSID_전사_MALE:
		case User.CLASSID_전사_FEMALE:
			minabllity[0] = 16;
			minabllity[1] = 13;
			minabllity[2] = 16;
			minabllity[3] = 7;
			minabllity[4] = 9;
			minabllity[5] = 10;
			break;
		default:

		}
		minabllity = GetOriginalStatDiff(minabllity);
		/*
		 * for(int i =0 ; i<minabllity.length; i++){ System.out.println(minabllity[i]); }
		 */
		return minabllity;
	}
	// END direct primary-stat operations

	// BEGIN direct resistance operations
	public final boolean IsResistanceActive() { return !disposed; }
    public final synchronized void ResetResistanceStats() {
        m_nOrgMDefend = m_nAddedMDefend = 0;
        final CSharedCreatureData data = m_data;
        if (data != null) data.Reset();
    }

    private int CheckMDefendRange(int i, final int MIN) {
        return IntRange.ensure(i, MIN, 250);
    }

    private byte CheckResistanceRange(int i) {
        return (byte)IntRange.ensure(i, -128, 127);
    }

    private int GetResistSource(eKind kind) {
        final CSharedCreatureData data = m_data;
        if (data == null) return 0;
        return switch (kind) {
            case ABILITY -> data.m_nResistAbility;
            case SPIRIT -> data.m_nResistSpirit;
            case DRAGON_SPELL -> data.m_nResistDragon;
            case FEAR -> data.m_nResistFear;
            case ALL -> data.m_nResistAll;
        };
    }

    private int GetPierceSource(eKind kind) {
        final CSharedCreatureData data = m_data;
        if (data == null) return 0;
        return switch (kind) {
            case ABILITY -> data.m_nPierceAbility;
            case SPIRIT -> data.m_nPierceSpirit;
            case DRAGON_SPELL -> data.m_nPierceDragon;
            case FEAR -> data.m_nPierceFear;
            case ALL -> data.m_nPierceAll;
        };
    }

    public final void AddSpecialResistance(eKind kind, int value) {
        if (kind == null) return;
        if (value != 0) {
            final CSharedCreatureData data = WritableCreatureData();
            synchronized (data) {
                switch (kind) {
                    case ABILITY -> data.m_nResistAbility += value;
                    case SPIRIT -> data.m_nResistSpirit += value;
                    case DRAGON_SPELL -> data.m_nResistDragon += value;
                    case FEAR -> data.m_nResistFear += value;
                    case ALL -> data.m_nResistAll += value;
                }
            }
        }
        if (!disposed && this instanceof User pc) {
            notifySpecialResistance(pc);
        }
    }

    public final int GetSpecialResistance(eKind kind) {
        if (kind == null) return 0;
        final int shift = (kind.value() - 1) << 3;
        final int bonus = (int) (m_SkillSpecialResistance >>> shift) & 0xff;
        // Independent signed penalties must not wrap into an unsigned 255
        // or corrupt a neighboring byte of the positive resistance bitmap.
        final int penalty = kind.value() <= 4
                ? (byte) (m_nSkillSpecialPenalty >>> shift) : 0;
        return CheckResistanceRange(GetResistSource(kind) + bonus + penalty);
    }

    public final void AddSpecialPierce(eKind kind, int value) {
        if (kind == null) return;
        if (value != 0) {
            final CSharedCreatureData data = WritableCreatureData();
            synchronized (data) {
                switch (kind) {
                    case ABILITY -> data.m_nPierceAbility += value;
                    case SPIRIT -> data.m_nPierceSpirit += value;
                    case DRAGON_SPELL -> data.m_nPierceDragon += value;
                    case FEAR -> data.m_nPierceFear += value;
                    case ALL -> data.m_nPierceAll += value;
                }
            }
        }
        if (!disposed && this instanceof User pc) {
            notifySpecialResistance(pc);
        }
    }

    public final int GetSpecialPierce(eKind kind) {
        if (kind == null) return 0;
        final int value = kind.value();
        final int pumped = value <= 4
                ? (m_nSkillSpecialPierce >>> ((value - 1) << 3)) & 0xff : 0;
        final int shared = switch (kind) {
            case SPIRIT -> (int) ((m_SkillSpecialResistance >>> 40) & 0xffL);
            case ALL -> (int) ((m_SkillSpecialResistance >>> 48) & 0xffL);
            default -> 0;
        };
        return CheckResistanceRange(GetPierceSource(kind) + pumped + shared);
    }

    public final int GetMDefendBySkill() {
        int effectedMr = GetMDefend();

        if (this.hasSkillEffect(CSkillId.ERASE_MAGIC))
            effectedMr /= 2; // 25% 원본4

        return effectedMr;
    }

    public final int GetAddedMDefend() { return CheckMDefendRange(m_nAddedMDefend, -m_nOrgMDefend); }

    public final void SetSkillMDefend(int value) { if (m_nSkillMDefend != value) m_nSkillMDefend = value; }

    public final int GetMDefend() {
        if(disposed || !this.isPassive(PassiveID.RESIST_ELEMENT.toInt()))
            return CheckMDefendRange(m_nOrgMDefend + m_nAddedMDefend + m_nSkillMDefend, 0);
        return CheckMDefendRange(m_nOrgMDefend + m_nAddedMDefend + m_nSkillMDefend + 5, 0);
    }

    public final int GetOrgMDefend() 		 { return m_nOrgMDefend; 										}

    public final synchronized void AddMDefend(int i) { m_nAddedMDefend += i; }

    public final synchronized void SetOrgMDefend(int i) { m_nOrgMDefend = CheckMDefendRange(i, 0); 				}

    public final void SetSkillCombatModifiers(int pvp, long specialResistance, boolean notify) {
        SetSkillCombatModifiers(pvp, specialResistance, 0, notify);
    }

    public final void SetSkillCombatModifiers(int pvp, long specialResistance, int penalty, boolean notify) {
        // Older callers did not own the extra pierce channels. Preserve their
        // active sources; only the five-argument owner publication clears them.
        SetSkillCombatModifiers(pvp, specialResistance, penalty, m_nSkillSpecialPierce, notify);
    }

    public final void SetSkillCombatModifiers(int pvp, long specialResistance, int penalty,
            int pierce, boolean notify) {
        if (ApplySkillCombatModifiers(pvp, specialResistance, penalty, pierce)
                && notify && !disposed && this instanceof User pc)
            notifySpecialResistance(pc);
    }

    public final boolean ApplySkillCombatModifiers(int pvp, long specialResistance, int penalty, int pierce) {
        if (m_nSkillPvp != pvp) m_nSkillPvp = pvp;
        if (m_SkillSpecialResistance == specialResistance && m_nSkillSpecialPenalty == penalty
                && m_nSkillSpecialPierce == pierce) return false;
        m_SkillSpecialResistance = specialResistance;
        m_nSkillSpecialPenalty = penalty;
        m_nSkillSpecialPierce = pierce;
        return true;
    }

    public final int GetPvpDamageReduction() {
        final CSharedCreatureData data = m_data;
        return CheckResistanceRange((data == null ? 0 : data.m_nPvpDamageReduction) + (m_nSkillPvp >> 16));
    }

    public final int GetPvpDamage() {
        final CSharedCreatureData data = m_data;
        return CheckResistanceRange((data == null ? 0 : data.m_nPvpDamage) + (short) m_nSkillPvp);
    }

    public final void SetSkillElemental(long value) { if (m_SkillElemental != value) m_SkillElemental = value; }

    public final int GetFireResist() {
        final CSharedCreatureData data = m_data;
        return IncreaseElementalResistance(CheckResistanceRange(
                (data == null ? 0 : data.m_nFireResist) + (short) (m_SkillElemental >>> 48)));
    }

    public final int GetWaterResist() {
        final CSharedCreatureData data = m_data;
        return IncreaseElementalResistance(CheckResistanceRange(
                (data == null ? 0 : data.m_nWaterResist) + (short) m_SkillElemental));
    }

    public final int GetWindResist() {
        final CSharedCreatureData data = m_data;
        return IncreaseElementalResistance(CheckResistanceRange(
                (data == null ? 0 : data.m_nWindResist) + (short) (m_SkillElemental >>> 16)));
    }

    public final int GetEarthResist() {
        final CSharedCreatureData data = m_data;
        return IncreaseElementalResistance(CheckResistanceRange(
                (data == null ? 0 : data.m_nEarthResist) + (short) (m_SkillElemental >>> 32)));
    }

    private int IncreaseElementalResistance(int source_resist) {
        return disposed || !this.isPassive(PassiveID.RESIST_ELEMENT.toInt()) ?
                source_resist : source_resist + 5;
    }

    public final void AddFireResist(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nFireResist += value; }
    }

    public final void AddWaterResist(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nWaterResist += value; }
    }

    public final void AddWindResist(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nWindResist += value; }
    }

    public final void AddEarthResist(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nEarthResist += value; }
    }

    public final void AddPvpDamageReduction(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nPvpDamageReduction += value; }
    }

    public final void AddPvpDamage(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nPvpDamage += value; }
    }

    public final void AddAllNaturalResistance(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) {
            data.m_nFireResist += value;
            data.m_nWaterResist += value;
            data.m_nWindResist += value;
            data.m_nEarthResist += value;
        }
    }

    public final int GetMDefendAndConsumeErase() {
        final int mr = GetMDefend();
        return consumeWeaponProcErase() ? mr / 2 : mr;
    }

    public final boolean consumeWeaponProcErase() {
        if (!claimEraseMagicWard(true)) return false;
        if (!disposed && this instanceof User pc)
            SC_PacketBox.send(pc, SC_PacketBox.UNLIMITED_ICON1, 55, false);
        return true;
    }

    public final boolean claimEraseMagicWard(boolean stop) {
        return claimWard(CSkillId.ERASE_MAGIC, stop);
    }

    public final boolean claimCounterMagicWard() {
        return claimWard(CSkillId.COUNTER_MAGIC, true);
    }

    public final boolean consumeWeaponProcCounterMagic() {
        if (!claimCounterMagicWard()) return false;
        SC_OnlyEffect.send(this, getId(), 10702);
        SC_OnlyEffect.broadcast(this, getId(), 10702);
        return true;
    }

    public int drainWeaponProcMp(int amount) {
        return takeCurrentMp(amount);
    }

    protected final int takeCurrentMp(int amount) {
        if (amount <= 0 || isDead() || getCurrentHp() <= 0) return 0;
        for (;;) {
            final int before = CURRENT_MP.get(this);
            final int taken = Math.min(amount, before);
            if (taken <= 0) return 0;
            if (CURRENT_MP.compareAndSet(this, before, before - taken)) return taken;
        }
    }

    public final int GetAinEfficiency() {
        final CSharedCreatureData data = m_data;
        return data == null ? 0 : data.m_nAinEfficiency;
    }

    public final void AddAinEfficiency(int value) {
        if (value == 0 || (value < 0 && m_data == null)) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) {
            data.m_nAinEfficiency = CheckMDefendRange(data.m_nAinEfficiency + value, 0);
        }
    }

    public final void SetAinEfficiency(int value) {
        final int next = CheckMDefendRange(value, 0);
        if (next == 0 && m_data == null) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nAinEfficiency = next; }
    }

    public final void AddFouDmgUp(int value) {
        if (value == 0 || (value < 0 && m_data == null)) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) {
            data.m_nFouDamage = Math.max(0, data.m_nFouDamage + value);
        }
    }

    public final int GetFouDmgUp() {
        final CSharedCreatureData data = m_data;
        return data == null ? 0 : data.m_nFouDamage;
    }

    public final void AddPotionRecAmt(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nPotionRecoveryAmount += value; }
    }

    public final int GetPotionRecAmt() {
        final CSharedCreatureData data = m_data;
        return data == null ? 0 : data.m_nPotionRecoveryAmount;
    }

    public final void AddPotionRecRate(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nPotionRecoveryRate += value; }
    }

    public final int GetPotionRecRate() {
        final CSharedCreatureData data = m_data;
        return data == null ? 0 : data.m_nPotionRecoveryRate;
    }

    public final void AddHealDefence(int value) {
        if (value == 0) return;
        final CSharedCreatureData data = WritableCreatureData();
        synchronized (data) { data.m_nHealDefence += value; }
    }

    public final int GetHealDefence() {
        final CSharedCreatureData data = m_data;
        return data == null ? 0 : data.m_nHealDefence;
    }

	// END direct resistance operations

	private int m_nArmorDamageReduction;
	private int m_nDamageReductionIgnore;
	private int m_nDamageReduction;
	public final int getDamageReductionByArmor() {
		return m_nArmorDamageReduction + (short) (pumpedCarryArmorAndAccuracy >>> 16);
	}

	public final int getBaseArmorDamageReduction() {
		return m_nArmorDamageReduction;
	}

	public final void addDamageReductionByArmor(int i) {
		m_nArmorDamageReduction += i;
	}

	public final int getDamageReductionIgnore() {
		return m_nDamageReductionIgnore;
	}

	public final void addDamageReductionIgnore(int i) {
		m_nDamageReductionIgnore += i;
	}

	private int m_nPvpMagicDamageReduction;
	private volatile int m_nSkillPvpMagicDamageReduction;

	public final void setPumpedPvPMagicDamageReduction(int value) {
		if (m_nSkillPvpMagicDamageReduction != value) m_nSkillPvpMagicDamageReduction = value;
	}

	public final int getPVPMagicDamageReduction() { // PVP마법대미지 감소
		return m_nPvpMagicDamageReduction + m_nSkillPvpMagicDamageReduction;
	}

	public final int addPVPMagicDamageReduction(int i) {
		return m_nPvpMagicDamageReduction += i;
	}

	public final int getDamageReduction() {
		return m_nDamageReduction;
	}

	public final void addDamageReduction(int i) {
		m_nDamageReduction += i;
	}

	// Direct defense operations.
	public final int getAc() {
		return m_nPDefend;
	}

	public final void addAc(int i) {
		if (applyAddedAc(i)) NotifyPDefend();
	}

	private boolean applyAddedAc(int amount) {
		synchronized (this) {
			m_nAddedPDefend += amount;
			return ValidatePDefend();
		}
	}

	public final void setAc(int i) {
		final boolean evasionChanged;
		synchronized (this) {
			m_nAddedPDefend = i - m_nBasePDefend;
			evasionChanged = ValidatePDefend();
		}
		if (evasionChanged) NotifyPDefend();
	}

	public final void setSkillAc(int value, boolean notify) {
		if (ApplySkillAc(value) && notify) NotifyPDefend();
	}

	private boolean ApplySkillAc(int value) {
		if (m_nSkillPDefend == value) return false;
		synchronized (this) {
			if (m_nSkillPDefend == value) return false;
			m_nSkillPDefend = value;
			return ValidatePDefend();
		}
	}

	public final int GetBasePDefend() { return m_nBasePDefend; }

	// Copy resolved NPC prototype parameters into the existing creature-owned fields.
	// The ordinary setters retain their validation and modifier semantics.
	protected final void CopyBaseParameters(int ac, int str, int con, int dex,
			int intelligence, int wis, int mr) {
		InitPDefend(ac);
		SetStatStr(str);
		SetStatCon(con);
		SetStatDex(dex);
		SetStatInt(intelligence);
		SetStatWis(wis);
		SetOrgMDefend(mr);
	}

	protected final synchronized void InitPDefend(int value) {
		m_nBasePDefend = value;
		m_nAddedPDefend = 0;
		ValidatePDefend();
	}

	protected final void SetBasePDefend(int value, boolean notify) {
		final boolean evasionChanged;
		synchronized (this) {
			if (m_nBasePDefend == value) return;
			m_nBasePDefend = value;
			evasionChanged = ValidatePDefend();
		}
		if (notify && evasionChanged) NotifyPDefend();
	}

	private static int GetPDefendEvasion(int ac) {
		final int decrease = -ac - 100;
		return decrease >= 0 ? decrease / 10 + 1 : 0;
	}

	/** Every AC source update and its effective projection hold this monitor. */
    protected final int effectiveAcFromBase(int baseAc) {
        return IntRange.ensure(baseAc + m_nAddedPDefend + m_nSkillPDefend, -999, 999);
    }

	private boolean ValidatePDefend() {
		final int previous = m_nPDefend;
		final int effective = effectiveAcFromBase(m_nBasePDefend);
		m_nPDefend = effective;
		return previous != effective;
	}

	private void NotifyPDefend() {
        if (instanceOf(CObjectType.PC)) {
            try { SC_OwnCharAttrDef.send((User) this); }
            catch (RuntimeException failure) { statNoticeFailed("defense", failure); }
        }
    }

	public void sendPetCtrlMenu(CNPC npc, boolean type) {
		if (npc instanceof CSummon) {
			CSummon summon = (CSummon) npc;
			CCreature cha = summon.getMaster();
			if (cha instanceof User) {
				User pc = (User) cha;
				l1j.server.server.model.network.core.sc.packet.SC_PetCtrlMenu.send(pc, npc, type);
			}
		}
	}

    public void disposeShopInfo() { }

    public ArrayList<DynamicShopItem> getSellings() { return null; }

    public ArrayList<DynamicShopItem> getPurchasings() { return null; }


	public void sendPackets(CServerPacket pck, boolean clear) {
	}

	public void receiveDamage(CCreature attacker, int damage) {
	}

    /** An impact whose attacker packet did not already animate the target. */
    public void receiveDamageWithMotion(CCreature attacker, int damage) {
        receiveDamage(attacker, damage);
    }

    /** Called only after the existing HP owner accepts positive damage. */
    protected final void showAcceptedDamageMotion() {
        if (this instanceof User pc) {
            SC_DoActionGFX.send(pc.getNetConnection(), pc.getId(), l1j.server.server.ActionCodes.ACTION_Damage);
            if (pc.isInvisble() || pc.isGmInvis() || pc.isGhost()) return;
        }
        SC_DoActionGFX.broadcast(this, l1j.server.server.ActionCodes.ACTION_Damage);
    }

	public int Desperadolevel = 0;

	private static int _instanceType = -1;

	@Override
	public int getObjectTypeMask() {
		return _instanceType == -1 ? _instanceType = super.getObjectTypeMask() | CObjectType.CHARACTER : _instanceType;
	}

	public void sendPackets(CServerPacket sbp) {

	}

    // High bits identify a transition even when the same model is reapplied.
    private volatile long transformKey;
    private boolean changingTransform;

    public final long getTransformKey() { return transformKey; }
    public final int getTransformId() { return (int) transformKey; }

    public final void publishTransform(int sprite) {
        transformKey = ((transformKey + (1L << 32)) & 0xffffffff00000000L) | Integer.toUnsignedLong(sprite);
    }

    public final boolean beginTransformChange() {
        if (changingTransform) return false;
        changingTransform = true;
        return true;
    }

    public final boolean isTransformChanging() { return changingTransform; }

    public final void endTransformChange() { changingTransform = false; }

    public final boolean Transform(int sprite, int seconds, TransformType cause, boolean ring) {
        return Transform(sprite, seconds, cause, ring, null);
    }

    public final boolean Transform(int sprite, int seconds, TransformType cause, boolean ring, Object equipmentSource) {
        return CTransform.SetTransformData(this, sprite, seconds, cause, ring, equipmentSource);
    }

    public final void CancelTransform() {
        CTransform.CancelTransform(this);
    }

	private static final AtomicReferenceFieldUpdater<CCreature, CSpriteTiming> SPRITE_TIMING =
			AtomicReferenceFieldUpdater.newUpdater(CCreature.class, CSpriteTiming.class, "currentSpriteTiming");
	private volatile CSpriteTiming currentSpriteTiming;

	public int getCurrentSpriteId() {
		CSpriteTiming sprite = currentSpriteTiming;
		return sprite == null ? CSpriteTimingTable.DEFAULT_SPRITE_ID : sprite.getSpriteId();
	}

	public CSpriteTiming getCurrentSprite() {
		CSpriteTiming sprite = currentSpriteTiming;
		if (sprite == null) return null;
		CSpriteTiming refreshed = CSpriteTimingTable.getInstance().refresh(sprite);
		if (refreshed != sprite) SPRITE_TIMING.compareAndSet(this, sprite, refreshed);
		return refreshed;
	}

	public void setCurrentSprite(int spriteId) {
		CSpriteTiming sprite = currentSpriteTiming;
		if (sprite == null || sprite.getSpriteId() != spriteId) {
			currentSpriteTiming = CSpriteTimingTable.getInstance().get(spriteId);
		}
	}

	public boolean equalsCurrentSprite(int compareSpriteId) {
		return getCurrentSpriteId() == compareSpriteId;
	}

	public long getCurrentSpriteInterval(EActionCodes actionCode) {
		return (long) getCurrentSprite().getInterval(this, actionCode);
	}

	public long getCurrentSpriteInterval(int actionCode) {
		return (long) getCurrentSprite().getInterval(this, EActionCodes.fromInt(actionCode));
	}

	public void sendShape(int poly) {
		SC_ChangeShape.send(this, getId(), poly, 0);
		SC_ChangeShape.broadcastFast(this, getId(), poly, 0);
	}


	public int add_missile_critical_rate(int rate) {
		return m_nOrgRangedCriticalProb += rate;
	}

	public int get_missile_critical_rate() {
		return m_nOrgRangedCriticalProb + (short) m_SkillCombatRates;
	}


	public int get_melee_critical_rate() {
		return m_nOrgMeleeCriticalProb;
	}

	public int add_melee_critical_rate(int rate) {
		return m_nOrgMeleeCriticalProb += rate;
	}


	public int get_magic_critical_rate() {
		return m_nOrgMCriticalProb + (short) (m_SkillCombatRates >>> 16);
	}

	public int add_magic_critical_rate(int rate) {
		return m_nOrgMCriticalProb += rate;
	}

	public void send_effect(int effect_id) {
		if (effect_id > 0) {
			long sound = SC_SkillSound.pack(getId(), effect_id);
			SC_SkillSound.sendPacked(this, sound);
			SC_SkillSound.broadcastFastPacked(this, sound);
		}
	}

	public void send_action(int action_id) {
		if (action_id > 0) {
			if (this instanceof User) {
				User pc = (User) this;
				SC_DoActionGFX.send(
						pc.getNetConnection(),
						pc.getId(),
						action_id);
			}
			SC_DoActionGFX.broadcast(this, action_id);
		}
	}

	public void send_pink_name(int remain_seconds){
		SC_PinkName.send(this, getId(), remain_seconds);
		SC_PinkName.broadcastFast(this, getId(), remain_seconds);
	}
	
	public void send_lawful(){
		final int lawful = getLawful();
		SC_Lawful.send(this, getId(), lawful);
		SC_Lawful.broadcastFast(this, getId(), lawful);
	}

	private static final int[] _elf_skill_braves = new int[] { 
		CSkillId.DANCING_BLADES, CSkillId.SAND_STORM, CSkillId.HURRICANE, CSkillId.FOCUS_WAVE,
	};

	public void remove_elf_second_brave() {
		for (int skillId : _elf_skill_braves) {
			if (hasSkillEffect(skillId)) {
				removeSkillEffect(skillId);

			}
		}
	}

	public boolean isHaste() {
		return (hasSkillEffect(CSkillId.STATUS_HASTE) || hasSkillEffect(CSkillId.HASTE)
				|| hasSkillEffect(CSkillId.GREATER_HASTE) || getMoveSpeed() == 1);
	}

	
	private volatile long _tomahawkState;
	private static final AtomicLongFieldUpdater<CCreature> U_TOMAHAWK_STATE = AtomicLongFieldUpdater.newUpdater(
	                CCreature.class,
	                "_tomahawkState");

	/**
	 * 새 토마호크 시작 / 재시전.
	 * 항상 이전 active token과 다른 새 token을 발급한다.
	 */
	public long beginTomahawkState() {
	    while (true) {
	        final long old = U_TOMAHAWK_STATE.get(this);

	        final long next = ((old & 1L) != 0L) ? old + 2L : old + 1L;

	        if (U_TOMAHAWK_STATE.compareAndSet(this, old, next)) {
	            return next;
	        }
	    }
	}

	/**
	 * 이 node가 아직 현재 토마호크인지 확인.
	 */
	public boolean isTomahawkState(long token) {
	    return token != 0L
	            && U_TOMAHAWK_STATE.get(this) == token;
	}


	/**
	 * 정상 종료.
	 * 새 토마호크가 이미 들어왔다면 CAS 실패하므로
	 * 절대로 새 토마호크 상태를 지우지 않는다.
	 */
	public boolean finishTomahawkState(long token) {
	    if ((token & 1L) == 0L) {
	        return false;
	    }
	    return U_TOMAHAWK_STATE.compareAndSet(
	            this,
	            token,
	            token + 1L);
	}

	/**
	 * 외부 강제 취소.
	 */
	public boolean cancelTomahawkState() {
	    while (true) {
	        final long current =
	                U_TOMAHAWK_STATE.get(this);
	        if ((current & 1L) == 0L) {
	            return false;
	        }
	        if (U_TOMAHAWK_STATE.compareAndSet(this, current, current + 1L)) {
	            return true;
	        }
	    }
	}
}
