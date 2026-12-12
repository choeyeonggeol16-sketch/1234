package l1j.server.server.model.character.action;

import l1j.server.server.packets.Protocol.MainServer.PlaySupport.PlaySupport2019;

import java.util.Random;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.instance.DogFightAttackHandler;
import l1j.server.server.model.character.combat.arena.dogfight.instance.DogFightInstance;
import l1j.server.server.ActionCodes;
import l1j.server.server.datatables.WeaponAddDamage;
import l1j.server.server.model.*;
import l1j.server.server.model.Instance.L1ClanJoinInstance;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1GuardianInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.item.EquipmentBlessing;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1ScarecrowInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.character.transform.CTransform;
import l1j.server.server.model.character.transform.CTransformCombatData;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.combat.attack.CEnchantedWeaponMagic;
import l1j.server.server.model.character.combat.attack.CChaoticWeaponDamage;
import l1j.server.server.model.character.combat.attack.CWeaponProcHit;
import l1j.server.server.model.character.combat.attack.DamageReductionHelper;
import l1j.server.server.model.character.combat.attack.HitEvasionModel;
import l1j.server.server.model.character.combat.attack.KeylinkBalanceConfig;
import l1j.server.server.model.character.combat.attack.L1AttackHelper;
import l1j.server.server.model.character.combat.attack.L1AttackPacketHelper;
import l1j.server.server.model.character.combat.attack.L1DamageCalcHelper;
import l1j.server.server.model.character.combat.attack.L1SkillProcHelper;
import l1j.server.server.model.character.combat.attack.L1UndeadBonusHelper;
import l1j.server.server.model.character.combat.attack.L1WeaponAttrEnchantHelper;
import l1j.server.server.model.character.combat.attack.L1WeaponDurabilityHelper;
import l1j.server.server.model.character.combat.attack.NpcStatusAttackHelper;
import l1j.server.server.model.character.combat.attack.TargetSizeHelper;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.combat.mortalbody.MortalBodyProcEngine;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.animation.CSpriteTiming;
import l1j.server.server.model.character.companion.instance.CompanionAttackHandler;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.helper.WeakExposeHelper;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic;
import l1j.server.server.model.map.CGeoData;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_AttackCritical;
import l1j.server.server.model.network.core.sc.packet.SC_AttackMissPacket;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacketForNpc;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_UseArrowSkill;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.L1Type;
import l1j.server.server.types.Point;
import l1j.server.server.utils.CommonUtil;
import l1j.server.server.utils.GameUtils;
import l1j.server.server.utils.TYUtil;
public final class CAttackAction extends CNewAction {

    private static final Logger LOG = Logger.getLogger(CAttackAction.class.getName());

    /** 변신 스프라이트별 화살 그래픽 ID (활 + 스트링 공용) */
    public static int getArrowGfxId(int spriteId) {
        switch (spriteId) {
        case 21132: case 21136: return 21427;
        case 21233:             return 20003;
        case 19514: case 21209: case 21258: case 21405: case 21409: return 20542;
        case 20528:             return 20005;
        case 18398:             return 8904;
        case 18391:             return 8916;
        case 18394:             return 13656;
        case 21140:             return 19999;
        case 21226:             return 20001;
        case 7967:              return 7972;
        case 11402: case 8900:  return 8904;
        case 11406: case 8913:  return 8916;
        case 13631:             return 13656;
        case 13635:             return 13658;
        case 15814:             return 12243;
        case 16002: case 16074: return 16078;
        default:                return 2989;
        }
    }

    // The PC action owns its target data for the lifetime of its controller.
    private final AttackTargetDataType m_TargetData = new AttackTargetDataType();

    CAttackAction(CCreatureController controller) {
        super(controller);
    }

    public static boolean isSpecialNpcImmune(L1PcInstance attacker, L1NpcInstance target) {
        if (attacker == null || target == null || target.getNpcTemplate() == null) return true;
        final int id = target.getNpcTemplate().get_npcId();
        if (target.getHiddenStatus() != L1NpcInstance.HIDDEN_STATUS_NONE) return true;
        if (id == 8500138) return true;
        if (id >= 45912 && id <= 45915 && !attacker.hasSkillEffect(L1SkillId.STATUS_HOLY_WATER)) return true;
        if (id == 45916 && !attacker.hasSkillEffect(L1SkillId.STATUS_HOLY_MITHRIL_POWDER)) return true;
        if (id == 45941 && !attacker.hasSkillEffect(L1SkillId.STATUS_HOLY_WATER_OF_EVA)) return true;
        if (id >= 46068 && id <= 46091 && attacker.getCurrentSpriteId() == 6035) return true;
        if (id >= 46092 && id <= 46106 && attacker.getCurrentSpriteId() == 6034) return true;
        final int gfx = target.getNpcTemplate().get_gfxid();
        if (gfx == 7684 && !attacker.hasSkillEffect(L1SkillId.PAP_FIVEPEARLBUFF)) return true;
        if (gfx == 7805 && !attacker.hasSkillEffect(L1SkillId.PAP_MAGICALPEARLBUFF)) return true;
        if (gfx == 7720) return true;
        if ((id == RaidLoadManager.MRS_SP_VALAKAS_HPABSORB_ID
                || id == RaidLoadManager.MRS_SP_VALAKAS_MPABSORB_ID) && !attacker.isValakasProduct()) return true;
        return false;
    }

    private AttackTargetDataType GetTargetData() {
        return m_TargetData;
    }

    /**
     * 서버가 소유하는 다음 공격 가능 시각.
     * 클라이언트 패킷 간격은 절대 기준으로 사용하지 않는다.
     */
    private long nextAttackTimeMs;

    @Override
    public boolean OnStart() {
        AddTimer(1);
        return true;
    }

    @Override
    public boolean OnTick(long nowMs) {
        final L1PcInstance owner = controller.actor();
        if (owner == null
                || owner.getNetConnection() == null
                || !owner.getNetConnection().isConnected()) {
            return true;
        }

        final boolean isAuto = controller.isAutoAttack();

        if (owner.isInvisDelay()) {
            AddTimer(1);
            return false;
        }

        if (!isAuto) {
            final long moveDelay = nowMs - owner.getLastMoveActionMillis();
            if (moveDelay >= 0L && moveDelay < 300L) {
                AddTimer(1);
                return false;
            }
        }

        if (isAuto && controller.HasPendingAction()) {
            return true;
        }

        if (owner.isDead() || owner.isGhost() || owner.get_teleport()) {
            return true;
        }

        if (isAuto && !CCreatureSkillMod.CanContinueAutoAttack(owner)) {
            AddTimer(5);
            return false;
        }

        /*
         * 서버가 계산한 최종 공격 interval이 유일한 공속 기준이다.
         * 변신/무기/공속 물약/버프 등의 보정은 getCurrentSpriteInterval() 내부에서 끝난다.
         */
        final EActionCodes attackMotion = EActionCodes.fromInt(owner.getCurrentWeapon() + 1);
        final int focusLevel = owner.getFocusWaveLevel();
        long intervalMs = owner.getCurrentSpriteInterval(attackMotion);

        if (intervalMs <= 0L) {
            return true;
        }

        final long remainMs = nextAttackTimeMs - nowMs;
        if (remainMs > 0L) {
            if (isAuto) {
                AddTimer(controller.millisToTicks(remainMs));
                return false;
            }
            return true;
        }

        final int tId = controller.i0();
        final int x = controller.i1();
        final int y = controller.i2();

        nextAttackTimeMs = nowMs + intervalMs;
        if (!OnHitTime(owner, tId, x, y, isAuto)) return true;

        // The hit already consumed its deadline. The changed stage owns the new wait.
        if (focusLevel != 0 && focusLevel != owner.getFocusWaveLevel()) {
            final long nextInterval = owner.getCurrentSpriteInterval(attackMotion);
            if (nextInterval > 0) {
                intervalMs = nextInterval;
                nextAttackTimeMs = nowMs + intervalMs;
            }
        }
        if (!isAuto || tId <= 0 || !CanContinueAttack(owner, tId)) {
            return true;
        }

        /* 다음 자동공격은 서버 interval이 끝난 뒤 한 번만 깨운다. */
        AddTimer(controller.millisToTicks(intervalMs));
        return false;
    }

    private boolean CanContinueAttack(L1PcInstance owner, int tId) {
        if (controller.HasPendingAction()) {
            return false;
        }
        final CWorldObject targetObj = CWorld.getInstance().findObject(tId);
        if (PlaySupport2019.rejectHuntTarget(owner, tId, targetObj)) return false;
        if (!(targetObj instanceof L1Character target)) {
            return false;
        }

        final L1Map terrain = owner.getMap();
        final long origin = owner.publishedTileOn(terrain);
        final long destination = target.publishedTileOn(terrain);
        if (target.isDead() || target.isInvisble()
                || origin == CWorldObject.NO_PUBLISHED_TILE || destination == CWorldObject.NO_PUBLISHED_TILE
                || !Point.isInScreen(CWorldObject.tileX(origin), CWorldObject.tileY(origin),
                        CWorldObject.tileX(destination), CWorldObject.tileY(destination))) {
            return false;
        }
        return !(target instanceof L1PcInstance targetPc) || !targetPc.get_teleport();
    }

    private boolean OnHitTime(L1PcInstance owner, int tId, int x, int y, boolean isAuto) {
        if (!isAuto && tId == 0) {
            BroadcastEmptyAttack(owner, x, y);
            return true;
        }

        if (!CheckAttackValidity(owner, tId, isAuto)) {
            return false;
        }

        final CWorldObject obj = CWorld.getInstance().findObject(tId);
        if (PlaySupport2019.rejectHuntTarget(owner, tId, obj)) return false;
        if (obj == null || !obj.instanceOf(L1Type.L1TYPE_CHARACTER)) {
            if (!isAuto) {
                BroadcastEmptyAttack(owner, x, y);
            }
            return false;
        }

        if (!CheckAttackable(owner, obj, x, y, isAuto)) {
            return false;
        }

        DoAttack(owner, (L1Character) obj, x, y);
        return true;
    }

    private static void BroadcastEmptyAttack(L1PcInstance owner, int x, int y) {
        owner.setHeading(owner.targetDirection(x, y));
        SC_AttackStatus.sendAndBroadcast(owner, 0, owner.getCurrentWeapon() + 1, true);
    }

    private boolean CheckAttackValidity(
            L1PcInstance owner,
            int tId,
            boolean isAuto) {

        if (owner.getWeapon() == null
                && !CTransform.canAttackWithoutWeapon(owner.getCurrentSpriteId())) return false;

        if (!owner.hasSkillEffect(L1SkillId.비욘드)) {
            owner.killSkillEffectTimer(L1SkillId.MEDITATION);
        }

        if (owner.hasSkillEffect(L1SkillId.MOEBIUS)) {
            owner.killSkillEffectTimer(L1SkillId.MOEBIUS);

            l1j.server.server.packets.Protocol.MainServer.Proto.SC_SPELL_BUFF_NOTI.eNotiType notiWire_notiType = null;
            int notiWire_spellId = 0;
            int notiWire_duration = 0;
            int notiWire_offIconId = 0;
            int notiWire_endStrId = 0;
            boolean notiWire_isGood = false;
            int notiWire_bit = 0;



            { notiWire_bit |= 1; notiWire_notiType = eNotiType.END; }
            { notiWire_bit |= 2; notiWire_spellId = L1SkillId.MOEBIUS; }
            { notiWire_bit |= 4; notiWire_duration = 0; }
            { notiWire_bit |= 32; notiWire_offIconId = 9443; }
            { notiWire_bit |= 512; notiWire_endStrId = 5551; }
            { notiWire_bit |= 1024; notiWire_isGood = true; }

            SC_SPELL_BUFF_NOTI.sendFields(
                    owner, notiWire_notiType, notiWire_spellId, notiWire_duration, null, 0, notiWire_offIconId, 0, 0, 0,
                    notiWire_endStrId, notiWire_isGood, 0, 0, 0, notiWire_bit);
            SC_ServerMessage.send(owner, 5551);
        }

        if (tId <= 0) {
            return false;
        }

        if (owner.isGmInvis()
                || owner.is_non_action()
                || owner.isDead()
                || owner.isInvisble()
                || owner.isGhost()
                || owner.get_teleport()) {
            return false;
        }

        if (owner.hasSkillEffect(L1SkillId.BLIND_HIDING)
                || !CCreatureSkillMod.CanAttack(owner)) {
            return false;
        }

        if (!owner.is_top_ranker()
                && owner.getInventory().getWeight100() > 82) {

            SC_ServerMessage.send(owner, 110);

            return false;
        }

        final int mid = owner.getMapId();

        if (!(mid >= 2600 && mid <= 2699)
                && owner.getInventory().IsEquippedByClassID(203003)) {

            if (!isAuto) {
                owner.sendPackets(
                        "화룡의 안식처에서만 사용이 가능합니다.");
            }

            return false;
        }

        owner.offFishing();
        return true;
    }

    private boolean CheckAttackable(
            L1PcInstance owner,
            CWorldObject obj,
            int x,
            int y,
            boolean isAuto) {

        if (Config.METICE_CLAN_ATTACK_CUTTER
                && obj instanceof L1NpcInstance) {

            final L1NpcInstance npc =
                    (L1NpcInstance) obj;

            final int npcId =
                    npc.getNpcTemplate().get_npcId();

            final int[] bossIds =
                    TYUtil.GetIntTokenizeIntArray(
                            Config.BossAreaAttrBossIds);

            if (owner.getClanid()
                    == Config.신규혈맹클랜) {

                for (int bossId : bossIds) {
                    if (npcId == bossId) {
                        SC_SystemMessage.send(owner, "\\f4[!] "
                                                + Config.신규혈맹이름
                                                + "혈맹은 해당 보스사냥이 제한 됩니다.");

                        return false;
                    }
                }
            }
        }

        if (!owner.isGm()
                && obj instanceof L1PcInstance) {

            final int spr =
                    owner.getCurrentSpriteId();

            if (spr == 12015
                    || spr == 5641
                    || spr == 11685
                    || spr == 11620
                    || spr == 11621) {

                owner.sendPackets(
                        "전설/신화 변신상태에서는 PVP가 불가합니다.");

                return false;
            }
        }

        if (obj instanceof L1NpcInstance
                && ((L1NpcInstance) obj).getHiddenStatus() != 0) {
            return false;
        }

        if (obj instanceof L1ClanJoinInstance) {
            CIOThreadCallback.do_clanjoin(
                    owner,
                    (L1ClanJoinInstance) obj);

            return false;
        }

        if (!(obj instanceof L1Character)) {
            return false;
        }

        final L1Character target = (L1Character) obj;

        if (target.isDead() || target.isInvisble()) {
            return false;
        }

        final L1Map terrain = owner.getMap();
        final long origin = owner.publishedTileOn(terrain);
        final long destination = target.publishedTileOn(terrain);
        if (origin == CWorldObject.NO_PUBLISHED_TILE || destination == CWorldObject.NO_PUBLISHED_TILE) {
            return false;
        }

        final int ox = CWorldObject.tileX(origin), oy = CWorldObject.tileY(origin);
        final int targetX = CWorldObject.tileX(destination), targetY = CWorldObject.tileY(destination);
        if (!Point.isInScreen(ox, oy, targetX, targetY)) return false;

        final CSpriteTiming sInfo = target.getCurrentSprite();

        final int range = owner.getAttackRang();

        int targetWidth = 1;
        int targetHeight = 1;

        if (sInfo != null) {
            targetWidth =
                    Math.max(
                            1,
                            sInfo.getWidth());

            targetHeight =
                    Math.max(
                            1,
                            sInfo.getHeight());
        }

        final int dx =
                Math.abs(
                        ox - targetX);

        final int dy =
                Math.abs(
                        oy - targetY);

        final int limitX =
                range
                        + Math.max(
                                0,
                                targetWidth - 1);

        final int limitY =
                range
                        + Math.max(
                                0,
                                targetHeight - 1);

        if (!isAuto) {
            if (Math.abs(targetX - x)
                    > range + 1
                    || Math.abs(targetY - y)
                            > range + 1) {
                return false;
            }

            return dx <= limitX
                    && dy <= limitY;
        }

        if (dx <= limitX
                && dy <= limitY) {
            return true;
        }

        if (range == 1) {
            return false;
        }

        if (range >= 2
                && dx <= limitX + 1
                && dy <= limitY + 1) {

            final long moveDelay =
                    System.currentTimeMillis()
                            - owner.getLastMoveActionMillis();

            return moveDelay < 300L;
        }

        return false;
    }

    private void DoAttack(L1PcInstance owner, L1Character target, int x, int y) {
        if (owner.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)) {
            owner.removeSkillEffect(L1SkillId.ABSOLUTE_BARRIER);
        }

        owner.delInvis();
        owner.getRegenController().OnAttack(System.currentTimeMillis());

        if (target.isDead()) {
            BroadcastEmptyAttack(owner, x, y);
        } else {
            controller.DoAttack(owner, target);
        }
    }

    // PC controller and NPC actor each own their normal attack data.
    // A concurrent or nested attack must never overwrite the live data.
    // Allocate only for that exceptional execution; there is no worker pool.
    private static AttackTargetDataType BeginAttack(L1Character attacker, L1Character target) {
        AttackTargetDataType data = null;
        if (attacker instanceof L1PcInstance pc) {
            final CCreatureController cc = pc.getCreatureController();
            if (cc != null) data = cc.attackAction().GetTargetData();
        } else if (attacker instanceof L1NpcInstance npc) {
            data = npc.GetAttackTargetData();
        }
        if (data != null && data.TryBeginAttack(attacker, target)) return data;
        return new AttackTargetDataType(attacker, target);
    }

    // Keep preparation, attack broadcast and damage commit separate, as in
    // L2OFF. All three still execute in the original L1 hit-time callback:
    // L1 damage calculations and reactions may have immediate side effects.
    private static final int ATTACK_HANDLED = 0;
    private static final int ATTACK_BROADCAST_ONLY = 1;
    private static final int ATTACK_COMMIT = 2;
    private static final int ATTACK_COMMIT_REDUCED_HIT = 3;

    private static int GenerateAttackTargetData(AttackTargetDataType attack, boolean poison,
            long focusTargetLife) {
        if (!attack.calcHit(true)) return ATTACK_COMMIT;

        final int type = attack._calcType;
        if (type == AttackTargetDataType.PC_PC) {
            if (attack._weaponType2 == 17) {
                // Keylink retains the magic reaction path.
                if (CCreatureTrigger.TriggerSkillByMagicDamage(attack._pc, attack._targetPc)) {
                    attack.set_hit(false);
                    return ATTACK_BROADCAST_ONLY;
                }
            } else if (CCreatureTrigger.TriggerSkillByDamage(attack, attack._pc, attack._targetPc,
                    true, focusTargetLife)) {
                return ATTACK_HANDLED;
            }
            attack._pc.set_pet_target(attack._targetPc);
        } else if (type == AttackTargetDataType.NPC_PC || type == AttackTargetDataType.NPC_NPC) {
            if (CCreatureTrigger.TriggerSkillByDamage(attack, attack._npc, attack._target, true, 0L)) {
                return ATTACK_HANDLED;
            }
        }

        final boolean reducedPhysicalHit = attack.calculateDamage(true);
        if (type == AttackTargetDataType.PC_PC) {
            if (attack.bIsHit && attack._weaponType2 != 17)
                attack.addPcPoisonAttack(attack._pc, attack._targetPc);
        } else if (type == AttackTargetDataType.PC_NPC && poison && attack.bIsHit) {
            attack.addPcPoisonAttack(attack._pc, attack._targetNpc);
        }
        return reducedPhysicalHit ? ATTACK_COMMIT_REDUCED_HIT : ATTACK_COMMIT;
    }

    private static void ActionBroadcastAttack(AttackTargetDataType attack) {
        attack.action();
    }

    private static void OnHitTarget(AttackTargetDataType attack) {
        // Position or door changes before animation may invalidate the hit.
        attack.commit();
    }

    private static void DoAttack(L1Character attacker, L1Character target, boolean poison) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            final long focusTargetLife = attack.focusTargetLife();
            final int result = GenerateAttackTargetData(attack, poison, focusTargetLife);
            if (result == ATTACK_HANDLED) return;
            ActionBroadcastAttack(attack);
            if (result != ATTACK_BROADCAST_ONLY) {
                attack.commitOriginalAttack(result == ATTACK_COMMIT_REDUCED_HIT, focusTargetLife);
            }
        } finally {
            attack.EndAttack();
        }
    }

    public static void attackPcNpc(L1PcInstance attacker, L1NpcInstance target, boolean poison) {
        DoAttack(attacker, target, poison);
    }

    /** An NPC which only animates a rejected attack, with no combat roll. */
    public static void swingOnly(L1PcInstance attacker, L1NpcInstance target) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            ActionBroadcastAttack(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** Non-damageable NPC still performs hit logic before animating. */
    public static void hitAndSwing(L1PcInstance attacker, L1NpcInstance target) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            attack.calcHit();
            ActionBroadcastAttack(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** Special elf-only guardian rewards, with the original hit/reward/damage order. */
    public static void attackGuardianBarehanded(L1PcInstance attacker,
                                                L1GuardianInstance target) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            if (attack.calcHit()) {
                if (!target.onGuardianBarehandedHit(attacker)) {
                    return; // original no-reward early return
                }
                attack.calcDamage();
                if (attack.bIsHit) attack.addPcPoisonAttack(attacker, target);
            }
            ActionBroadcastAttack(attack);
            OnHitTarget(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** Scarecrow reward and damage-display callbacks; exactly no HP commit. */
    public static void attackScarecrow(L1PcInstance attacker,
                                       L1ScarecrowInstance target) {
        // BeginAttack comes first, preserving the original weapon snapshot timing.
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            if (attacker.isInParty() || attacker.isDead()) {
                attacker.sendPackets("파티중에는 허수아비를 공격할 수 없습니다.");
                return;
            }
            if (attack.calcHit()) {
                target.onTrainingHitBeforeDamage(attacker);
                int damage = attack.calcDamage();
                target.onTrainingHitAfterDamage(attacker, damage);
            }
            ActionBroadcastAttack(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** AoE physical hit with per-cast leverage and single primary target animation. */
    public static void attackNpcPhysicalAoE(L1NpcInstance attacker, L1Character target,
                                            int leverage, int actId, int gfxId,
                                            boolean primaryTarget) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            if (attack.calcHit()) {
                if (leverage > 0) {
                    attack.setLeverage(leverage);
                }
                if (actId > 0) {
                    attack.setActId(actId);
                }
                // The same victim reaction boundary also applies to physical
                // AoE, without sending a normal attack animation per secondary.
                if (CCreatureTrigger.TriggerSkillByDamage(attack, attacker, target,
                        primaryTarget, 0L)) {
                    if (primaryTarget && gfxId > 0) {
                        SC_SkillSound.broadcast(attacker, attacker.getId(), gfxId);
                    }
                    return;
                }
                attack.calcDamage();
            }
            if (actId > 0) {
                attack.setActId(actId);
            }
            if (primaryTarget && gfxId > 0) {
                SC_SkillSound.broadcast(attacker, attacker.getId(), gfxId);
            }
            if (primaryTarget) ActionBroadcastAttack(attack);
            OnHitTarget(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** Resolve and broadcast a single shot in an NPC's ranged volley. */
    public static void attackNpcTripleArrowShot(L1NpcInstance attacker, L1Character target,
                                                int leverage, int actId, int arrowGfx) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            boolean handled = false;
            if (attack.calcHit()) {
                if (leverage > 0) {
                    attack.setLeverage(leverage);
                }
                handled = CCreatureTrigger.TriggerSkillByDamage(attack, attacker, target, false, 0L);
                if (!handled) {
                    attack.calcDamage();
                }
            }
            final int heading = attacker.targetDirection(attack._targetX, attack._targetY);
            attacker.setHeading(heading);
            SC_UseArrowSkill.broadcast(attacker, attacker.getId(), attacker.getX(), attacker.getY(),
                    heading, actId, attack.nTargetId, arrowGfx, attack._targetX, attack._targetY, attack.bIsHit);
            if (!handled) {
                OnHitTarget(attack);
            }
        } finally {
            attack.EndAttack();
        }
    }

    /** Safe-zone swing visual; no hit roll, damage or commit. */
    public static void playSafeZoneAttack(L1PcInstance attacker, L1PcInstance target) {
        final AttackTargetDataType attack = BeginAttack(attacker, target);
        try {
            ActionBroadcastAttack(attack);
        } finally {
            attack.EndAttack();
        }
    }

    /** PC attacking another PC, including magic/physical damage reactions. */
    public static void attackPcTarget(L1PcInstance attacker, L1PcInstance target) {
        DoAttack(attacker, target, true);
    }

    /** NPC attacking a character through the same hit-time pipeline. */
    public static void attackNpcTarget(L1NpcInstance attacker, L1Character target) {
        DoAttack(attacker, target, false);
    }

    /**
     * NC-style per-actor AttackTargetDataType execution context.
     * All four PC/NPC hit and final damage paths, special effects, counter
     * handling, animations and HP commits live inside CAttackAction now.
     * Combat fields are reset at attack boundaries; nested attacks do not share a live context.
     * Core hit and base damage rules are adapted from src22 L1Attack;
     * the surrounding V4 skill and transaction processing is retained.
     */
    public static final class AttackTargetDataType {

    private static final AtomicIntegerFieldUpdater<AttackTargetDataType> TARGET_DATA_IN_USE =
            AtomicIntegerFieldUpdater.newUpdater(AttackTargetDataType.class, "m_nInUse");
    private volatile int m_nInUse;

    private boolean TryBeginAttack(L1Character attacker, L1Character target) {
        if (!TARGET_DATA_IN_USE.compareAndSet(this, 0, 1)) return false;
        try {
            initialize(attacker, target);
            return true;
        } catch (RuntimeException | Error ex) {
            EndAttack();
            throw ex;
        }
    }

    private void EndAttack() {
        // Drop references to the last target, weapon and attacker before
        // releasing ownership. This is not a pool return.
        clear();
        m_nInUse = 0;
    }

	private L1PcInstance _pc = null;

	private L1Character _target = null;

	private L1PcInstance _targetPc = null;

	private L1NpcInstance _npc = null;

	private L1NpcInstance _targetNpc = null;

	private int nTargetId;

	private int _targetX;

	private int _targetY;

    private long pcWorldIdentity, targetWorldIdentity;
    private L1Map attackTerrain;
    private long attackOrigin, attackDestination;
    private int sightDoorVersion;
    private boolean sightChecked, sightClear;
    private boolean reactionGeometryInvalidated;

	private int _statusDamage = 0;


	private int _hitRate = 0;

	private int _calcType;

	private static final int PC_PC = 1;

	private static final int PC_NPC = 2;

	private static final int NPC_PC = 3;

	private static final int NPC_NPC = 4;

	public boolean bIsHit = false;

	public boolean bIsCritical = false;

	private long itemTriggerSounds;
	private int nDamage = 0;
	private int _effex = 0;

	private int _attckGrfxId = 0;

	private int _attckActId = 0;

	// 공격자가 플레이어의 경우의 무기 정보
	private L1ItemInstance weapon = null;

	// 전사 쌍수
    private boolean dualWield;

	private int _weaponId = 0;

	private int _weaponType = 0;

	private int _weaponType2 = 0;

	// private int _weaponType1 = 0;

	private int _weaponAddHit = 0;

	private int _weaponAddDmg = 0;
    private long weaponPvpBonus;
    private int weaponQuality;

	private int _weaponSmall = 0;

	private int _weaponLarge = 0;

	private int _weaponBless = 1;

	private int _weaponEnchant = 0;
    private int weaponEnchantDamage;
    private int weaponHpRecovery;


	private int _weaponMaterial = 0;

	private int _weaponDoubleDmgChance = 0;

	private int _weaponAttrLevel = 0; // 속성 레벨

	private int _attackType = 0;

	private L1ItemInstance _arrow = null;

	private L1ItemInstance _sting = null;

	private int _leverage = 10; // 1/10배로 표현한다.

	public void setLeverage(int i) {
		_leverage = i;
	}

	private int getLeverage() {
		return _leverage;
	}

	// Intrinsic damage contribution is read from the common creature owner.

	public void setActId(int actId) {
		_attckActId = actId;
	}

	public void setGfxId(int gfxId) {
		_attckGrfxId = gfxId;
	}

	public int getActId() {
		return _attckActId;
	}

	public int getGfxId() {
		return _attckGrfxId;
	}

    public AttackTargetDataType() {
    }

    public AttackTargetDataType(L1Character attacker, L1Character target) {
        initialize(attacker, target);
    }

    private void clear() {
        _pc = null;
        _npc = null;
        _target = null;
        _targetPc = null;
        _targetNpc = null;
        weapon = null;
        dualWield = false;
        _arrow = null;
        _sting = null;
        nTargetId = _targetX = _targetY = 0;
        pcWorldIdentity = targetWorldIdentity = 0L;
        attackTerrain = null;
        sightChecked = false;
        reactionGeometryInvalidated = false;
        _statusDamage = _hitRate = _calcType = 0;
        bIsHit = bIsCritical = false;
        itemTriggerSounds = 0L;
        _edoryuDouble = _doubleBreak = _burning = _cycloneProc = false;
        _crash = _fury = _burningSlashProc = false;
        nDamage = _effex = _attckGrfxId = _attckActId = 0;
        _weaponId = _weaponType = _weaponType2 = 0;
        _weaponAddHit = _weaponAddDmg = _weaponSmall = _weaponLarge = weaponQuality = 0;
        weaponPvpBonus = 0L;
        _weaponBless = 1;
        _weaponEnchant = weaponEnchantDamage = _weaponMaterial = 0;
        _weaponDoubleDmgChance = _weaponAttrLevel = _attackType = 0;
        _leverage = 10;
    }

    private void initialize(L1Character attacker, L1Character target) {
        clear();
		if (attacker instanceof L1PcInstance) {
			_pc = (L1PcInstance) attacker;
			if (target instanceof L1PcInstance) {
				_targetPc = (L1PcInstance) target;
				_calcType = PC_PC;
			} else if (target instanceof L1NpcInstance) {
				_targetNpc = (L1NpcInstance) target;
				_calcType = PC_NPC;
			}
			// 무기 정보의 취득
            final L1ItemInstance left = _pc.getWeapon();
            final L1ItemInstance right = _pc.getSecondWeapon();
            dualWield = L1AttackHelper.isSlayerDualAxe(_pc, left, right);
            weapon = left;
            if (dualWield) {
                final L1ItemInstance picked = _pc.getWeaponSwap();
                if (picked == right) weapon = right;
            }
			if (weapon != null) {
				_weaponId = weapon.getItem().getItemId();
				_weaponType = CTransformCombatData.weaponAction(_pc, weapon);
				_weaponType2 = weapon.getItem().getType();// 변경
                _weaponAddHit = weapon.getItem().getHitModifier();
                _weaponAddDmg = weapon.getItem().getDmgModifier() + EquipmentBlessing.weaponDamage(weapon);
                weaponQuality = weapon.get_bless_level2();


				_weaponSmall = weapon.getItem().getDmgSmall();
				_weaponLarge = weapon.getItem().getDmgLarge();
				_weaponBless = weapon.getItem().getBless();
                _weaponEnchant = _weaponType == 0 ? 0 : weapon.getEnchantLevel();
                weaponEnchantDamage = weapon.getItem().getWeaponEnchantDamage(_weaponEnchant);
				_weaponMaterial = weapon.getItem().getMaterial();
				if (_weaponType == 20) { // 아로의 취득
					_arrow = _pc.getInventory().getArrow();
					if (_arrow != null) {
						_weaponAddHit += _arrow.getItem().getHitModifier();
						_weaponBless = _arrow.getItem().getBless();
						_weaponMaterial = _arrow.getItem().getMaterial();
					}
				}
				if (_weaponType == 62) { // 스팅의 취득
					_sting = _pc.getInventory().getSting();
					if (_sting != null) {
						_weaponAddHit += _sting.getItem().getHitModifier();
						_weaponBless = _sting.getItem().getBless();
						_weaponMaterial = _sting.getItem().getMaterial();
					}
				}
				_weaponDoubleDmgChance = weapon.getItem().getDoubleDmgChance();
				_weaponAttrLevel = weapon.getAttrEnchantLevel();
			}
            _statusDamage = _pc.GetStatPAttack(_weaponType == 20 || _weaponType == 62);
		} else if (attacker instanceof L1NpcInstance) {
			_npc = (L1NpcInstance) attacker;
			if (target instanceof L1PcInstance) {
				_targetPc = (L1PcInstance) target;
				_calcType = NPC_PC;
			} else if (target instanceof L1NpcInstance) {
				_targetNpc = (L1NpcInstance) target;
				_calcType = NPC_NPC;
			}
		}
		_target = target;
		nTargetId = target.getId();
		if (_pc != null) {
            final CWorld world = CWorld.getInstance();
            pcWorldIdentity = world.smartIdOf(_pc);
            targetWorldIdentity = world.smartIdOf(target);
        } else {
            _targetX = target.getX();
            _targetY = target.getY();
        }
	}

	/* ■■■■■■■■■■■■■■■■ 명중 판정 ■■■■■■■■■■■■■■■■ */

    private boolean _edoryuDouble;
    private boolean _doubleBreak;
    private boolean _burning;
    private boolean _cycloneProc;
    private boolean _crash;
    private boolean _fury;
    private boolean _burningSlashProc;

    public boolean calcHit() {
        return calcHit(false);
    }

    private boolean calcHit(boolean normalWeaponAttack) {
        if (_target == null) return (bIsHit = false);

        switch (_calcType) {
        case PC_PC:
        case PC_NPC:
        	return (bIsHit = calcHitPcAttack(normalWeaponAttack));
        case NPC_PC:
        	return (bIsHit = calcHitNpcToPc());
        case NPC_NPC:
        	return (bIsHit = calcHitNpcToNpc());
        default:
        	return (bIsHit = false);
        }
    }

    /** PC가 공격하는 케이스 (PC->PC, PC->NPC) */
    private boolean calcHitPcAttack(boolean normalWeaponAttack) {
        if (_pc == null) return false;
        if (isUnarmedPcAttack()
                && !CTransform.canAttackWithoutWeapon(_pc.getCurrentSpriteId())) return false;
        
        // 1) 탄/무기 조건
        final int type1 = _weaponType;
        final int itemId = _weaponId;
        // A pending equipped-dagger receipt reserves the item preimage. Do not
        // launch another hit (or mutate its durability) until the gate retires.
        if (CEnchantedWeaponMagic.isDiceDagger(itemId) && _pc.isItemTransferBusy()) return false;

        if (type1 == 20) { // 활
            if (_arrow == null && L1AttackPacketHelper.arrowGfxByWeaponIdWhenNoArrow(itemId) < 0) return false;
        } else if (type1 == 62) { // 스팅
            if (_sting == null) return false;
        }

        // 특정 무기들 무조건 miss
        if (itemId == 247 || itemId == 248 || itemId == 249) return false;

        if (!capturePcAttackTiles() || !hasPcAttackSight() || !isPcAttackInRange(true)) return false;
        
        // 3) 타입별 실제 명중 계산
        if (_calcType == PC_PC) {
            if (isSameCombatTeamBlocked()) return false;
            if (L1AttackHelper.isSafeZoneAttackBlocked(_pc, _target)) return false;
            final boolean keylink = _weaponType2 == 17;
            final boolean barrier = L1AttackHelper.applyInvalidHitRule(_target);
            if (keylink) {
                if (barrier || GameUtils.isCounterMagic(_target)) return false;
            } else if (L1AttackHelper.shouldEvadeByMoebius(_target, L1AttackHelper.isRangedByType1(type1))) {
                return false;
            }
            if (normalWeaponAttack && weapon != null && weapon.isEquipped() && weapon.getItem().getType2() == 1
                    && _pc != _targetPc && !_pc.isGhost() && !_targetPc.isGhost()
                    && !barrier && CCreatureSkillMod.CanGetDamageHP(_target)) {
                // One snapshot supplies both signed values even if a reload runs during the hit roll.
                weaponPvpBonus = WeaponAddDamage.getInstance().getPvpStatsPacked(_weaponId);
            }
            return keylink || calcPcPcHit();
        }

        if (_calcType == PC_NPC && _targetNpc != null) {     	
            if (isSpecialNpcImmune()) {
                return false;
            }
        }
        if (_weaponType2 == 17) {
            return !L1AttackHelper.applyInvalidHitRule(_target)
                    && !GameUtils.isCounterMagic(_target);
        }
        // PC_NPC
        return calcPcNpcHit();
    }

    private boolean hasLivePcAttackParticipants() {
        final CWorld world = CWorld.getInstance();
        final CCreatureController controller = _pc.getCreatureController();
        return world.findObjectBySmartId(pcWorldIdentity) == _pc
                && world.findObjectBySmartId(targetWorldIdentity) == _target
                && (controller == null || controller.isCurrentMultiHitStrike(_pc, _target))
                && !_pc.isDead() && !_pc.get_teleport() && !_pc.isLogoutStarted()
                && !_target.isDead() && !_target.isInvisble()
                && (_targetPc == null || (!_targetPc.get_teleport() && !_targetPc.isLogoutStarted()))
                && (_targetNpc == null || (!_targetNpc.isDestroyed()
                        && _targetNpc.getHiddenStatus() == L1NpcInstance.HIDDEN_STATUS_NONE));
    }

    private boolean capturePcAttackTiles() {
        final L1Map terrain = _pc.getMap();
        if (terrain == null || (attackTerrain != null && attackTerrain != terrain)
                || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain
                || !hasLivePcAttackParticipants()) return false;
        final long origin = _pc.publishedTileOn(terrain);
        final long destination = _target.publishedTileOn(terrain);
        if (origin == CWorldObject.NO_PUBLISHED_TILE || destination == CWorldObject.NO_PUBLISHED_TILE
                || _pc.publishedTileOn(terrain) != origin) return false;
        if (attackTerrain != terrain || attackOrigin != origin || attackDestination != destination) {
            attackTerrain = terrain;
            attackOrigin = origin;
            attackDestination = destination;
            _targetX = CWorldObject.tileX(destination);
            _targetY = CWorldObject.tileY(destination);
            sightChecked = false;
        }
        return true;
    }

    private boolean hasPcAttackSight() {
        for (int attempt = 0; attempt < 2; attempt++) {
            final int doorVersion = attackTerrain.getDoorVersion();
            if (sightChecked && sightDoorVersion == doorVersion) return sightClear;

            final boolean clear = CGeoData.CanSee(attackTerrain, CWorldObject.tileX(attackOrigin),
                    CWorldObject.tileY(attackOrigin), _targetX, _targetY, _targetNpc instanceof CDoor);
            if (attackTerrain.getDoorVersion() != doorVersion) continue;
            sightClear = clear;
            sightDoorVersion = doorVersion;
            sightChecked = true;
            return clear;
        }
        sightChecked = false;
        return false;
    }

    private int pcAttackHeading() {
        return _pc.targetDirection(CWorldObject.tileX(attackOrigin),
                CWorldObject.tileY(attackOrigin), _targetX, _targetY);
    }

    private boolean validatePcReactionGeometry() {
        if (capturePcAttackTiles()) {
            final boolean endpointsChanged = !sightChecked;
            if (hasPcAttackSight() && (!endpointsChanged || isPcAttackInRange(false))) return true;
        }
        reactionGeometryInvalidated = true;
        bIsHit = false;
        return false;
    }

    private int GetAttackRange() {
        // 일반 활(4)과 한손 활(13)은 모션 20을 공유한다. 일반 활 장착 시
        // CheckAttackable과 같은 17칸을 최종 한도로 사용해 +1 중복을 막는다.
        if (_weaponType2 == 4 && _weaponType == 20) {
            final int equippedRange = _pc.getAttackRang();
            if (equippedRange == 17) return equippedRange;
        }
        if (_weaponType2 == 17) return Math.max(1, _pc.getAttackRang()) + 1;
        return L1AttackHelper.weaponRangeByType(_weaponType) + 1;
    }

    private boolean isPcAttackInRange(boolean notifyBurningShot) {
        final int fromX = CWorldObject.tileX(attackOrigin), fromY = CWorldObject.tileY(attackOrigin);
        if (Point.tileLineDistance(fromX, fromY, _targetX, _targetY) > GetAttackRange()
                || !Point.isInScreen(fromX, fromY, _targetX, _targetY)) return false;

        if (_pc.hasSkillEffect(L1SkillId.버닝샷)
                && (Math.abs(fromX - _targetX) > Config.버닝샷칸
                || Math.abs(fromY - _targetY) > Config.버닝샷칸)) {
            if (notifyBurningShot)
                SC_SystemMessage.send(_pc, "\\f3버닝샷: 사정거리 밖이여서 공격할 수 없습니다.");
            return false;
        }
        return true;
    }

	/** 엔피시 -> 플레이어 명중 판정 **/
    private boolean calcHitNpcToPc() {
        if (_npc == null || _targetPc == null) return false;
        // 앱솔
		if (L1AttackHelper.applyInvalidHitRule(_target)) return false;
		// 펫, 서먼, 세이프티존 처리 
	    if (L1AttackHelper.blockPetSummonCompanionHitInSafeZone(_npc, _targetPc)) {
	        return false;
	    }
	    // 뫼비우스 처리
		final boolean rangedNpc = L1AttackHelper.isRangedNpc(_npc.getAttackRange());
		if (L1AttackHelper.shouldEvadeByMoebius(_target, rangedNpc)) {
		    return false; 
		}
        
        return (_npc instanceof L1CompanionInstance || _npc instanceof DogFightInstance)
                ? do_calc_hit_companion(_npc)
                : calcNpcPcHit();
    }

	/** 엔피시 -> 엔피시 명중 판정 **/
    private boolean calcHitNpcToNpc() {
        if (_npc == null || _targetNpc == null) return false;
    
        if (!L1AttackHelper.isAttackableNpcTarget(_targetNpc)) return false;
        
        return (_npc instanceof L1CompanionInstance || _npc instanceof DogFightInstance)
                ? do_calc_hit_companion(_npc)
                : calcNpcNpcHit();
    }
    
    /** 플레이어 -> 플레이어 명중 판정 **/
    private boolean calcPcPcHit() {
        if (_pc == null || _targetPc == null || _target == null) return false;

        final int wType = _weaponType;
        
        // ===== 앱솔블레이드로 앱솔 배리어 파괴 =====
        L1AttackHelper.tryBreakAbsoluteBarrier(_pc, wType, _targetPc);

        // ===== 원/근 구분 =====
        final boolean isRanged = (wType == 20 || wType == 62);

        // ===== H(_hitRate) 계산 =====
        final int wpnHit = Math.clamp((long) _weaponAddHit + (int) (weaponPvpBonus >> 32),
                Integer.MIN_VALUE, Integer.MAX_VALUE);
        final int wpnEnchant = _weaponEnchant;
        
        final int loss = weapon != null ? weapon.get_durability() : 0;

        _hitRate = L1AttackHelper.CalcPcPHit(_pc, isRanged, wpnHit, wpnEnchant, loss);
        
        // ===== AC / DG / ER  =====
        final int acDef = HitEvasionModel.defenseAc(_targetPc.getAc());
        final int dg = _targetPc.getDg();
        final int er = _targetPc.getTotalER();

        // ===== 회피 보정(마안 3종): 10% 발동 시 hitChance -0.10 =====
        final double evadeBonus = L1AttackHelper.rollMaanEvadeBonus(_targetPc);

        // ===== 최종 명중률 =====
        final double hitChance = HitEvasionModel.calcHitChance(
                _hitRate,
                acDef,
                dg,
                er,
                isRanged,
                evadeBonus
        );

        // ===== 판정 =====
        return HitEvasionModel.rollHit(hitChance);
    }

	/** 플레이어 -> 엔피시 명중 판정 **/
	private boolean calcPcNpcHit() {
		if (_pc == null || _targetNpc == null || _target == null) return false;

		final int wType = _weaponType;
		final boolean isRanged = (wType == 20 || wType == 62);

		// ===== H(_hitRate) 계산 =====
		final int wpnHit = _weaponAddHit;
		final int wpnEnchant = _weaponEnchant;
			
		 final int loss = weapon != null ? weapon.get_durability() : 0;

		_hitRate = L1AttackHelper.CalcPcPHit(_pc, isRanged, wpnHit, wpnEnchant, loss);
		
		// ===== AC =====
        final int acDef = HitEvasionModel.defenseAc(_targetNpc.getAc());
	    
		// ===== 최종 명중률 =====
		final double hitChance = HitEvasionModel.calcHitChance(
				_hitRate,
				acDef,
				0,
				0,
				isRanged,
				0.0
				);
					
		// ===== 판정 =====
		return HitEvasionModel.rollHit(hitChance);
	}

	/** 엔피시 -> 플레이어 명중 판정 **/
	private boolean calcNpcPcHit() {
		if (_npc == null || _targetPc == null || _target == null) return false;

		final boolean isRanged = _npc.getAttackRange() > 5;
		
		// ===== H(_hitRate) 계산 =====
		_hitRate = L1AttackHelper.calcNpcHitH(_npc, isRanged);
		
		  // ===== AC / DG / ER  =====
        final int acDef = HitEvasionModel.defenseAc(_targetPc.getAc());
        final int dg = _targetPc.getDg();
        final int er = _targetPc.getTotalER();

        // ===== 회피 보정(마안 3종): 10% 발동 시 hitChance -0.10 =====
        final double evadeBonus = L1AttackHelper.rollMaanEvadeBonus(_targetPc);

        // ===== 최종 명중률 =====
        final double hitChance = HitEvasionModel.calcHitChance(
                _hitRate,
                acDef,
                dg,
                er,
                isRanged,
                evadeBonus
        );
        // ===== 판정 =====
        return HitEvasionModel.rollHit(hitChance);
	}

	/** 엔피시 -> 엔피시 명중 판정 **/
	private boolean calcNpcNpcHit() {
		if (_npc == null || _targetNpc == null || _target == null) return false;

		final boolean isRanged = _npc.getAttackRange() > 5;
		
		// ===== H(_hitRate) 계산 =====
		_hitRate = L1AttackHelper.calcNpcHitH(_npc, isRanged);
		
		  // ===== AC  =====
        final int acDef = HitEvasionModel.defenseAc(_targetNpc.getAc());

        // ===== 최종 명중률 =====
        final double hitChance = HitEvasionModel.calcHitChance(
                _hitRate, acDef, 0,  0, isRanged, 0.0);
        // ===== 판정 =====
        return HitEvasionModel.rollHit(hitChance);
	}

	
	public int calcDamage() {
		calculateDamage(false);
		return nDamage;
	}

    /** True when a confirmed physical hit computes zero damage without a calculation failure. */
    private boolean calculateDamage(boolean triggerItems) {
        itemTriggerSounds = 0L;
        weaponHpRecovery = 0;
        if (isUnarmedPcAttack()
                && !CTransform.canAttackWithoutWeapon(_pc.getCurrentSpriteId())) {
            bIsHit = false;
            nDamage = 0;
            return false;
        }
		final int calcType = _calcType;
		int dmg = 0;
		try {
			switch (calcType) {
			case PC_PC:
				dmg = calcPcPcDamage(triggerItems);
				break;
			case PC_NPC:
				dmg = calcPcNpcDamage(triggerItems);
				break;
			case NPC_PC:
				dmg = (_npc instanceof L1CompanionInstance || _npc instanceof DogFightInstance) ? do_calc_damage_companion(_npc) : calcNpcPcDamage();
				break;
			case NPC_NPC:
				dmg = (_npc instanceof L1CompanionInstance || _npc instanceof DogFightInstance) ? do_calc_damage_companion(_npc) : calcNpcNpcDamage();
				break;
			default:
				dmg = 0;
				break;
			}
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Attack damage calculation failed: type=" + calcType
                    + " target=" + nTargetId, e);
            // Never commit the last hit or send a success proc for a failed calculation.
            bIsHit = false;
            bIsCritical = false;
            itemTriggerSounds = 0L;
            _edoryuDouble = _doubleBreak = _burning = _cycloneProc = false;
            _crash = _fury = _burningSlashProc = false;
            nDamage = 0;
            return false;
        }
		if (dmg < 0) dmg = 0;

		nDamage = dmg;
        return dmg == 0 && _pc != null && weapon != null && _weaponType2 != 17;
	}

	/** 플레이어 -> 플레이어 대미지 판정 **/
	public int calcPcPcDamage() {
        return calcPcPcDamage(false);
    }

    private int calcPcPcDamage(boolean triggerItems) {
		if (_pc == null || _targetPc == null) return 0;
        if (isUnarmedPcAttack()) return rollUnarmedDamage();

        // The keylink's attack damage is magic, not the normal weapon table.
        // Apply the magic PvP reduction once; do not add physical PvP bonuses.
        if (_weaponType2 == 17) {
            int magicDamage = calcKeylinkDamage(_targetPc, true);
            magicDamage = L1AttackHelper.applyTargetPcDamageMultipliers(
                    _pc, _targetPc, true, magicDamage);
            magicDamage = DamageReductionHelper.applyAllDamageReductions(
                    _targetPc, _pc, false, true, magicDamage);
            if (magicDamage <= 0) bIsHit = false;
            return Math.max(0, magicDamage);
        }

        final int baseDamage = calcPcDamageByTable(_targetPc, true, triggerItems);
        // Apply the signed hidden adjustment once, outside the weapon's dice and critical procs.
        int dmg = Math.clamp((long) baseDamage + _pc.GetPvpDamage() + (int) weaponPvpBonus,
                Integer.MIN_VALUE, Integer.MAX_VALUE);

        // All attack additions have been assembled. Armor Break owns one
        // integer floor here, before fixed target DR and deferred Burning.
        dmg = L1AttackHelper.applyArmorBreak(_pc, _targetPc,
                L1AttackHelper.isRangedByType1(_weaponType), dmg);

	    // PVP defense reduction
	    final int pvpDef = _targetPc.GetPvpDamageReduction();
	    if (pvpDef != 0) dmg = Math.clamp((long) dmg - pvpDef, Integer.MIN_VALUE, Integer.MAX_VALUE);
	    
	    // 공통 DR (확률/고정/퍼센트)
	    dmg = DamageReductionHelper.applyPcPhysicalDamageReductions(_targetPc, _pc,
	            _weaponId, _weaponEnchant, L1AttackHelper.isRangedByType1(_weaponType), dmg, _burning, _fury);
	    if (dmg <= 0) { bIsHit = false; return 0; }
	    return dmg;
	}


	/** 플레이어 -> 엔피시 대미지 판정 **/
	private int calcPcNpcDamage(boolean triggerItems) {
		if (_pc == null || _targetNpc == null) return 0;
        if (isUnarmedPcAttack()) return rollUnarmedDamage();
		
        // Keylink bypasses the STR/DEX physical damage table and its procs.
        int dmg = _weaponType2 == 17
                ? calcKeylinkDamage(_targetNpc, false)
                : calcPcDamageByTable(_targetNpc, false, triggerItems);
		
		// 몬스터 데미지 감소
		dmg -= calcNpcDamageReduction();
        if (_weaponType2 != 17) {
            if (dmg > 0 && _targetNpc instanceof L1MonsterInstance)
                dmg -= rollMonsterArmorReduction(_targetNpc.getAc());
            dmg = L1DamageCalcHelper.applyFinalPhysicalMultipliers(dmg, _burning, _fury);
        }
		

	    if (dmg <= 0) {
	        bIsHit = false;
	    }
		return dmg;
	}

    private boolean isUnarmedPcAttack() {
        return _pc != null && weapon == null;
    }

    private int rollUnarmedDamage() {
        // Hit probability is still owned by calcHit. Confirmed bare-hand hits
        // do not enter weapon/stat/DR/proc arithmetic.
        bIsCritical = _edoryuDouble = _doubleBreak = _burning = false;
        _cycloneProc = _crash = _fury = _burningSlashProc = false;
        return GameRandom.nextInt(1, 3);
    }

	/** 엔피시 -> 플레이어 대미지 판정 **/
	private int calcNpcPcDamage() {
		if (_npc == null || _targetPc == null) return 0;
			
		final boolean rangedNpc = L1AttackHelper.isRangedNpc(_npc.getAttackRange());
		int dmg = rollNpcBaseDamage(rangedNpc);
		
		 // 용 갑옷 처리 
	    
	    
	    
		
		// 타겟 PC 배율 후처리
		dmg = L1AttackHelper.applyTargetPcDamageMultipliers(_npc, _targetPc, rangedNpc, dmg);
		
		// DR (원거리/근거리 반영)
		dmg = DamageReductionHelper.applyAllDamageReductions(_targetPc, _npc, rangedNpc, false, dmg);
		
		addNpcPoisonAttack(_npc, _targetPc);
		
		if (dmg <= 0) { 
			bIsHit = false; 
		}
		return dmg;
	}

	/** 엔피시 -> 엔피시 대미지 판정 **/
	private int calcNpcNpcDamage() {
		if (_targetNpc == null || _npc == null) return 0;
		
		final boolean rangedNpc = L1AttackHelper.isRangedNpc(_npc.getAttackRange());
		int dmg = rollNpcBaseDamage(rangedNpc);
		dmg -= calcNpcDamageReduction();
		
		addNpcPoisonAttack(_npc, _targetNpc);
		
		if (dmg <= 0) { 
			bIsHit = false; 
		}
		return dmg;
	}

	/** Shared NPC physical base roll for PC and NPC targets. */
	private int rollNpcBaseDamage(boolean rangedNpc) {
		int status = _npc.GetStatPAttack(rangedNpc);

		int dmg = status + GameRandom.nextInt(Math.max(1, _npc.getLevel() / 2)) + 1;
		dmg += _npc.getDmgup();

		if (isUndeadDamage()) {
			dmg = (int) Math.floor(dmg * 1.1);
		}
		dmg = (int) (dmg * getLeverage() / 10.0);

		if (_npc.isWeaponBreaked()) {
			dmg >>= 1;
		}
		return dmg;
	}

	/** NPC의 대미지 감소에 대한 경감 **/
	private int calcNpcDamageReduction() {
		return _targetNpc.getNpcTemplate().get_damagereduction();
	}

    private static int rollMonsterArmorReduction(int ac) {
        // Effective AC is already clamped to the character AC range.
        final int bound = Math.max(0, 10 - ac) / 7;
        if (bound <= 1) return bound;
        return Math.max(1, bound / 8) + GameRandom.nextInt(bound);
    }

	/** 무기의 재질과 축복에 의한 추가 대미지 산출 **/
	private int calcUndeadMaterialBonus() {	
		if (_targetNpc == null) return 0;
		final int undeadType = _targetNpc.getNpcTemplate().get_undead();
		return L1UndeadBonusHelper.calcBonus(_pc, _weaponMaterial, _weaponBless, undeadType);
	}
	
	/** 무기 속성 인챈트(속성추타) 추가대미지 산출 (PC-PC / PC-NPC 공용) **/
	private int calcWeaponAttrBonus() {
	    final int attrLevel = _weaponAttrLevel;
	    if (attrLevel <= 0) return 0;

	    final int arrowItemId = (_arrow != null) ? _arrow.getItemId() : 0;
	    final double v = L1WeaponAttrEnchantHelper.calcAttrEnchantDamage(
	            attrLevel,
	            arrowItemId,
	            _targetPc,
	            _targetNpc
	    );
	    return (v > 0) ? (int) v : 0;
	}
	
	/** NPC 언데드의 야간 공격력의 변화 **/
	private boolean isUndeadDamage() {
		 return L1AttackHelper.isUndeadDamage(_npc);
	}
	
    /** PC->NPC 타격 시 무기 손상 처리 */
	private void damageNpcWeaponDurability() {
		L1WeaponDurabilityHelper.tryDamageWeaponDurability(
			        _calcType,
			        _pc,
			        _targetNpc,
			        _weaponType,
			        _weaponBless, 
			        weapon          
			    );
	}

	 /** NPC의 독공격 부가 */
	private void addNpcPoisonAttack(L1Character attacker, L1Character target) {
		 NpcStatusAttackHelper.tryApplyNpcStatusAttack(_npc, attacker, target);
	}

    /**
     * 키링크 전용 마법 데미지 계산.
     */
    private int calcKeylinkDamage(final L1Character target, final boolean pvp) {
        if (weapon == null || target == null) return 0;

        // Multi-dice distribution is inferred from the weapon's displayed
        // damage only. No hard-coded keylink IDs or per-weapon overrides.
        final int displayedDamage = TargetSizeHelper.isSmall(pvp, target)
                ? _weaponSmall : _weaponLarge;
        if (displayedDamage <= 0) return 0;
        final int dice = keylinkDice(displayedDamage, GameRandom.current());

        // SP already includes MagicLevel + MagicBonus: subtract both once.
        final int bonusSp = _pc.GetStatSp() - _pc.GetStatBaseSp();
        final int intSp = _pc.GetTotalStatInt() + bonusSp;
        final double a = Math.max(0.0,
                Math.floor((1.0 + (3.0 / 32.0) * (intSp - 12)) * 100.0) / 100.0);
        int scaled = (int) Math.floor(dice * a);

        // Keylink and spells share the chance, not the damage multiplier.
        final int critChance = CSkillEffect_i_m_attack.characterMagicCriticalChance(_pc);
        bIsCritical = critChance > 0 && GameRandom.nextInt(100) < critChance;
        if (bIsCritical) scaled = (int) Math.floor(scaled * 1.25);

        // 강화 및 추가 마법 데미지를 합산한 후 MR을 적용한다.
        // 직업/레벨 보너스는 중복 합산하지 않는다.
        final long magicBonus = (long) _pc.getBaseMagicDmg() + weapon.getItem().getMagicDmgModifier()
                + _weaponAddDmg + (pvp ? (int) weaponPvpBonus : 0);
        final int beforeMr = EquipmentBlessing.applyWeaponQuality(
                Math.clamp((long) scaled + weaponEnchantDamage + magicBonus, 0, Integer.MAX_VALUE), weaponQuality);
        final int mh = _pc.getTotalMagicHitup();
        final int mrMinusMh = target.GetMDefendBySkill() - mh;
        final int defenderType = target instanceof L1PcInstance defender
                ? defender.getType() : KeylinkBalanceConfig.NPC_TYPE;
        final double b = keylinkMrMultiplier(mrMinusMh, defenderType,
                target.GetTotalStatWis());

        final int damage = (int) Math.floor(beforeMr * b);
        // Avatar is a fixed normal-attack bonus, after MR, not part of the critical roll.
        // Keylinks bypass the physical attack bonuses, so either avatar adds +10 here once.
        final int avatarBonus = _pc.hasSkillEffect(L1SkillId.IllUSION_AVATAR)
                || _pc.hasSkillEffect(L1SkillId.CUBE_AVATAR) ? 10 : 0;
        // The element enchant is applied after MR and filtered by element resist.
        return Math.clamp((long) damage + calcWeaponAttrBonus() + avatarBonus, 0, Integer.MAX_VALUE);
    }

    /**
     * Item-ID-independent keylink dice approximation from weapon display damage.
     *
     * These common damage bands reproduce measured multi-dice distributions,
     * without per-item branches or allocations on the attack path. An attack
     * value alone cannot identify every historical keylink's internal dice.
     */
    private static int keylinkDice(final int displayedDamage, final Random rng) {
        if (displayedDamage <= 0) return 0;
        if (displayedDamage < 10) return rng.nextInt(1, displayedDamage + 1);
        if (displayedDamage <= 26) {
            // Display 24 -> 2d5+14; 26 -> 2d5+16.
            return (displayedDamage - 10) + rng.nextInt(1, 6) + rng.nextInt(1, 6);
        }
        if (displayedDamage <= 28) {
            // Display 28 -> 2d5+14, matching recorded damage values when
            // the hidden class level bonus is applied once. The original
            // researcher also considered +15; this choice is an approximation.
            return 14 + rng.nextInt(1, 6) + rng.nextInt(1, 6);
        }
        if (displayedDamage <= 31) {
            // Display 30 -> 2d5+17.
            return (displayedDamage / 2 + 2) + rng.nextInt(1, 6) + rng.nextInt(1, 6);
        }
        if (displayedDamage <= 34) {
            // Display 32 -> 2d8+14.
            return (displayedDamage / 2 - 2) + rng.nextInt(1, 9) + rng.nextInt(1, 9);
        }
        if (displayedDamage <= 35) {
            // Display 35 -> 3d6+14.
            return ((displayedDamage + 1) / 2 - 4)
                    + rng.nextInt(1, 7) + rng.nextInt(1, 7) + rng.nextInt(1, 7);
        }
        if (displayedDamage <= 37) {
            // Display 36 -> 4d5+13; wider curve with the same mean.
            return (displayedDamage / 2 - 5)
                    + rng.nextInt(1, 6) + rng.nextInt(1, 6)
                    + rng.nextInt(1, 6) + rng.nextInt(1, 6);
        }
        // Display 38 -> 3d7+14.
        return (displayedDamage / 2 - 5)
                + rng.nextInt(1, 8) + rng.nextInt(1, 8) + rng.nextInt(1, 8);
    }

    private static double keylinkMrMultiplier(final int mrMinusMh,
                                               final int defenderType, final int defenderWis) {
        if (defenderType >= 0 && defenderType <= KeylinkBalanceConfig.NPC_TYPE) {
            // PC/NPC 공통: 낮은 MR 구간과 연결하고 배율을 0~1로 제한한다.
            final double c = KeylinkBalanceConfig.classFactor(defenderType)
                    - 0.02 * (Math.max(0, defenderWis) / 2);
            final int x = Math.max(0, mrMinusMh);
            // MR-MH가 2 이하이면 데미지를 감소시키지 않는다.
            if (x <= 2) return 1.0;
            if (x < 10) {
                // MR-MH 3~9 구간을 보간한다.
                final double b10 = Math.max(0.0,
                        Math.min(1.0, Math.floor(c * Math.pow(10.0, -0.3) * 100.0) / 100.0));
                return Math.max(0.0,
                        Math.floor((1.0 - (1.0 - b10) * ((x - 2) / 8.0)) * 100.0) / 100.0);
            }
            final double multiplier = Math.floor(c * Math.pow(x, -0.3) * 100.0) / 100.0;
            return Math.max(0.0, Math.min(1.0, multiplier));
        }
        // 알 수 없는 방어자 타입에만 기존 MR 감소율을 적용한다.
        final int effectiveMr = Math.max(0, mrMinusMh);
        if (effectiveMr <= 100) return 1.0 - 0.01 * (effectiveMr / 2);
        return Math.max(0.0, 0.6 - 0.01 * (effectiveMr / 10));
    }

    private int calcPcDamageByTable(L1Character target, boolean pvp, boolean triggerItems) {
        if (_pc == null || target == null) return 0;
        
        // -------------------------
        // 0) 무기 타입/대상 크기
        // -------------------------
        final int type1 = _weaponType;           // _weaponType
        final int type2 = _weaponType2;
        final boolean ranged = (type1 == 20 || type1 == 62);

        final boolean targetIsSmall = TargetSizeHelper.isSmall(pvp, target); // PC면 무조건 small 취급
        // -------------------------
        // 1) A~J 구성 본서버 기준
        // -------------------------
        // A: 기본 공격력 random min/max
        int A_min = 0;
        int A_max = 0;

        final int base = targetIsSmall ? _weaponSmall : _weaponLarge;
        A_min = (base > 0 ? 1 : 0);
        A_max = (base > 0 ? base : 0);
        
    	final int itemId = _weaponId;
        // B: 무기 고유 추가 타격
        final int B = _weaponAddDmg + CChaoticWeaponDamage.bonus(itemId, _pc.getLawful(), pvp);
        // C: 인챈트 수
        final int C = weaponEnchantDamage;
        // E: 장비·버프 등 캐릭터의 추가 타격
        int E = _pc.GetPAttackBonus(ranged);
        
        // 화살데미지 처리
        if (type1 == 20 && _arrow != null && _arrow.getItem() != null) {
        	E += _arrow.getItem().getDmgModifier();
        } else if (type1 == 62 && _sting != null && _sting.getItem() != null) {
        	E += _sting.getItem().getDmgModifier();
        }
        // 무형화살 데미지
        if (type1 == 20 && _arrow == null && L1AttackPacketHelper.arrowGfxByWeaponIdWhenNoArrow(itemId) >= 0) {
            E += 2;
        }   
        // F: STR/DEX 보너스
        final int F = _statusDamage;
        // G: 클래스/레벨 보너스 
        final int G = ranged ? _pc.getBaseBowDmgByLevelClass() : _pc.getBaseMeleeDmgByLevelClass();
        // H: 언데드 보너스 (재질 은/미스릴/오리하루콘 주야간 1~20)
        final int H = calcUndeadMaterialBonus(); 
        // 무기 속성 파트
        final int weaponAttr = calcWeaponAttrBonus();             	
        // -------------------------
        // 2) 확률/발동 (더블브레이크/이도더블/버닝)
        // -------------------------		
	    final int loss = (weapon != null) ? weapon.get_durability() : 0;
		
        final boolean hasSkill = ranged
                ? _pc.hasSkillEffect(L1SkillId.CYCLONE)
                : _pc.hasSkillEffect(L1SkillId.QUAKE)
                    || _pc.hasSkillEffect(L1SkillId.ELEMENTAL_FIRE)
                    || _pc.hasSkillEffect(L1SkillId.BURNING_SPIRIT)
                    || _pc.hasSkillEffect(L1SkillId.BLOW_ATTACK);
        
        final int flags = L1SkillProcHelper.rollAllFlags(
                _pc, ranged, type1, itemId, _weaponDoubleDmgChance, hasSkill
        );
        
        _doubleBreak = L1SkillProcHelper.hasDoubleBreak(flags);
        _burning     = L1SkillProcHelper.hasBurning(flags);      
        _cycloneProc = L1SkillProcHelper.hasCycloneProc(flags);
  
        final boolean showCriticalEffect = L1SkillProcHelper.hasNormalCrit(flags);


        // 최종 크리 트리거
        final boolean critProc = showCriticalEffect;
        bIsCritical = critProc;

        final L1SkillProcHelper.WeaponProcMode mode = L1SkillProcHelper.getMode(flags);
        
        L1DamageCalcHelper.WeaponCritMode critMode = L1SkillProcHelper.toCritMode(mode);
        
        _edoryuDouble = (critMode == L1DamageCalcHelper.WeaponCritMode.DUAL_DOUBLE);

        final boolean soulFlameMax = L1SkillProcHelper.isSoulOfFlameMax(_pc, ranged);
        final int armorCritical = triggerItems && !critProc && !soulFlameMax
                ? CItemTriggerSkills.criticalSound(_pc, ranged ? Kind.RANGED_CRITICAL : Kind.MELEE_CRITICAL)
                : 0;
        final boolean forceMaxRandom = critProc || soulFlameMax || armorCritical != 0;

        final int weaponRoll = L1DamageCalcHelper.rollWeaponDamage(A_min, A_max, critMode, forceMaxRandom);
        if (triggerItems && weapon != null) {
            final var definition = weapon.getItem().getEnchantMagic();
            if (definition != null && definition.kind() == CWeaponEnchantMagic.Kind.HP_DRAIN) {
                // Use the actual weapon enchant damage (including per-level bonuses), not the raw enchant level.
                final long weaponPart = (long) weaponRoll + Math.max(0, weaponEnchantDamage)
                        + Math.max(0, weapon.getItem().getDmgModifier()) + Math.max(0, weaponAttr);
                weaponHpRecovery = (int) Math.min(Integer.MAX_VALUE, 1L + weaponPart / definition.drainDivisor());
            }
        }
        int dmg = L1DamageCalcHelper.calcDamageFromWeaponRoll(weaponRoll, B, C, E, F, G, H,
                loss, weaponAttr, critMode, _doubleBreak, false, weapon != null);
        dmg = EquipmentBlessing.applyWeaponQuality(dmg, weaponQuality);

        // 일루션 아바타, 큐브아바타 데미지 +10처리
        dmg = L1AttackHelper.applyAvatarPhysicalAtkPlus10(_pc, ranged, dmg);

        // 타겟 PC 배율 후처리
        dmg = L1AttackHelper.applyTargetPcStatusMultipliers(_targetPc, dmg);
        
        _crash = _fury = false;
        final int cfFlags = L1SkillProcHelper.rollCrashFuryFlags(_pc, ranged);

        if (L1SkillProcHelper.hasCrash(cfFlags)) {
        	final int crashDmg = L1SkillProcHelper.crashDamageByLevel(_pc.getLevel());
        	dmg += crashDmg;             
        	_crash = true;
        	if (L1SkillProcHelper.hasFury(cfFlags)) {
                // Fury doubles the whole physical result after fixed DR,
                // rather than adding another two Crash bonuses here.
        		_fury = true;
        	}
        }

        _burningSlashProc = false;      
        // 버닝슬래시 (근접 +7, 소모)
        final int bsAdd = L1AttackHelper.consumeBurningSlashAddDamage(_pc, ranged);
        if (bsAdd != 0) {
        	dmg += bsAdd;
        	_burningSlashProc = true;
        }
 	    // 마안 처리
        dmg += L1AttackHelper.rollMaanPhysicalBonusDamage(_pc, ranged, L1SkillId.VALA_MAAN, L1SkillId.LIFE_MAAN);
            
        // 체인소드(약점노출) 
        dmg += WeakExposeHelper.applyPowExposeOnHit(_pc, target, weapon, type2, dmg);

        if (triggerItems) {
            final long accessory = CItemTriggerSkills.bonusPhysicalHit(_pc);
            dmg += (int) accessory;
            itemTriggerSounds = CItemTriggerSkills.packAttackSounds(armorCritical, (int) (accessory >>> 32));
        }
        return dmg;
    }
    
    
	private boolean do_calc_hit_companion(L1Character attacker) {
		int hit = CompanionAttackHandler.do_calculate_hit(this, attacker, _target);
		hit += DogFightAttackHandler.do_calculate_hit(this, attacker, _target);
		if (attacker instanceof DogFightInstance && _target instanceof DogFightInstance) {
			if (((DogFightInstance) attacker).getTotalPrice() > ((DogFightInstance) _target).getTotalPrice()) {
				hit -= DogFightSettings.FAKE_HIT;
			}
		}
		boolean isHit = GameRandom.isWinning(100, hit);
		set_hit_rate(hit);
		set_hit(isHit);
		CompanionAttackHandler.on_hit_notify(this, attacker, _target, isHit);
		DogFightAttackHandler.on_hit_notify(this, attacker, _target, isHit);
		return isHit;
	}
	private int do_calc_damage_companion(L1Character attacker) {
		int damage = CompanionAttackHandler.do_calculate_damage(this, attacker, _target);
		damage += DogFightAttackHandler.do_calculate_damage(this, attacker, _target);
		if (attacker instanceof DogFightInstance && _target instanceof DogFightInstance) {
			if (((DogFightInstance) attacker).getTotalPrice() > ((DogFightInstance) _target).getTotalPrice()) {
				damage -= DogFightSettings.FAKE_DAMAGE;
			}
		}
		if (damage <= 0)
			bIsHit = false;
		return damage;
	}
	public void addPcPoisonAttack(L1Character attacker, L1Character target) {
        if (_weaponId != 0 && _pc.hasSkillEffect(L1SkillId.ENCHANT_VENOM)
                && GameRandom.isWinning(100, 10)) {
            DamagePoison.doInfection(attacker, target, 3000, 30, false, 30000);
        }
	}

    public boolean calculateReactionDamage(boolean inferno) {
        // Mortal Body and Inferno also commit the original hit after their retaliation.
        final boolean reducedPhysicalHit = calculateDamage(true);
        if (inferno) nDamage = Math.max(0, nDamage / 2);
        return reducedPhysicalHit;
    }



    private boolean isSameCombatTeamBlocked() {
        return _pc != null && _targetPc != null && _targetPc.isCombatTeammate(_pc);
    }

    private boolean isSpecialNpcImmune() {
        return CAttackAction.isSpecialNpcImmune(_pc, _targetNpc);
    }




	public void action() {
		try {
			if (_calcType == PC_PC || _calcType == PC_NPC) {
				actionPc();
			} else if (_calcType == NPC_PC || _calcType == NPC_NPC) {
				actionNpc();
			}
        } catch (Exception e) {
            // Packet/animation failure must not silently disappear; damage commit
            // is still executed by the caller, preserving the combat ordering.
            LOG.log(Level.WARNING, "Attack animation failed: type=" + _calcType
                    + " target=" + nTargetId, e);
        }
    }

    // ●●●● 플레이어의 공격 모션 송신 ●●●●
    private void actionPc() {
        // A rejected bow-only morph must not emit even a missed fist swing.
        if ((isUnarmedPcAttack()
                && !CTransform.canAttackWithoutWeapon(_pc.getCurrentSpriteId()))
                || !capturePcAttackTiles()) {
            bIsHit = false;
            return;
        }
        final int spriteId = _pc.getCurrentSpriteId();
        final int heading = pcAttackHeading();
        _pc.setHeading(heading);

        final boolean bow = _weaponType == 20;
        final boolean changedTiles = !sightChecked;
        final boolean visible = !(bow || bIsHit) || hasPcAttackSight();
        if (bIsHit && (!visible || (changedTiles && !isPcAttackInRange(false)))) bIsHit = false;

        if (bow) {
            if (!visible) {
                SC_UseArrowSkill.sendAndBroadcast(_pc, nTargetId, ActionCodes.ACTION_BowAttack,
                        _targetX, _targetY, false);
                return;
            }
            int gfx;
            if (_arrow != null) {
                if (!_pc.isNoPlayerCK()) _pc.getInventory().DeleteItemAmount(_arrow, 1);
                gfx = CAttackAction.getArrowGfxId(spriteId);
            } else {
                gfx = L1AttackPacketHelper.arrowGfxByWeaponIdWhenNoArrow(_weaponId);
                if (gfx < 0) {
                    SC_UseArrowSkill.sendAndBroadcast(_pc, nTargetId, ActionCodes.ACTION_BowAttack,
                            _targetX, _targetY, false);
                    return;
                }
            }
            if (_cycloneProc) sendProcSound(17557);
            if (bIsHit && bIsCritical) {
                SC_AttackCritical.send(_pc.getNetConnection(), _pc, nTargetId,
                        _targetX, _targetY, _weaponType, false);
                SC_AttackCritical.broadcast(_pc, nTargetId, _targetX, _targetY, _weaponType, false);
                return;
            }
            SC_UseArrowSkill.sendAndBroadcast(_pc, nTargetId, gfx, _targetX, _targetY, false);
            return;
        }

        if (_weaponType == 62 && _sting != null) {
            if (!_pc.isNoPlayerCK()) _pc.getInventory().DeleteItemAmount(_sting, 1);
            if (_cycloneProc) sendProcSound(17557);
            if (bIsHit && bIsCritical) {
                SC_AttackCritical.send(_pc.getNetConnection(), _pc, nTargetId,
                        _targetX, _targetY, _weaponType, false);
                SC_AttackCritical.broadcast(_pc, nTargetId, _targetX, _targetY, _weaponType, false);
                return;
            }
            SC_UseArrowSkill.sendAndBroadcast(_pc, nTargetId,
                    L1AttackPacketHelper.stingGfxBySprite(spriteId), _targetX, _targetY, false);
            return;
        }

        if (!bIsHit) {
            if (nTargetId > 0) {
                SC_AttackMissPacket.send(_pc.getNetConnection(), _pc, nTargetId);
                SC_AttackMissPacket.broadcast(_pc, nTargetId);
            } else {
                SC_AttackPacket.send(_pc.getNetConnection(), _pc, 0, ActionCodes.ACTION_Attack);
                SC_AttackPacket.broadcast(_pc, 0, ActionCodes.ACTION_Attack);
            }
            return;
        }

        if (_doubleBreak && _burning) sendProcSound(6532);
        else if (_burning) sendProcSound(7727);
        if (_crash) sendProcSound(12487);
        if (_fury) sendProcSound(12489);
        if (_burningSlashProc) sendProcSound(6591);

        // Keylink critical damage is already calculated. Select its dedicated
        // projectile graphic without sending a second attack or changing the
        // captured magic-hit geometry.
        if (_weaponType2 == 17) {
            final int gfx = bIsCritical ? 13396 : (_weaponId == 504) ? 6983
                    : (_weaponId == 1120 || _weaponId == 202012 || _weaponId == 7000223
                    || _weaponId == 283 || _weaponId == 123008) ? 13923 : 7049;
            CommonUtil.sendKeyLinkTo(_pc, nTargetId, gfx, bIsHit, heading,
                    CWorldObject.tileX(attackOrigin), CWorldObject.tileY(attackOrigin),
                    _targetX, _targetY);
            return;
        }
        // Critical damage was already accounted for by src22's damage formula;
        // send only the animation here (never multiply the damage twice).
        if (bIsCritical || _edoryuDouble) {
            SC_AttackCritical.sendAndBroadcastSwing(_pc, nTargetId, _weaponType, dualWield);
            return;
        }
        SC_AttackPacket.sendAndBroadcastSwing(_pc.getNetConnection(), _pc, nTargetId,
                ActionCodes.ACTION_Attack, _attackType);
    }

    private void sendProcSound(int gfxId) {
        final long packed = SC_SkillSound.pack(nTargetId, gfxId);
        SC_SkillSound.sendPacked(_pc, packed);
        SC_SkillSound.broadcastFastPacked(_pc, packed);
    }

	// ●●●● NPC의 공격 모션 송신 ●●●●
    private void actionNpc() {
    	int _npcObjectId = _npc.getId();
    	int bowActId = 0;
    	int actId = 0;
    	int heading = _npc.targetDirection(_targetX, _targetY);

    	if (_npc.getHeading() != heading) {
    		_npc.setHeading(heading);
    	}

        boolean isLongRange = _npc.getTileLineDistance(_target) > 1;

    	bowActId = _npc.getArrowGfxId();

    	actId = (getActId() > 0)
    			? getActId()
    			: ActionCodes.ACTION_Attack;

    	if (bowActId > 0 && (isLongRange || _npc instanceof l1j.server.server.model.npc.CDoppelganger
                && L1AttackHelper.isRangedNpc(_npc.getAttackRange()))) {
    		SC_UseArrowSkill.broadcast(
    				_npc,
    				nTargetId,
    				bowActId,
    				_targetX,
    				_targetY,
    				false);
    		return;
    	}

		if (getGfxId() > 0) {
			SC_UseAttackSkill.broadcast(
					_npc,
					_target,
					_npcObjectId,
					getGfxId(),
					_targetX,
					_targetY,
					actId, 0);
		} else {
			SC_AttackPacketForNpc.broadcastSwing(
					_npc,
					_target,
					_npcObjectId,
					actId);
		}
    }
    
	// 나는 일 도구(화살, 스팅)가 미스였다고 나무의 궤도를 계산
	/* ■■■■■■■■■■■■■■■ 계산 결과 반영 ■■■■■■■■■■■■■■■ */
	public void commit(int damage) {
		if (damage > 0) {
			try {
				if (_calcType == PC_PC || _calcType == NPC_PC) {
					commitPc(damage, false);
				} else if (_calcType == PC_NPC || _calcType == NPC_NPC) {
					commitNpc(damage, false);
				}
            } catch (RuntimeException e) {
                LOG.log(Level.SEVERE, "Attack HP commit failed: type=" + _calcType
                        + " target=" + nTargetId, e);
                throw e;
            }
		}
	}

	public void commit() {
		commit(false, false, 0L);
	}

    private long focusTargetLife() {
        return _pc != null && weapon != null && _weaponType2 != 17 && _pc.getFocusWaveLevel() != 0
                ? L1PcInstance.focusWaveLifeOf(_target) : 0L;
    }

    public void commitOriginalAttack(boolean reducedPhysicalHit, long focusTargetLife) {
        commit(true, reducedPhysicalHit, focusTargetLife);
    }

    private void commit(boolean normalAttack, boolean reducedPhysicalHit, long focusTargetLife) {
        final boolean hit = bIsHit && (_pc == null || (attackTerrain != null && hasLivePcAttackParticipants()
                && attackTerrain == _pc.getMap() && attackTerrain == _target.getMap()
                && L1WorldMap.getInstance().findMap(attackTerrain.getId()) == attackTerrain));
        final boolean focusHit = normalAttack && (hit || reducedPhysicalHit) && _pc != null
                && !reactionGeometryInvalidated
                && weapon != null && _weaponType2 != 17 && _pc.getWeapon() == weapon
                && _pc.getFocusWaveLevel() != 0 && focusTargetLife == L1PcInstance.focusWaveLifeOf(_target)
                && _pc.getCreatureController().IsExecutingActor(_pc)
                && CCreatureSkillMod.CanGetDamageHP(_target)
                // Damage reduction preserves the old miss visual. Validate this hit independently.
                && (hit || (capturePcAttackTiles() && hasPcAttackSight() && isPcAttackInRange(false)));
        if (hit) {
            final boolean procTarget = _targetPc != null || _targetNpc instanceof L1MonsterInstance;
            final boolean admitted = normalAttack && nDamage > 0 && weapon != null && _pc != null && procTarget
                    && CEnchantedWeaponMagic.isTargetAdmitted(_pc, _target);
            final var definition = admitted ? weapon.getItem().getEnchantMagic() : null;
            final boolean proc = definition != null && CEnchantedWeaponMagic.shouldRoll(_pc, definition, _weaponEnchant);
            final boolean diceDagger = proc && CEnchantedWeaponMagic.isDiceDagger(definition.itemId());
            final var activeProc = proc && !diceDagger ? definition : null;
            int events = !proc || diceDagger ? 0 : definition.delayMillis() > 0
                    ? CWeaponProcHit.DELAYED_BASE : CWeaponProcHit.WEAPON_LINKS;
            if (proc && weaponHpRecovery > 0)
                events = CWeaponProcHit.withWeaponHpRecovery(events, weaponHpRecovery);
            if (admitted) {
                if (_weaponType2 == 17) events |= CWeaponProcHit.KEYLINK_BASE;
                else if (_pc.getCombatProcDoll() != null) {
                    events |= CWeaponProcHit.ORDINARY_DOLL;
                    if (!L1AttackHelper.isRangedByType1(_weaponType)) events |= CWeaponProcHit.MELEE_DOLL;
                }
            }
            try {
                if (diceDagger && CWeaponProcHit.trySubmitDiceDagger(_pc, _target, weapon, definition,
                        _weaponEnchant, nDamage, itemTriggerSounds, events | CWeaponProcHit.SHOW_DAMAGE_MOTION)) {
                    // The original hit and special damage settle together after the debit receipt.
                } else if (events != 0 && _calcType == PC_PC) {
                    _targetPc.getCreatureController().OnWeaponProcHit(_pc, activeProc, _weaponEnchant,
                            nDamage, itemTriggerSounds, L1PcInstance.focusWaveLifeOf(_targetPc), weapon.getId(),
                            events | CWeaponProcHit.SHOW_DAMAGE_MOTION);
                } else if (events != 0 && _calcType == PC_NPC) {
                    damageNpcWeaponDurability();
                    ((L1MonsterInstance) _targetNpc).receiveWeaponProcHit(_pc, activeProc, _weaponEnchant,
                            nDamage, itemTriggerSounds, events | CWeaponProcHit.SHOW_DAMAGE_MOTION);
                } else {
                    if (_calcType == PC_PC || _calcType == NPC_PC) commitPc(0, true);
                    else if (_calcType == PC_NPC || _calcType == NPC_NPC) commitNpc(0, true);
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.SEVERE, "Attack HP commit failed: type=" + _calcType
                        + " target=" + nTargetId, failure);
                throw failure;
            }
		}

        if (focusHit) _pc.onFocusWaveHitFromOwner(targetWorldIdentity, focusTargetLife);
	}

	// ●●●● 플레이어에 계산 결과를 반영 ●●●●
	private void commitPc(int dmg, boolean showDamageMotion) {
		if (_calcType == PC_PC) {
			if (!CCreatureSkillMod.CanGetDamageHP(_targetPc))
				nDamage = 0;
            if (showDamageMotion) _targetPc.receivePhysicalAttackWithMotion(_pc, nDamage + dmg, isUnarmedPcAttack(), itemTriggerSounds);
            else if (isUnarmedPcAttack()) _targetPc.receiveUnarmedPhysicalDamage(_pc, nDamage + dmg);
            else _targetPc.receiveItemTriggerHit(_pc, nDamage + dmg, false, itemTriggerSounds);
		} else if (_calcType == NPC_PC) {
			if (!CCreatureSkillMod.CanGetDamageHP(_targetPc))
				nDamage = 0;
            _targetPc.receiveItemTriggerHit(_npc, nDamage + dmg, false, 0L, showDamageMotion);
		}
	}

	private void commitNpc(int dmg, boolean showDamageMotion) {
		if (_calcType == PC_NPC) {
			if (!CCreatureSkillMod.CanGetDamageHP(_targetNpc))
				nDamage = 0;
			damageNpcWeaponDurability(); // 무기를 손상시킨다.
            final int damage = nDamage + dmg;
            if (damage > 0 && itemTriggerSounds != 0L && L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc)) {
                ((L1MonsterInstance) _targetNpc).receiveItemTriggerHit(_pc, damage, itemTriggerSounds, showDamageMotion);
            } else if (showDamageMotion) {
                _targetNpc.receiveDamageWithMotion(_pc, damage);
            } else {
                _targetNpc.receiveDamage(_pc, damage);
            }
		} else if (_calcType == NPC_NPC) {
			if (!CCreatureSkillMod.CanGetDamageHP(_targetNpc))
				nDamage = 0;
            if (showDamageMotion) _targetNpc.receiveDamageWithMotion(_npc, nDamage + dmg);
            else _targetNpc.receiveDamage(_npc, nDamage + dmg);
		}
	}

	/* ■■■■■■■■■■■■■■■ 카운터 배리어 ■■■■■■■■■■■■■■■ */
	// ■■■■ 카운터 배리어시의 공격 모션 송신 ■■■■
	public void actionCounterBarrier() {
        actionCounterBarrier(true);
    }

    public void actionCounterBarrier(boolean animateNormalAttack) {
		if (_calcType == PC_PC) {
			if (_pc == null || !validatePcReactionGeometry())
				return;
			if (_targetPc.hasSkillEffect(L1SkillId.SHOCK_STUN) || _targetPc.hasSkillEffect(L1SkillId.EMPIRE)
					|| _targetPc.hasSkillEffect(L1SkillId.EARTH_BIND)) {
				return;
			}
			_pc.setHeading(pcAttackHeading());
			SC_AttackMissPacket.send(_pc.getNetConnection(), _pc, nTargetId);
			SC_AttackMissPacket.broadcast(_pc, nTargetId);

			if (_targetPc.isPassive(PassiveID.COUNTER_BARRIER_VETERAN.toInt())) {
				_targetPc.send_effect(17220);
			} else {
				_targetPc.send_effect(10710);
			}
		} else if (_calcType == NPC_PC) {
			if (_npc == null || _target == null)
				return;
            // NPC physical AoE must not resend the attack animation for every secondary target.
            if (animateNormalAttack) {
                int actId = getActId() > 0 ? getActId() : ActionCodes.ACTION_Attack;
                _npc.setHeading(_npc.targetDirection(_targetX, _targetY));
                if (getGfxId() > 0) {
                    SC_UseAttackSkill.broadcast(_npc, _target, _npc.getId(), getGfxId(), _targetX, _targetY, actId, 0);
                } else {
                    SC_AttackMissPacket.broadcast(_npc, nTargetId, actId);
                }
            }
			if (_targetPc.isPassive(PassiveID.COUNTER_BARRIER_VETERAN.toInt())) {
				_targetPc.send_effect(17220);
			} else {
				_targetPc.send_effect(10710);
			}
		}
	}

	public void NpcactionCounterBarrier(L1Character attacker, L1PcInstance pc) {
		if (pc == null || _target == null || (_pc != null && !validatePcReactionGeometry()))
			return;
		int actId = 0;
		pc.setHeading(pc == _pc ? pcAttackHeading() : pc.targetDirection(_targetX, _targetY));
		if (getActId() > 0) {
			actId = getActId();
		} else {
			actId = ActionCodes.ACTION_Attack;
		}
		if (getGfxId() > 0) {
			SC_UseAttackSkill.broadcast(pc, _target, pc.getId(), getGfxId(), _targetX, _targetY, actId, 0);
		} else {
			SC_AttackMissPacket.broadcast(pc, nTargetId, actId);
		}
		attacker.send_effect(17220);
	}

	// ■■■■ 모탈바디 발동시의 공격 모션 송신 ■■■■
	public void actionMortalBody() {
        actionMortalBody(true);
    }

    public void actionMortalBody(boolean animateNormalAttack) {
		if (_calcType == PC_PC) {
			if (_pc == null || _target == null || !validatePcReactionGeometry())
				return;
			_pc.setHeading(pcAttackHeading());
			SC_UseAttackSkill.sendAndBroadcast(
					_pc,
					_target.getId(),
					6519,
					_targetX,
					_targetY,
					ActionCodes.ACTION_Attack,
					false);
		} else if (_calcType == NPC_PC) {
			if (_npc == null || _target == null)
				return;
			_npc.setHeading(_npc.targetDirection(_targetX, _targetY)); // 방향세트
			SC_SkillSound.broadcastFast(_npc, _target.getId(), 6519);
		}
	}

    // The hit's weapon snapshot determines the Titan category; ARMOR_BRAKE
    // affects Counter Barrier but must not turn a melee hit into Blitz.
    public boolean isTitanPhysicalHit() {
        return _calcType == NPC_PC || _calcType == NPC_NPC
                || ((_calcType == PC_PC || _calcType == PC_NPC)
                    && _weaponType2 != 17 && _weaponType2 != 19);
    }

    public boolean isRangedPhysicalHit() {
        if (_calcType == PC_PC || _calcType == PC_NPC)
            return _weaponType == 20 || _weaponType == 62;
        if (_calcType == NPC_PC || _calcType == NPC_NPC)
            return _npc != null && _npc.getNpcTemplate() != null
                    && L1AttackHelper.isRangedNpc(_npc.getAttackRange());
        return false;
    }

	// ■■■■ 상대의 공격에 대해서 카운터 배리어가 유효한가를 판별 ■■■■
	public boolean isShortDistance() {
		boolean isShortDistance = true;
		if (_calcType == PC_PC) {
			if (_weaponType == 20 || _weaponType == 62 || _weaponType2 == 17 || _weaponType2 == 19
					|| _pc.hasSkillEffect(L1SkillId.ARMOR_BRAKE)) {
				isShortDistance = false;
			}
        } else if (_calcType == NPC_PC) {
            isShortDistance = !isRangedPhysicalHit();
        }
		return isShortDistance;
	}

	// ■■■■ 카운터 배리어의 대미지를 반영 ■■■■
	public void commitCounterBarrier() {
		if (reactionGeometryInvalidated) return;
		int damage = calcCounterBarrierDamage();

		if (damage == 0) {
			return;
		}
		if (_calcType == PC_PC) {
			_pc.receiveCounterBarrierDamage(_targetPc, damage);
		} else if (_calcType == NPC_PC) {
			_npc.receiveCounterBarrierDamage(_targetPc, damage);
		} else if (_calcType == PC_NPC) {
			_pc.receiveCounterBarrierDamage(_targetPc, damage);
		}
	}

	// ■■■■ 모탈바디의 대미지를 반영 ■■■■
	public void commitMortalBody() {
        if (_targetPc == null || reactionGeometryInvalidated) return;
        final L1Character attacker = _pc != null ? _pc : _npc;
        if (attacker == null) return;
        final int damage = MortalBodyProcEngine.calcReflectDamage(attacker, _targetPc);
        if (damage > 0) attacker.receiveDamageWithMotion(_targetPc, damage);
    }

	// ●●●● 카운터 배리어의 대미지를 산출 ●●●●
	private int calcCounterBarrierDamage() {
		double damage = 0;
		L1ItemInstance weapon = null;
		weapon = _targetPc.getWeapon();

		if (weapon != null) {
			if (weapon.getItem().getType() == 3) {
				damage = Math.round(
						(weapon.getItem().getDmgLarge() + weapon.getItem().getWeaponEnchantDamage(weapon.getEnchantLevel())
                                + weapon.getItem().getDmgModifier())
								* Config.Counter);
			}

		}

		if (weapon != null && _targetPc.hasSkillEffect(L1SkillId.카배마스터)) {

			int 회복 = (int) ((double) Math.round(
					(weapon.getItem().getDmgLarge() + weapon.getItem().getWeaponEnchantDamage(weapon.getEnchantLevel())
                            + weapon.getItem().getDmgModifier())
							* Config.카배회복량));
			int 최종회복 = GameRandom.nextInt(30) + 회복;
			_targetPc.setCurrentHp(_targetPc.getCurrentHp() + 최종회복);
			SC_SkillSound.send(_targetPc, _targetPc.getId(), 6590);
			SC_SkillSound.broadcastFast(_targetPc, _targetPc.getId(), 6590);
		}
		return (int) damage;
	}

	// ●●●● 전사 타이탄 대미지를 산출 ●●●●
	

	public void set_hit_rate(int rate) {
		_hitRate = rate;
	}

	public void set_hit(boolean hit) {
		bIsHit = hit;
	}

	public void set_is_critical(boolean is_critical) {
		bIsCritical = is_critical;
	}
	
	/**
	 * 요정 인페르노 이펙트 및 모션 실행
	 */
	public void actionInferno(int step) {
        actionInferno(step, true);
    }

    public void actionInferno(int step, boolean animateNormalAttack) {
	    // step 1: 17561, 2: 17563, 3: 17565, 4: 17567
        final int gfxId;
        switch (step) {
        case 1: gfxId = 17561; break;
        case 2: gfxId = 17563; break;
        case 3: gfxId = 17565; break;
        case 4: gfxId = 17567; break;
        default: return;
        }

	    if (_calcType == PC_PC || _calcType == PC_NPC) {
	        if (!validatePcReactionGeometry()) return;
	        // 공격자(PC) 처리
	        _pc.setHeading(pcAttackHeading());
	        
	        // 패킷 송신 통합 (나와 주변에 보냄)
	        long skillSound = SC_SkillSound.pack(nTargetId, gfxId);

	        SC_AttackMissPacket.send(_pc.getNetConnection(), _pc, nTargetId);
	        SC_AttackMissPacket.broadcast(_pc, nTargetId);
	        
	        SC_SkillSound.sendPacked(_pc, skillSound);
	        SC_SkillSound.broadcastFastPacked(_pc, skillSound);

	    } else if (_calcType == NPC_PC) {
	        // 공격자(NPC) 처리
            if (animateNormalAttack) {
                _npc.setHeading(_npc.targetDirection(_targetX, _targetY));
                int actId = getActId() > 0 ? getActId() : ActionCodes.ACTION_Attack;
                if (getGfxId() > 0) {
                    SC_UseAttackSkill.broadcast(_npc, _target, _npc.getId(), getGfxId(), _targetX, _targetY, actId, 0);
                } else {
                    SC_AttackMissPacket.broadcast(_npc, nTargetId, actId);
                }
            }
	        SC_SkillSound.broadcastFast(_npc, nTargetId, gfxId);
	    }
	}

	/**
	 * 요정 인페르노 대미지 적용
	 */
	public void commitInferno(int step) {
		if (reactionGeometryInvalidated) return;
		int damage = calcInfernoDamage(step);
		
		if (damage <= 0) return;

		// 공격 타입에 따른 대상 대미지 전달
		switch (_calcType) {
		case PC_PC:  _pc.receiveDamageWithMotion(_targetPc, damage); break;
		case PC_NPC: _pc.receiveDamageWithMotion(_targetNpc, damage); break;
		case NPC_PC: _npc.receiveDamageWithMotion(_targetPc, damage); break;
		}
	}

	/**
	 * 요정 인페르노 대미지 계산
	 */
	private int calcInfernoDamage(int step) {
	    // 공격자로부터 무기 정보를 가져옴 
		 L1PcInstance attacker = _targetPc; 
	    
	    if (attacker == null) {
	    	return 0;
	    }
	    L1ItemInstance weapon = attacker.getWeapon();
	    
	    if (weapon == null || weapon.getItem().getType() != 1) {
	        return 0;
	    }
	    int dmgSmall = weapon.getItem().getDmgSmall();
	    int addDmg = weapon.getItem().getDmgModifier();
	    int enchant = weapon.getEnchantLevel();

	    int effectiveEnchant = enchant;
	    if (enchant >= 10) {
	        effectiveEnchant += (enchant - 10) + 1;
	    }
	    return (dmgSmall + effectiveEnchant + addDmg) * step;
	}

    }
}
