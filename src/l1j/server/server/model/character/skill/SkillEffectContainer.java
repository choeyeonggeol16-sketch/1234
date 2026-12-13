// 캐릭터가 보유한 스킬 효과와 주고받은 오라를 관리한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillId.ABSOLUTE_BARRIER;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_6;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_7;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_MESSAGE_8;
import static l1j.server.server.model.character.skill.CSkillId.ANTA_SHOCKSTUN;
import static l1j.server.server.model.character.skill.CSkillId.AREA_OF_SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.ARMOR_BRAKE;
import static l1j.server.server.model.character.skill.CSkillId.BERSERKERS;
import static l1j.server.server.model.character.skill.CSkillId.BONE_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.CONFUSION;
import static l1j.server.server.model.character.skill.CSkillId.COUNTER_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.DARK_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.DESERT_SKILL2;
import static l1j.server.server.model.character.skill.CSkillId.DESPERADO;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_BIND;
import static l1j.server.server.model.character.skill.CSkillId.EMPIRE;
import static l1j.server.server.model.character.skill.CSkillId.ERASE_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.FAUST_SPIRIT_SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.FOG_OF_SLEEPING;
import static l1j.server.server.model.character.skill.CSkillId.ICE_LANCE;
import static l1j.server.server.model.character.skill.CSkillId.MOB_BASILL;
import static l1j.server.server.model.character.skill.CSkillId.MOB_COCA;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_18;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_19;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGESTUN_20;
import static l1j.server.server.model.character.skill.CSkillId.MOB_RANGE_STUN_ALT_19;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SHOCKSTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.MOB_TIKAL_RANGE_STUN;
import static l1j.server.server.model.character.skill.CSkillId.Maeno_STUN;
import static l1j.server.server.model.character.skill.CSkillId.Mob_RANGESTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.NPC_MURYAN_HOLD;
import static l1j.server.server.model.character.skill.CSkillId.OMAN_STUN;
import static l1j.server.server.model.character.skill.CSkillId.PHANTASM;
import static l1j.server.server.model.character.skill.CSkillId.PONOS_SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.POWERRIP;
import static l1j.server.server.model.character.skill.CSkillId.SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CHAT_PROHIBITED;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_POISON_SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.THUNDER_GRAB;
import static l1j.server.server.model.character.skill.CSkillId.버닝샷;
import static l1j.server.server.model.character.skill.CSkillId.쉐도우제약;

import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.function.IntPredicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.item.Exp.ExpBonusState;
import l1j.server.server.model.npc.ai.NpcEventFactory;

public final class SkillEffectContainer {
	private static final Logger LOG = Logger.getLogger(SkillEffectContainer.class.getName());

	private static final int[] EMPTY_SLOTS = new int[0];
	private static final long[] NO_ACTIVE_EFFECTS = new long[0];
	private static final int PLAYER_CAPACITY = 8;
	private static final int NPC_CAPACITY = 2;
    private static final AtomicInteger WARD_GENERATION = new AtomicInteger();
    private static final AtomicLongFieldUpdater<SkillEffectContainer> WARDS =
            AtomicLongFieldUpdater.newUpdater(SkillEffectContainer.class, "wards");

	private final CCreature owner;

	private int[] infectedSkills = EMPTY_SLOTS;
	private int[] expiredScratch;
	private CCreatureSkillMod m_SkillMod;
    private volatile CSkillEffect_p_aura activeAura;
    private volatile CSkillEffect_p_aura receivedAura;

	private int size;
	private int timedCount;
	private volatile long activeSkillMask;
    private byte activeNpcStuns;
    private boolean supportBerserkers;
	private volatile long armorBreakSource;
    private volatile long wards;
	private static final long UNATTRIBUTED_ARMOR_BREAK = 1L;

	private int heartbeatGeneration;
	private boolean heartbeatArmed;

	private volatile int revision;

	public SkillEffectContainer(CCreature owner) {
		this(owner, 0);
	}

	public SkillEffectContainer(CCreature owner, int previousHeartbeatGeneration) {
		this.owner = owner;
		this.heartbeatGeneration = previousHeartbeatGeneration;
	}

    public CSkillEffect_p_aura getActiveAura() { return activeAura; }
    public CSkillEffect_p_aura getReceivedAura() { return receivedAura; }
    public void setActiveAura(CSkillEffect_p_aura source) { activeAura = source; }
    public void setReceivedAura(CSkillEffect_p_aura source) { receivedAura = source; }

	public static final class CCreatureSkillMod {
        private static final long SHOCK_STUN_BIT = 1L << 31;
        private static final long BONE_BREAK_BIT = 1L << 32;
        private static final long EMPIRE_BIT = 1L << 33;
        private static final long MOB_SHOCKSTUN_30_BIT = 1L << 34;
        private static final long MOB_RANGESTUN_18_BIT = 1L << 35;
        private static final long MOB_RANGESTUN_19_BIT = 1L << 36;
        private static final long MOB_RANGESTUN_20_BIT = 1L << 37;
        private static final long MOB_RANGESTUN_30_BIT = 1L << 38;
        private static final long ANTA_SHOCKSTUN_BIT = 1L << 39;
        private static final long OMAN_STUN_BIT = 1L << 40;
        private static final long MAENO_STUN_BIT = 1L << 41;
        private static final long ANTA_MESSAGE_6_BIT = 1L << 42;
        private static final long ANTA_MESSAGE_7_BIT = 1L << 43;
        private static final long ANTA_MESSAGE_8_BIT = 1L << 44;
        private static final long EARTH_BIND_BIT = 1L << 45;
        private static final long ICE_LANCE_BIT = 1L << 46;
        private static final long MOB_BASILL_BIT = 1L << 47;
        private static final long MOB_COCA_BIT = 1L << 48;
        private static final long STATUS_FREEZE_BIT = 1L << 49;
        private static final long DARK_BLIND_BIT = 1L << 50;
        private static final long PHANTASM_BIT = 1L << 51;
        private static final long FOG_OF_SLEEPING_BIT = 1L << 52;
        private static final long THUNDER_GRAB_BIT = 1L << 53;
        private static final long POWERRIP_BIT = 1L << 54;
        private static final long DESPERADO_BIT = 1L << 55;
        private static final long DESERT_SKILL2_BIT = 1L << 56;
        private static final long SILENCE_BIT = 1L << 57;
        private static final long AREA_OF_SILENCE_BIT = 1L << 58;
        private static final long POISON_SILENCE_BIT = 1L << 59;
        private static final long CONFUSION_BIT = 1L << 60;
        private static final long ABSOLUTE_BARRIER_BIT = 1L << 61;
        private static final long NPC_MURYAN_HOLD_BIT = 1L << 62;
        private static final long SHADOW_BINDING_BIT = 1L << 63;

        private static final long PLAYER_STUN = SHOCK_STUN_BIT | BONE_BREAK_BIT | EMPIRE_BIT
                | MOB_SHOCKSTUN_30_BIT | MOB_RANGESTUN_18_BIT | MOB_RANGESTUN_19_BIT
                | MOB_RANGESTUN_20_BIT | MOB_RANGESTUN_30_BIT | ANTA_SHOCKSTUN_BIT
                | OMAN_STUN_BIT | MAENO_STUN_BIT;
        private static final long STUN = PLAYER_STUN
                | ANTA_MESSAGE_6_BIT | ANTA_MESSAGE_7_BIT | ANTA_MESSAGE_8_BIT;
        private static final long SKILL_FREEZE = EARTH_BIND_BIT | ICE_LANCE_BIT;
        private static final long FREEZE_PROTECTION = SKILL_FREEZE | MOB_BASILL_BIT | MOB_COCA_BIT;
        private static final long SLEEP = DARK_BLIND_BIT | PHANTASM_BIT | FOG_OF_SLEEPING_BIT;
        private static final long PLAYER_ACTION = PLAYER_STUN | FREEZE_PROTECTION;
        private static final long REACTION = STUN | FREEZE_PROTECTION | DESERT_SKILL2_BIT;
        private static final long MOVEMENT = STUN | FREEZE_PROTECTION | THUNDER_GRAB_BIT
                | FOG_OF_SLEEPING_BIT | POWERRIP_BIT | DESPERADO_BIT | NPC_MURYAN_HOLD_BIT;
        private static final long NPC_CONTROL = STUN | SKILL_FREEZE;
        private static final long NPC_MOVEMENT = STATUS_FREEZE_BIT | POWERRIP_BIT | DESPERADO_BIT;
        private static final long CAST = NPC_CONTROL | STATUS_FREEZE_BIT;
        private static final long SPELL_SILENCE = SILENCE_BIT | AREA_OF_SILENCE_BIT | POISON_SILENCE_BIT;
        private static final long STOPPED_TELEPORT = NPC_CONTROL
                & ~(MOB_RANGESTUN_18_BIT | MOB_RANGESTUN_20_BIT | MOB_RANGESTUN_30_BIT);
        private static final long TELEPORT_ITEM = SHOCK_STUN_BIT | EMPIRE_BIT | BONE_BREAK_BIT
                | SKILL_FREEZE | DESPERADO_BIT;
        private static final long SPELLBOOK_TELEPORT = (TELEPORT_ITEM & ~DESPERADO_BIT)
                | THUNDER_GRAB_BIT | SHADOW_BINDING_BIT;

        private static long restrictionBit(int skillId) {
            return switch (skillId) {
                case SHOCK_STUN -> SHOCK_STUN_BIT;
                case BONE_BREAK -> BONE_BREAK_BIT;
                case EMPIRE -> EMPIRE_BIT;
                case MOB_SHOCKSTUN_30 -> MOB_SHOCKSTUN_30_BIT;
                case MOB_RANGESTUN_18 -> MOB_RANGESTUN_18_BIT;
                case MOB_RANGESTUN_19 -> MOB_RANGESTUN_19_BIT;
                case MOB_RANGESTUN_20 -> MOB_RANGESTUN_20_BIT;
                case Mob_RANGESTUN_30 -> MOB_RANGESTUN_30_BIT;
                case ANTA_SHOCKSTUN -> ANTA_SHOCKSTUN_BIT;
                case OMAN_STUN -> OMAN_STUN_BIT;
                case Maeno_STUN -> MAENO_STUN_BIT;
                case ANTA_MESSAGE_6 -> ANTA_MESSAGE_6_BIT;
                case ANTA_MESSAGE_7 -> ANTA_MESSAGE_7_BIT;
                case ANTA_MESSAGE_8 -> ANTA_MESSAGE_8_BIT;
                case EARTH_BIND -> EARTH_BIND_BIT;
                case ICE_LANCE -> ICE_LANCE_BIT;
                case MOB_BASILL -> MOB_BASILL_BIT;
                case MOB_COCA -> MOB_COCA_BIT;
                case STATUS_FREEZE -> STATUS_FREEZE_BIT;
                case DARK_BLIND -> DARK_BLIND_BIT;
                case PHANTASM -> PHANTASM_BIT;
                case FOG_OF_SLEEPING -> FOG_OF_SLEEPING_BIT;
                case THUNDER_GRAB -> THUNDER_GRAB_BIT;
                case POWERRIP -> POWERRIP_BIT;
                case DESPERADO -> DESPERADO_BIT;
                case DESERT_SKILL2 -> DESERT_SKILL2_BIT;
                case SILENCE -> SILENCE_BIT;
                case AREA_OF_SILENCE -> AREA_OF_SILENCE_BIT;
                case STATUS_POISON_SILENCE -> POISON_SILENCE_BIT;
                case CONFUSION -> CONFUSION_BIT;
                case ABSOLUTE_BARRIER -> ABSOLUTE_BARRIER_BIT;
                case NPC_MURYAN_HOLD -> NPC_MURYAN_HOLD_BIT;
                case 쉐도우제약 -> SHADOW_BINDING_BIT;
                default -> 0L;
            };
        }

        static long PumpStart(long active, int skillId) {
            return active | restrictionBit(skillId);
        }

        static long PumpEnd(long active, int skillId) {
            return active & ~restrictionBit(skillId);
        }

        public static boolean CanAct(CCreature creature) {
            return !creature.hasIndexedSkillEffect(PLAYER_ACTION) && !IsParalyzedOrAsleep(creature);
        }

        public static boolean CanAttack(CCreature creature) {
            return CanAct(creature);
        }

        public static boolean CanContinueAutoAttack(User player) {
            return !player.is_non_action() && !player.hasIndexedSkillEffect(PLAYER_STUN);
        }

        public static boolean CanMove(CCreature creature) {
            return !IsParalyzedOrAsleep(creature) && CanMoveBySkill(creature);
        }

        public static boolean CanMoveBySkill(CCreature creature) {
            return !creature.hasIndexedSkillEffect(MOVEMENT);
        }

        public static boolean CanActNpc(CCreature creature) {
            return !IsParalyzedOrAsleep(creature) && !IsFrozen(creature);
        }

        public static boolean CanMoveNpc(CCreature creature) {
            return !creature.hasIndexedSkillEffect(NPC_MOVEMENT);
        }

        public static boolean CanSpell(CCreature creature) {
            return !IsParalyzedOrAsleep(creature) && !creature.hasIndexedSkillEffect(CAST);
        }

        public static boolean CanSpellNpcAction(CCreature creature) {
            return !HasSilence(creature);
        }

        public static boolean CanUseItem(CCreature creature) {
            return CanAct(creature);
        }

        public static boolean CanChat(CCreature creature) {
            return !creature.hasIndexedSkillEffect(SPELL_SILENCE | CONFUSION_BIT)
                    && !creature.hasSkillEffect(STATUS_CHAT_PROHIBITED);
        }

        public static boolean CanReactBySkill(CCreature creature) {
            return !creature.hasIndexedSkillEffect(REACTION);
        }

        public static CItemTriggerSkills GetItemTriggerSkills(User owner) {
            return owner.getEquipment().getItemTriggerSkills();
        }

        public static boolean CanGetDamageHP(CCreature creature) {
            return !creature.hasIndexedSkillEffect(FREEZE_PROTECTION);
        }

        public static boolean CanGetDamageFromCompanion(CCreature creature) {
            return !creature.hasIndexedSkillEffect(ABSOLUTE_BARRIER_BIT | SKILL_FREEZE);
        }

        public static boolean CanVisionTeleport(CCreature creature) {
            return !creature.hasIndexedSkillEffect(
                    STOPPED_TELEPORT | DESPERADO_BIT | SHADOW_BINDING_BIT)
                    && !creature.hasSkillEffect(버닝샷);
        }

        public static boolean CanRecoverPosition(CCreature creature) {
            return !creature.hasIndexedSkillEffect(STOPPED_TELEPORT | DESPERADO_BIT | STATUS_FREEZE_BIT);
        }

        public static boolean CanUseBlazeStun(CCreature creature) {
            return !creature.hasIndexedSkillEffect(SHOCK_STUN_BIT | EMPIRE_BIT | EARTH_BIND_BIT | BONE_BREAK_BIT);
        }

        public static boolean CanReceiveCrownStun(CCreature creature) {
            return !creature.hasIndexedSkillEffect(SHOCK_STUN_BIT | EMPIRE_BIT | SKILL_FREEZE);
        }

        public static boolean HasShadowBinding(CCreature creature) {
            return creature.hasIndexedSkillEffect(SHADOW_BINDING_BIT);
        }

        public static boolean HasTeleportItemRestriction(CCreature creature) {
            return creature.hasIndexedSkillEffect(TELEPORT_ITEM);
        }

        public static boolean HasInnTeleportRestriction(CCreature creature) {
            return creature.hasIndexedSkillEffect(TELEPORT_ITEM | FOG_OF_SLEEPING_BIT);
        }

        public static boolean HasSpellbookTeleportRestriction(CCreature creature) {
            return creature.hasIndexedSkillEffect(SPELLBOOK_TELEPORT);
        }

        public static boolean IsParalyzedOrAsleep(CCreature creature) {
            return creature.isParalyzed() || creature.isSleeped();
        }

        public static boolean IsAsleep(CCreature creature) {
            return creature.hasIndexedSkillEffect(SLEEP);
        }

        public static boolean IsFrozen(CCreature creature) {
            return creature.hasIndexedSkillEffect(STATUS_FREEZE_BIT);
        }

        public static boolean HasNpcControl(CCreature creature) {
            return creature.hasIndexedSkillEffect(NPC_CONTROL);
        }

        public static boolean HasSpellSilence(CCreature creature) {
            return creature.hasIndexedSkillEffect(SPELL_SILENCE);
        }

        public static boolean HasSilence(CCreature creature) {
            return creature.hasIndexedSkillEffect(SILENCE_BIT);
        }

        public static boolean HasConfusion(CCreature creature) {
            return creature.hasIndexedSkillEffect(CONFUSION_BIT);
        }

        public static boolean HasStun(CCreature creature, int endingSkill) {
            return creature.hasIndexedStunExcept(endingSkill);
        }

        public static boolean HasSkillFreeze(CCreature creature, int endingSkill) {
            return creature.hasIndexedSkillEffect(SKILL_FREEZE & ~restrictionBit(endingSkill));
        }

        public static boolean HasOtherSleep(CCreature creature, int endingSkill) {
            return creature.hasIndexedSkillEffect(SLEEP & ~restrictionBit(endingSkill));
        }

        public static boolean IsSkillFreeze(int skillId) {
            return skillId == ICE_LANCE || skillId == EARTH_BIND;
        }

        public static boolean IsNpcDedicatedControl(int skillId) {
            return npcStunBit(skillId) != 0
                    || (restrictionBit(skillId) & (NPC_CONTROL | SLEEP | POWERRIP_BIT | DESPERADO_BIT)) != 0;
        }

        private static int npcStunBit(int skillId) {
            return switch (skillId) {
                case MOB_TIKAL_RANGE_STUN -> 1;
                case MOB_RANGE_STUN_ALT_19 -> 2;
                case PONOS_SHOCK_STUN -> 4;
                case FAUST_SPIRIT_SHOCK_STUN -> 8;
                default -> 0;
            };
        }

        CCreatureSkillMod() {}

		long[] applied = new long[4];
		int count;
		int hp, mp, ac, mr, er, dg, meleeHit, meleeDamage, rangedDamage, sp;
		int carryLimit, armorReduction, baseMagicHit;
		int rangedHit, rangedCritical, magicCritical, weaponHitRate, magicHit, weaponDamageRate;
		int bowHitRate, bowDamageRate;
		int hpRegen, mpRegen, impactProbability;
		int pvpDamage, pvpReduction, pvpMagicReduction;
		int specialPierce;
		long specialResistance;
		int specialPenalty;
		long potentialMagic, potentialEvasion;

		int primaryStr, primaryDex, primaryInt, primaryWis, primaryCon, primaryCha;

		void addPrimaryLanes(long delta, int sign) {
			primaryStr += sign * ((int) delta & 0xff);
			primaryDex += sign * ((int) (delta >>> 8) & 0xff);
			primaryInt += sign * ((int) (delta >>> 16) & 0xff);
			primaryWis += sign * ((int) (delta >>> 24) & 0xff);
			primaryCon += sign * ((int) (delta >>> 32) & 0xff);
			primaryCha += sign * ((int) (delta >>> 40) & 0xff);
		}

		int waterResistance, windResistance, earthResistance, fireResistance;

		void initializeSkillMod() {
			hp = mp = ac = mr = er = dg = meleeHit = meleeDamage = rangedDamage = sp = 0;
			primaryStr = primaryDex = primaryInt = primaryWis = primaryCon = primaryCha = 0;
			waterResistance = windResistance = earthResistance = fireResistance = 0;
			carryLimit = armorReduction = baseMagicHit = 0;
			rangedHit = rangedCritical = magicCritical = weaponHitRate = magicHit = weaponDamageRate = 0;
			bowHitRate = bowDamageRate = 0;
			hpRegen = mpRegen = impactProbability = 0;
			pvpDamage = pvpReduction = pvpMagicReduction = 0;
			specialPierce = 0;
			specialResistance = 0;
			specialPenalty = 0;
		}

		static long addSpecialLanes(long current, long delta) {
			long result = 0L;
			for (int shift = 0; shift <= 48; shift += 8) {
				final int sum = (int) ((current >>> shift) & 0xffL)
						+ (int) ((delta >>> shift) & 0xffL);
				result |= (long) (sum > 255 ? 255 : sum) << shift;
			}
			return result;
		}

        static int addSpecialPierceLanes(int current, int delta) {
            int result = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                final int sum = ((current >>> shift) & 0xff)
                        + ((delta >>> shift) & 0xff);
                result |= (sum > 255 ? 255 : sum) << shift;
            }
            return result;
        }

        void addSpecialPenalty(int kindIndex, int delta) {
            if (kindIndex < 1 || kindIndex > 4) return;
            final int shift = (kindIndex - 1) << 3;
            final int current = (byte) (specialPenalty >>> shift);
            final int updated = Math.clamp(current + delta, -128, 127);
            specialPenalty = (specialPenalty & ~(0xff << shift)) | ((updated & 0xff) << shift);
        }

		int find(int id) {
			for (int i = 0; i < count * 2; i += 2) if (applied[i] == id) return i;
			return -1;
		}

		long effectivePrimaryStats() {
			if ((primaryStr | primaryDex | primaryInt | primaryWis | primaryCon | primaryCha) == 0) return 0L;
			return packedPrimaryLane(primaryStr, 0) | packedPrimaryLane(primaryDex, 8)
					| packedPrimaryLane(primaryInt, 16) | packedPrimaryLane(primaryWis, 24)
					| packedPrimaryLane(primaryCon, 32) | packedPrimaryLane(primaryCha, 40);
		}

		private static long packedPrimaryLane(int sum, int shift) {
			return (Math.clamp(sum, Byte.MIN_VALUE, Byte.MAX_VALUE) & 0xffL) << shift;
		}
	}

	public void applySkillModifier(int skillId, long captured) {
		applySkillModifier(skillId, captured, false);
	}

    public int ApplyInfectedSkillModifier(int skillId, long captured) {
        return applySkillModifier(skillId, captured, false);
    }

	private int applySkillModifier(int skillId, long captured, boolean changedOtherValues) {
		if (!CSkillInfo.isManaged(skillId)) throw new IllegalArgumentException("Unmanaged skill " + skillId);
		CCreatureSkillMod state = m_SkillMod;
		if (state == null) m_SkillMod = state = new CCreatureSkillMod();
		int index = state.find(skillId);
		if (index >= 0 && state.applied[index + 1] == captured && !changedOtherValues) return 0;
		if (index < 0) {
			index = state.count * 2;
			if (index == state.applied.length)
				state.applied = Arrays.copyOf(state.applied, index << 1);
			state.applied[index] = skillId;
			state.count++;
		}
		state.applied[index + 1] = captured;
        return ValidateSkillModAndNotify(true);
	}

	public void applyPotentialModifier(int hp, int mp, int mr, int sp, int er, int dg) {
		CCreatureSkillMod state = m_SkillMod;
		if (state == null) m_SkillMod = state = new CCreatureSkillMod();
		final long magic = ((long) sp << 32) | Integer.toUnsignedLong(mr);
		final long evasion = ((long) dg << 32) | Integer.toUnsignedLong(er);
		final boolean changed = state.potentialMagic != magic || state.potentialEvasion != evasion;
		state.potentialMagic = magic;
		state.potentialEvasion = evasion;
		applySkillModifier(CSkillId.포텐셜, ((long) mp << 32) | Integer.toUnsignedLong(hp), changed);
	}

	public boolean removeSkillModifier(int skillId, boolean notify) {
        return RemoveInfectedSkillModifier(skillId, notify) >= 0;
    }

    public int RemoveInfectedSkillModifier(int skillId) {
        return Math.max(0, RemoveInfectedSkillModifier(skillId, true));
    }

    private int RemoveInfectedSkillModifier(int skillId, boolean notify) {
		CCreatureSkillMod state = m_SkillMod;
		if (state == null) return -1;
		int index = state.find(skillId);
		if (index < 0) return -1;
		if (skillId == CSkillId.포텐셜) state.potentialMagic = state.potentialEvasion = 0;
		int last = --state.count * 2;
		if (state.count == 0) {
			m_SkillMod = null;
		} else {
			state.applied[index] = state.applied[last];
			state.applied[index + 1] = state.applied[last + 1];
		}
        return ValidateSkillModAndNotify(notify);
    }

	public void validateSkillMod(boolean notify) {
        ValidateSkillModAndNotify(notify);
    }

    private int ValidateSkillModAndNotify(boolean notify) {
		CCreatureSkillMod state = m_SkillMod;
		if (state == null) {
			final int changed = owner.setPumpedSkillModifiers(0, 0, 0, 0, 0, 0, 0, 0L, 0L, 0);
			final boolean specialChanged = owner.ApplySkillCombatModifiers(0, 0L, 0, 0);
			boolean carryChanged = false;
			if (owner instanceof User pc) {
				carryChanged = pc.setPumpedCarryArmorAndAccuracy(0);
				pc.setPumpedRegenAndWeaponRates(0);
				pc.SetRangedSkillCombatBonuses(0L);
				pc.setPumpedPvPMagicDamageReduction(0);
			}
            return notify ? owner.SendSkillStatusUpdate(changed, specialChanged, carryChanged) : 0;
		}
		state.initializeSkillMod();
		for (int i = 0; i < state.count * 2; i += 2)
			CSkillInfo.get((int) state.applied[i]).pump(owner, state.applied[i + 1], state);
		final int evasion = (state.dg << 16) | (state.er & 0xffff);
		final long weapon = ((long) state.rangedHit << 48) | ((state.rangedDamage & 0xffffL) << 32)
				| ((long) (state.meleeDamage & 0xffff) << 16) | (state.meleeHit & 0xffff);
		final long combatRates = ((long) state.weaponHitRate << 48) | ((state.magicHit & 0xffffL) << 32)
                | ((state.magicCritical & 0xffffL) << 16) | (state.rangedCritical & 0xffffL);
        final long elements = ((long) state.fireResistance << 48) | ((state.earthResistance & 0xffffL) << 32)
                | ((state.windResistance & 0xffffL) << 16) | (state.waterResistance & 0xffffL);
		final int changed = owner.setPumpedSkillModifiers(state.hp, state.mp, state.ac, state.mr,
				state.effectivePrimaryStats(), elements, evasion, weapon, combatRates, state.sp);
		final int pvp = (state.pvpReduction << 16) | (state.pvpDamage & 0xffff);
		final boolean specialChanged = owner.ApplySkillCombatModifiers(pvp, state.specialResistance,
				state.specialPenalty, state.specialPierce);
		boolean carryChanged = false;
		if (owner instanceof User pc) {
			final long carryArmorAndAccuracy = ((long) state.baseMagicHit << 32)
                    | ((state.armorReduction & 0xffffL) << 16) | (state.carryLimit & 0xffffL);
			carryChanged = pc.setPumpedCarryArmorAndAccuracy(carryArmorAndAccuracy);
			final long regenAndWeaponRates = ((long) state.impactProbability << 48)
                    | ((state.weaponDamageRate & 0xffffL) << 32)
                    | ((state.mpRegen & 0xffffL) << 16) | (state.hpRegen & 0xffffL);
            pc.setPumpedRegenAndWeaponRates(regenAndWeaponRates);
            pc.SetRangedSkillCombatBonuses(((long) state.bowHitRate << 32)
                    | Integer.toUnsignedLong(state.bowDamageRate));
            pc.setPumpedPvPMagicDamageReduction(state.pvpMagicReduction);
		}
        return notify ? owner.SendSkillStatusUpdate(changed, specialChanged, carryChanged) : 0;
	}

	private static int wardShift(int skillId) {
        return skillId == COUNTER_MAGIC ? 0 : skillId == ERASE_MAGIC ? 32 : -1;
    }

    private void setWard(int shift, int replacement) {
        final long mask = 0xffffffffL << shift;
        final long bits = Integer.toUnsignedLong(replacement) << shift;
        long previous;
        do {
            previous = wards;
        } while (!WARDS.compareAndSet(this, previous, (previous & ~mask) | bits));
    }

    private void activateWard(int skillId) {
        final int shift = wardShift(skillId);
        if (shift < 0) return;
        int generation;
        do {
            generation = WARD_GENERATION.incrementAndGet() & Integer.MAX_VALUE;
        } while (generation == 0);
        setWard(shift, generation | Integer.MIN_VALUE);
    }

    public int claimWard(int skillId) {
        final int shift = wardShift(skillId);
        if (shift < 0) return 0;
        for (;;) {
            final long previous = wards;
            final int active = (int) (previous >>> shift);
            if (active >= 0) return 0;
            if (WARDS.compareAndSet(this, previous, previous & ~(0x80000000L << shift)))
                return active & Integer.MAX_VALUE;
        }
    }

    public void finishWardClaim(int skillId, int claim) {
        final int shift = wardShift(skillId);
        if (shift >= 0 && claim != 0 && (int) (wards >>> shift) == Math.abs(claim)) {
            remove(skillId, claim > 0);
        }
    }

    public boolean contains(int skillId) {
        final int shift = wardShift(skillId);
        if (shift >= 0) return (int) (wards >>> shift) < 0;
        final int bit = CCreatureTrigger.GetBuffTriggerBit(skillId);
        if (bit != 0) return containsActiveSkillFlag(bit);
        for (;;) {
            final int before = revision;
            if ((before & 1) != 0) { Thread.onSpinWait(); continue; }
            final boolean found = indexOf(infectedSkills, size, skillId) >= 0;
            if (isStable(before)) return found;
        }
    }

    public boolean containsActiveSkillFlag(long mask) {
        return containsActiveSkillFlag(mask,
                (mask & CCreatureSkillMod.MOB_SHOCKSTUN_30_BIT) != 0 ? -1 : 0);
    }

    public boolean containsStunExcept(int skillId) {
        return containsActiveSkillFlag(CCreatureSkillMod.STUN & ~CCreatureSkillMod.restrictionBit(skillId),
                ~CCreatureSkillMod.npcStunBit(skillId));
    }

    private boolean containsActiveSkillFlag(long mask, int npcStuns) {
        for (;;) {
            final int before = revision;
            if ((before & 1) != 0) { Thread.onSpinWait(); continue; }
            final boolean found = (activeSkillMask & mask) != 0 || (npcStuns & activeNpcStuns) != 0;
            if (isStable(before)) return found;
        }
    }

	public boolean isEmpty() {
		for (;;) {
			final int before = revision;
			if ((before & 1) != 0) {
				Thread.onSpinWait();
				continue;
			}

			final boolean empty = size == 0;

			if (isStable(before)) {
				return empty;
			}
		}
	}

    public long GetInfectedSkillMaskFromOwner(int first, int last) {
        for (;;) {
            final int before = revision;
            if ((before & 1) != 0) { Thread.onSpinWait(); continue; }
            final int count = size;
            final int[] slots = infectedSkills;
            if (count > capacity(slots)) continue;
            long mask = 0;
            for (int i = 0; i < count; i++) {
                final int id = slots[i];
                if (id >= first && id <= last) mask |= 1L << (id - first);
            }
            if (isStable(before)) return mask;
        }
    }

    public record ActiveSnapshot(long[] effects, int spriteId, boolean supportBerserkers) {
        public ActiveSnapshot(long[] effects, int spriteId) {
            this(effects, spriteId, false);
        }
        public static final ActiveSnapshot EMPTY = new ActiveSnapshot(NO_ACTIVE_EFFECTS, 0);
    }

    public ActiveSnapshot snapshotActive(IntPredicate include,
            int firstSpriteEffect, int secondSpriteEffect) {
        long[] matched = NO_ACTIVE_EFFECTS;
        for (;;) {
            final int before = revision;
            if ((before & 1) != 0) {
                Thread.onSpinWait();
                continue;
            }
            final int count = size;
            final int[] slots = infectedSkills;
            if (count > capacity(slots)) continue;
            int used = 0;
            long selected = 0L;
            boolean includeSprite = false;
            for (int i = 0; i < count; i++) {
                final int id = slots[i];
                final int shift = wardShift(id);
                if ((shift >= 0 && (int) (wards >>> shift) >= 0) || !include.test(id)) continue;
                if (count <= Long.SIZE) {
                    selected |= 1L << i;
                } else {
                    if (matched.length < count) matched = new long[count];
                    matched[used] = ((long) id << 32) | Math.max(0, slots[capacity(slots) + i]);
                }
                used++;
                includeSprite |= id == firstSpriteEffect || id == secondSpriteEffect;
            }
            if (selected != 0L) {
                if (matched.length != used) matched = new long[used];
                for (int i = 0; i < used; i++) {
                    final int slot = Long.numberOfTrailingZeros(selected);
                    matched[i] = ((long) slots[slot] << 32) | Math.max(0, slots[capacity(slots) + slot]);
                    selected &= selected - 1;
                }
            }
            final int transform = owner.getTransformId();
            final int sprite = includeSprite ? (transform == 0 ? owner.getCurrentSpriteId() : transform) : 0;
            final boolean support = supportBerserkers;
            if (!isStable(before)) continue;
            if (used == 0) return ActiveSnapshot.EMPTY;
            return new ActiveSnapshot(used == matched.length ? matched : Arrays.copyOf(matched, used), sprite, support);
        }
    }

	public int getRemainingTimeSec(int skillId) {
        final int shift = wardShift(skillId);
		for (;;) {
			final int before = revision;
			if ((before & 1) != 0) {
				Thread.onSpinWait();
				continue;
			}

			final int[] slots = infectedSkills;
			final int offset = indexOf(slots, size, skillId);
			final int result = offset < 0 ? -1 : Math.max(0, slots[capacity(slots) + offset]);

			if (isStable(before)) {
				return shift >= 0 && (int) (wards >>> shift) >= 0 ? -1 : result;
			}
		}
	}

	public void put(int skillId, int timeMillis) {
		put(skillId, timeMillis, UNATTRIBUTED_ARMOR_BREAK, -1);
	}

	public void putArmorBreak(int timeMillis, long source) {
		put(ARMOR_BRAKE, timeMillis, source, -1);
	}

	public long armorBreakSource() {
		return armorBreakSource;
	}

    public void putBerserkers(int timeMillis, boolean support) {
        put(BERSERKERS, timeMillis, UNATTRIBUTED_ARMOR_BREAK, support ? 1 : 0);
    }

	private void put(int skillId, int timeMillis, long source, int berserkersVariant) {
		beginWrite();
		try {
			final int newRemaining =
					timeMillis > 0
							? Math.max(1, timeMillis / 1000)
							: -1;

			final long nextTick =
					newRemaining >= 0
							? System.currentTimeMillis() + 1000L
							: 0L;

			final int offset = indexOf(infectedSkills, size, skillId);
			if (offset >= 0) {
				final int oldRemaining = infectedSkills[capacity(infectedSkills) + offset];
                if (skillId == BERSERKERS && berserkersVariant >= 0) {
                    supportBerserkers = berserkersVariant == 1;
                    if (!supportBerserkers && timeMillis > 0 && oldRemaining >= 0
                            && (long) oldRemaining * 1000L >= timeMillis) return;
                }

				if (oldRemaining >= 0 && newRemaining < 0) {
					timedCount--;
				} else if (oldRemaining < 0 && newRemaining >= 0) {
					timedCount++;
				}

				infectedSkills[capacity(infectedSkills) + offset] = newRemaining;
				setDeadline(offset, nextTick);
				if (skillId == ARMOR_BRAKE) armorBreakSource = source;
                activateWard(skillId);
				return;
			}

			if (size == capacity(infectedSkills)) growSlots();
			infectedSkills[size] = skillId;
			infectedSkills[capacity(infectedSkills) + size] = newRemaining;
			setDeadline(size, nextTick);
			size++;
			activeSkillMask = CCreatureSkillMod.PumpStart(
					CCreatureTrigger.PumpStart(activeSkillMask, skillId), skillId) | experienceSkillBit(skillId);
            activeNpcStuns |= CCreatureSkillMod.npcStunBit(skillId);
			if (skillId == ARMOR_BRAKE) armorBreakSource = source;
            if (skillId == BERSERKERS) supportBerserkers = berserkersVariant == 1;

			if (newRemaining >= 0) {
				timedCount++;
			}
            activateWard(skillId);
		} finally {
			endWrite();
		}
	}

	public boolean remove(int skillId, boolean stop) {
		boolean removed = false;

		beginWrite();
		try {
			final int offset = indexOf(infectedSkills, size, skillId);
			if (offset >= 0) {
				removeAt(offset);
				removed = true;

				if (timedCount == 0) {
					invalidateHeartbeat();
				}
			}
		} finally {
			endWrite();
		}

		if (removed) {
			if (stop) {
				final var pc = owner instanceof User player ? player : null;
				final var session = pc == null ? null : pc.BeginParamChange();
				try { stopSkillAndRetire(skillId); }
				finally { if (pc != null) pc.EndParamChange(session); }
			} else {
				removeSkillModifier(skillId, false);
			}
		}

		return removed;
	}

	public int clear() {
        activeAura = null;
        receivedAura = null;
		beginWrite();
		try {
			if (owner instanceof User pc) {
				pc.setLastImmuneLevel(0, 0);
				pc.clearFocusWaveFromOwner();
			}
			size = 0;
			timedCount = 0;
			activeSkillMask = 0;
            activeNpcStuns = 0;
            supportBerserkers = false;
			armorBreakSource = 0L;
            wards = 0L;
			invalidateHeartbeat();
		} finally {
			endWrite();
		}
		if (m_SkillMod != null) {
			m_SkillMod = null;
			validateSkillMod(false);
		}
		return heartbeatGeneration;
	}

	public int tryArmHeartbeat() {
		if (heartbeatArmed || timedCount <= 0) {
			return 0;
		}

        return armHeartbeat();
    }

    public int reserveTransformHeartbeat() {
        if (heartbeatArmed && timedCount > 0) return 0;
        return armHeartbeat();
    }

    private int armHeartbeat() {
		int next = heartbeatGeneration + 1;
		if (next == 0) {
			next = 1;
		}

		heartbeatGeneration = next;
		heartbeatArmed = true;
		return next;
	}

	public boolean isHeartbeatValid(int generation) {
		return generation != 0
				&& heartbeatArmed
				&& heartbeatGeneration == generation
				&& timedCount > 0;
	}

	public void releaseHeartbeat(int generation) {
		if (generation != 0
				&& heartbeatArmed
				&& heartbeatGeneration == generation) {

			heartbeatArmed = false;
		}
	}

	public long onHeartbeat(int generation) {
		if (!isHeartbeatValid(generation)) {
			return 0L;
		}

		int firstExpired = 0;
		int expiredCount = 0;
		long nextDue = Long.MAX_VALUE;

		beginWrite();
		try {

			final long now = System.currentTimeMillis();

			final int seconds = capacity(infectedSkills);
			int offset = 0;
			while (offset < size) {
				final int remaining = infectedSkills[seconds + offset];
				if (remaining < 0) {
					offset++;
					continue;
				}

				long due = deadline(offset);

				if (now >= due) {
					long elapsedTicks = ((now - due) / 1000L) + 1L;

					final int id = infectedSkills[offset];
					final boolean paused = id == CSkillId.EXP_POTION
							&& owner.getMap() != null && AreaBasedRule.isRawSafetyTile(owner);
					if (!paused) {
						if (elapsedTicks >= remaining) {
							if (expiredCount == 0) firstExpired = id;
							else saveAdditionalExpiry(expiredCount - 1, id);
							expiredCount++;
							removeAt(offset);
							continue;
						}
						infectedSkills[seconds + offset] = remaining - (int) elapsedTicks;
					}
					due += elapsedTicks * 1000L;
					setDeadline(offset, due);
				}

				if (due < nextDue) nextDue = due;
				offset++;
			}

			if (timedCount <= 0) {
				heartbeatArmed = false;
				nextDue = Long.MAX_VALUE;
			}
		} finally {
			endWrite();
		}

		final int expiryRevision = expiredCount == 0 ? 0 : revision;
		final boolean invisibilityExpired = expiredCount != 0 && stopExpiredSkills(firstExpired, expiredCount);
		if (invisibilityExpired && owner instanceof User pc
				&& !pc.isInvisble()) {
			NpcEventFactory.onPlayerVisibilityRestored(pc);
		}

		if (expiredCount != 0) {
			if (!isHeartbeatValid(generation)) return 0L;
			if (expiryRevision != revision) {
				nextDue = Long.MAX_VALUE;
				for (int offset = 0; offset < size; offset++) {
					if (infectedSkills[capacity(infectedSkills) + offset] >= 0)
						nextDue = Math.min(nextDue, deadline(offset));
				}
			}
		}
		if (nextDue == Long.MAX_VALUE) {
			return 0L;
		}

		final long delay = nextDue - System.currentTimeMillis();

		if (delay <= 0L) {
			return 1L;
		}
		return delay > 1000L ? 1000L : delay;
	}

	private boolean stopExpiredSkills(int firstExpired, int expiredCount) {
		final var pc = owner instanceof User player ? player : null;
		final var session = pc == null ? null : pc.BeginParamChange();
		boolean invisibilityExpired = false;
		try {
			for (int i = 0; i < expiredCount; i++) {
				final int expiredId = i == 0 ? firstExpired : expiredScratch[i - 1];
				if (contains(expiredId)) continue;
				if (expiredId == CSkillId.INVISIBILITY || expiredId == CSkillId.BLIND_HIDING)
					invisibilityExpired = true;
				try {
					stopSkillAndRetire(expiredId);
				} catch (Throwable failure) {
					LOG.log(Level.WARNING, "Skill expiry cleanup failed: " + expiredId, failure);
				}
			}
		} finally {
			if (pc != null) pc.EndParamChange(session);
		}
		return invisibilityExpired;
	}

	private void stopSkillAndRetire(int id) {
		try { CSkillStop.stopSkill(owner, id); }
		finally { retireModifierIfInactive(id); }
	}

	private void retireModifierIfInactive(int id) {
		if (m_SkillMod != null && m_SkillMod.find(id) >= 0 && !contains(id))
			removeSkillModifier(id, false);
	}

	private void beginWrite() {
		revision++;
		VarHandle.storeStoreFence();
	}

	private void endWrite() {
		revision++;
	}

	private boolean isStable(int before) {
		VarHandle.loadLoadFence();
		return before == revision;
	}

	private static int capacity(int[] slots) { return slots.length >>> 2; }

	private long deadline(int index) {
		int word = (infectedSkills.length >>> 1) + 2 * index;
		return ((long) infectedSkills[word] << 32) | Integer.toUnsignedLong(infectedSkills[word + 1]);
	}

	private void setDeadline(int index, long millis) {
		int word = (infectedSkills.length >>> 1) + 2 * index;
		infectedSkills[word] = (int) (millis >>> 32);
		infectedSkills[word + 1] = (int) millis;
	}

	private static int indexOf(int[] slots, int count, int skillId) {
		if (count > capacity(slots)) return -1;
		for (int i = 0; i < count; i++) {
			if (slots[i] == skillId) return i;
		}
		return -1;
	}

	private void removeAt(int offset) {
		final int skillId = infectedSkills[offset];
		final int seconds = capacity(infectedSkills);
        final int wardShift = wardShift(skillId);
        if (wardShift >= 0) setWard(wardShift, 0);
		if (skillId == ARMOR_BRAKE) armorBreakSource = 0L;
        if (skillId == BERSERKERS) supportBerserkers = false;
		if (skillId == CSkillId.IMMUNE_TO_HARM && owner instanceof User pc) pc.setLastImmuneLevel(0, 0);
		activeSkillMask = CCreatureSkillMod.PumpEnd(
				CCreatureTrigger.PumpEnd(activeSkillMask, skillId), skillId) & ~((long) experienceSkillBit(skillId));
        activeNpcStuns &= ~CCreatureSkillMod.npcStunBit(skillId);
		if (infectedSkills[seconds + offset] >= 0) timedCount--;

		final int tail = --size;
		if (offset != tail) {
			infectedSkills[offset] = infectedSkills[tail];
			infectedSkills[seconds + offset] = infectedSkills[seconds + tail];
			setDeadline(offset, deadline(tail));
		}
		infectedSkills[tail] = 0;
		infectedSkills[seconds + tail] = 0;
		setDeadline(tail, 0L);
	}

	private int experienceSkillBit(int skillId) {
		return owner instanceof User ? ExpBonusState.activeSkillBit(skillId) : 0;
	}

	private void invalidateHeartbeat() {
		if (!heartbeatArmed) {
			return;
		}

		heartbeatArmed = false;

		int next = heartbeatGeneration + 1;
		if (next == 0) {
			next = 1;
		}
		heartbeatGeneration = next;
	}

	private void growSlots() {
		int[] old = infectedSkills;
		int previous = capacity(old);
		int next = previous == 0 ? (owner instanceof User ? PLAYER_CAPACITY : NPC_CAPACITY) : previous * 2;
		int[] grown = new int[Math.multiplyExact(next, 4)];
		if (size != 0) {
			System.arraycopy(old, 0, grown, 0, size);
			System.arraycopy(old, previous, grown, next, size);
			System.arraycopy(old, previous * 2, grown, next * 2, size * 2);
		}
		infectedSkills = grown;
	}

	private void saveAdditionalExpiry(int index, int id) {
		if (expiredScratch == null) expiredScratch = new int[4];
		else if (index == expiredScratch.length)
			expiredScratch = Arrays.copyOf(expiredScratch, index * 2);
		expiredScratch[index] = id;
	}
}
