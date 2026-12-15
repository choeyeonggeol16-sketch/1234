// 시전자와 대상에게 공격 마법 연출과 효과음을 전송한다.
package l1j.server.server.model.character.skill.helper;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CShopKeeper;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.CSupport;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.CSkillUse.FailReason;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_RangeSkill;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;
import l1j.server.server.templates.CSkillData;

public final class SkillGfxHelper {

    private SkillGfxHelper() {}

    private static final int PC_PC  = 1;
    private static final int PC_NPC = 2;

    private static final int MISS_FLAG = 0;
    private static final int CONE_VIOLET_PROJECTILE = 11742;
    private static final int CONE_IMPACT = 11740;
    private static final int CONE_VIOLET_IMPACT = 11744;
    private static final int SHOCK_STUN_EFFECT = 4434;
    private static final int EMPIRE_EFFECT = 17569;
    private static final int BONE_BREAK_EFFECT = 11771;

    public static void sendSingleAttackCast(final CSkillUse su, final CCreature target, final int finalDmg) {
        if (su == null || su.exSkill() == null || target == null) return;

        final User player = su.hdPlayer();
        if (player == null) return;

        final CSkillData skill = su.exSkill();
        if (!"attack".equals(skill.getTarget())) return;
        if (skill.getArea() != 0) return;

        int castgfx = skill.getCastGfx();
        if (castgfx == 0) return;

        castgfx = applyCritCastGfx(su.hdSkillId(), castgfx, finalDmg > 0 && su.exIsCriticalDamage());

        final int actionId = skill.getActionId();

        final int targetId = target.getId();
        final int tx = su.exTargetX();
        final int ty = su.exTargetY();

        SC_UseAttackSkill.sendAndBroadcast(player, targetId, castgfx, tx, ty, actionId, MISS_FLAG);
        if (su.hdSkillId() == CSkillId.CONE_OF_COLD) {
            final int impact = castgfx == CONE_VIOLET_PROJECTILE ? CONE_VIOLET_IMPACT : CONE_IMPACT;
            sendVisualImpact(player, target, impact);
        }
    }

    public static void sendGrfx(
            final boolean isSkillAction,
            final CSkillData skill,
            final int skillId,
            final CCreature user,
            final User player,
            final CCreature target,
            final int targetListSize,
            final CCreature[] targetsArr,
            final int targetX,
            final int targetY,
            final int getBuffIconDuration,
            final int skillTime,
            final int calcType,
            final FailReason failReason
    ) {
        if (skill == null || user == null) return;

        int actionId = skill.getActionId();
        int castgfx  = skill.getCastGfx();
        if (failReason == FailReason.SAFE_ZONE_MELEE_REJECTED) return;
        if (failReason == FailReason.SAFE_ZONE_MELEE_MISS && player != null) {
            player.send_action(actionId);
            final int effect = switch (skillId) {
                case CSkillId.DESPERADO -> desperadoEffect(player, castgfx);
                case CSkillId.SHOCK_STUN -> SHOCK_STUN_EFFECT;
                case CSkillId.EMPIRE -> EMPIRE_EFFECT;
                case CSkillId.BONE_BREAK -> BONE_BREAK_EFFECT;
                default -> castgfx;
            };
            sendVisualImpact(player, target, effect);
            return;
        }
        if (castgfx == 0) return;

        if (skillId == CSkillId.UNCANNY_DODGE) {
            if (!(target instanceof User)) return;
            final User pc = (User) target;
            if (pc.getAc() <= -100) castgfx = 11766;
        } else {
            if (castgfx != skill.getCastGfx()) return;
        }

        final int arrSize =
                (targetsArr != null)
                ? Math.min(targetListSize, targetsArr.length)
                : 0;

        final boolean isAttackTarget = "attack".equals(skill.getTarget());
        final boolean isNoneTarget   = "none".equals(skill.getTarget());
        final boolean hasArea        = (skill.getArea() != 0);

        int fx = targetX;
        int fy = targetY;
        if (fx == 0 && fy == 0) {
            fx = user.getX();
            fy = user.getY();
        }

        final boolean needSingleAttackMissileFallback =
                (isAttackTarget && !hasArea && skillId != 18 && target != null);

        if (user instanceof User) {
            if (player == null) return;

            if (skillId == CSkillId.FIRE_WALL || skillId == CSkillId.LIFE_STREAM) {
                final User pc = (User) user;

                if (skillId == CSkillId.FIRE_WALL) {
                    if (!(targetX == 0 && targetY == 0) && !(targetX == pc.getX() && targetY == pc.getY())) {
                        pc.setHeading(pc.targetDirection(targetX, targetY));
                        final int heading = pc.getHeading();
                        SC_ChangeHeading.send(pc, pc.getId(), heading);
                        SC_ChangeHeading.broadcastFast(pc, pc.getId(), heading);
                    }
                }
                SC_DoActionGFX.send(pc.getNetConnection(), pc.getId(), actionId);
                SC_DoActionGFX.broadcast(pc, actionId);
                return;
            }

            final int targetId = (target != null ? target.getId() : 0);

            if (SkillUseHelper.isEmpireSkill(skillId)) {
                sendEffectToTarget(target, EMPIRE_EFFECT);
                return;
            }
            if (skillId == CSkillId.SHOCK_STUN) {
                sendStunSoundToTarget(target, arrSize, false);
                return;
            }
            if (skillId == CSkillId.DESPERADO && arrSize == 0) {
                return;
            }
            if (SkillUseHelper.isGroupedStunSkill(skillId)) {
                sendStunSoundToTarget(target, arrSize, true);
                return;
            }

            if (skillId == CSkillId.LIGHT && target instanceof User) {
                SC_Sound.send(((User) target), 145);
            }

            if (skillId == CSkillId.SOUL_OF_FLAME && target instanceof User) {
                final User pc = (User) target;
                SC_PacketBox.send(pc, SC_PacketBox.BUFFICON, 11778, getBuffIconDuration);
                final long ss = SC_SkillSound.pack(pc.getId(), 11778, 19);
                SC_SkillSound.broadcastFastPacked(pc, ss);
                SC_SkillSound.sendPacked(pc, ss);
            }

            if (skillId == CSkillId.UNCANNY_DODGE && target instanceof User) {
                final User pc = (User) target;
                final int snd = (pc.getAc() <= -100) ? 11766 : 11765;
                final long ss = SC_SkillSound.pack(pc.getId(), snd, 19);
                SC_SkillSound.sendPacked(pc, ss);
                SC_SkillSound.broadcastFastPacked(pc, ss);
            }

            if (arrSize == 0 && !isNoneTarget && !(isAttackTarget && hasArea) && !needSingleAttackMissileFallback) {
                final int sprite = player.getCurrentSpriteId();
                if (sprite == 5727 || sprite == 5730) actionId = ActionCodes.ACTION_SkillBuff;
                else if (sprite == 5733 || sprite == 5736) actionId = ActionCodes.ACTION_Attack;

                if (isSkillAction) {
                    SC_DoActionGFX.send(player.getNetConnection(), player.getId(), actionId);
                    SC_DoActionGFX.broadcast(player, actionId);
                }
                return;
            }

            if (isAttackTarget && skillId != CSkillId.TURN_UNDEAD) {

                if (isPcSummonPet(calcType, target)) {
                    if (AreaBasedRule.blocksHostileSkill(player, target)) {

                        SC_UseAttackSkill.sendAndBroadcast(player, 0, castgfx, fx, fy, actionId, MISS_FLAG);
                        if (skillId == CSkillId.CONE_OF_COLD && arrSize > 0 && targetsArr[0] == target) {
                            sendVisualImpact(player, target, CONE_IMPACT);
                        }
                        return;
                    }
                }

                if (hasArea) {
                    if (arrSize > 0) {
                        SC_RangeSkill.sendAndBroadcastFast(player, targetsArr, arrSize, castgfx, actionId,
                                SC_RangeSkill.TYPE_DIR, skillId == CSkillId.FIREBALL);
                    } else {
                        SC_UseAttackSkill.sendAndBroadcast(player, 0, castgfx, fx, fy, actionId, MISS_FLAG);
                    }
                    return;
                }

                if (arrSize == 0 && targetId != 0) {
                    SC_UseAttackSkill.sendAndBroadcast(player, targetId, castgfx, fx, fy, actionId, MISS_FLAG);
                }
                return;
            }

            if (isNoneTarget && skill.getType() == CSkillData.TYPE_ATTACK) {
                if (arrSize > 0) {
                	SC_RangeSkill.sendAndBroadcastFast(player, targetsArr, arrSize, castgfx, actionId, SC_RangeSkill.TYPE_NODIR);
                } else {
                    SC_UseAttackSkill.sendAndBroadcast(player, 0, castgfx, fx, fy, actionId, MISS_FLAG);
                }
                return;
            }

            if (skillId != CSkillId.TELEPORT && skillId != CSkillId.MASS_TELEPORT && skillId != CSkillId.TELEPORT_TO_MATHER) {

                if (isSkillAction && skillId != CSkillId.DESPERADO) {
                    SC_DoActionGFX.send(player.getNetConnection(), player.getId(), skill.getActionId());
                    SC_DoActionGFX.broadcast(player, skill.getActionId());
                }

                if (skillId == CSkillId.STRIKER_GALE) {
                    sendStrikerGaleImpact(player, target, castgfx);
                } else if (skillId == CSkillId.COUNTER_MAGIC) {
                    sendSkillSoundToSelfAndWorld(player, targetId, castgfx);

                } else if (skillId == CSkillId.TRUE_TARGET) {
                    return;

                } else if (skillId == CSkillId.ARMOR_BRAKE) {
                    int sndGfx = castgfx;
                    if (player.isPassive(PassiveID.ARMOR_BREAK_DESTINY.toInt())) sndGfx = 17226;

                    final long snd = SC_SkillSound.pack(targetId, sndGfx);
                    if (player.isInParty()) {
                        CSharedBroadcast.sendWrittenArrayBestEffort(
                                player.getParty().getMembers(),
                                SC_SkillSound.nativeWriter((int) (snd >> 32), (int) snd & 0xffff));
                    } else {
                        SC_SkillSound.sendPacked(player, snd);
                    }

                } else if (skillId == CSkillId.THUNDER_GRAB) {
                    int eff = castgfx;
                    if (player.isPassive(PassiveID.THUNDER_GRAP_BRAVE.toInt())) eff = 17229;
                    player.send_effect(eff);

                } else if (skillId == CSkillId.DOUBLE_BRAKE) {
                    int eff = castgfx;
                    if (player.isPassive(PassiveID.DOUBLE_BREAK_DESTINY.toInt())) eff = 17224;
                    player.send_effect(eff);

                } else if (skillId == CSkillId.COUNTER_BARRIER) {
                    int eff = castgfx;
                    if (player.isPassive(PassiveID.COUNTER_BARRIER_VETERAN.toInt())) eff = 17219;
                    player.send_effect(eff);

                } else if (skillId == CSkillId.DESPERADO) {
                    if (target != null) target.send_effect(desperadoEffect(player, castgfx));

                } else {
                    if (SkillUseHelper.shouldHideCancellationEffect(skillId, target)) return;
                    sendSkillSoundToSelfAndWorld(player, targetId, castgfx);
                }
            }
            return;
        }

        if (user instanceof CNPC) {

            if (target == null
                    && !(isAttackTarget && hasArea)
                    && !(isNoneTarget && skill.getType() == CSkillData.TYPE_ATTACK)) {
                return;
            }

            final int targetId = (target != null ? target.getId() : 0);

            if (skillId == CSkillId.NPC_MURYAN_HOLD || skillId == CSkillId.NPC_STRIKER_GALE) {
                if (skillId == CSkillId.NPC_STRIKER_GALE && user instanceof CNPC npc
                        && npc.getNpcId() == 5057 && target != null) {
                    final int heading = npc.targetDirection(target.getX(), target.getY());
                    if (npc.getHeading() != heading) {
                        npc.setHeading(heading);
                        SC_ChangeHeading.broadcast(npc);
                    }
                    SC_DoActionGFX.broadcast(npc, 30);
                    SC_NpcChatPacket.broadcastNpc(npc, npc, "꺼져라", 0);
                } else {
                    SC_DoActionGFX.broadcast(user, actionId);
                }
                return;
            }

            if (skillId == CSkillId.STRIKER_GALE) {
                if (!(user instanceof CShopKeeper)) SC_DoActionGFX.broadcast(user, actionId);
                if (arrSize > 0) sendStrikerGaleImpact(user, target, castgfx);
                return;
            }

            if (user instanceof CShopKeeper) {
                if (SkillUseHelper.shouldHideCancellationEffect(skillId, target)) return;
                SC_SkillSound.broadcastFast(user, targetId, castgfx);
                return;
            }
            if (arrSize == 0 && !isNoneTarget && !(isAttackTarget && hasArea) && !(isAttackTarget && !hasArea && targetId != 0 && skillId != 18)) {
                SC_DoActionGFX.broadcast(user, skill.getActionId());
                return;
            }

            if (isAttackTarget && skillId != CSkillId.TURN_UNDEAD) {
                if (!hasArea) {
                    if (skillId == 20030 && target != null) target.send_effect(castgfx);
                    SC_UseAttackSkill.broadcast(user, targetId, castgfx, fx, fy, actionId, MISS_FLAG);
                } else {
                    if (arrSize > 0) {
                        SC_RangeSkill.broadcastFast(user, targetsArr, arrSize, castgfx, actionId,
                                SC_RangeSkill.TYPE_DIR, skillId == CSkillId.FIREBALL
                                        || skillId == CSkillId.NPC_ASITAGIO_FIREBALL);
                    } else {
                        SC_UseAttackSkill.broadcast(user, 0, castgfx, fx, fy, actionId, MISS_FLAG);
                    }
                }
                return;
            }

            if (isNoneTarget && skill.getType() == CSkillData.TYPE_ATTACK) {
                if (arrSize > 0) {
                    SC_RangeSkill.broadcastFast(user, targetsArr, arrSize, castgfx, actionId, SC_RangeSkill.TYPE_NODIR);
                } else {
                    SC_UseAttackSkill.broadcast(user, 0, castgfx, fx, fy, actionId, MISS_FLAG);
                }
                return;
            }

            if (skillId != CSkillId.TELEPORT && skillId != CSkillId.MASS_TELEPORT && skillId != CSkillId.TELEPORT_TO_MATHER) {
                SC_DoActionGFX.broadcast(user, skill.getActionId());

                if (skillId == CSkillId.NPC_DISEASE
                        || skillId == CSkillId.OMAN_CANCELLATION || skillId == CSkillId.ANTA_MESSAGE_1 || skillId == CSkillId.ANTA_CANCELLATION
                        || skillId == CSkillId.PAP_PREDICATE7 || skillId == CSkillId.PAP_PREDICATE11 || skillId == CSkillId.PAP_PREDICATE12
                        || skillId == CSkillId.BLACKELDER_DEATH_HELL || skillId == CSkillId.PHOENIX_CANCELLATION) {
                    return;
                } else {
                    if (SkillUseHelper.shouldHideCancellationEffect(skillId, target)) return;
                    SC_SkillSound.broadcastFast(user, targetId, castgfx);
                }
            }
        }
    }

    private static void sendStrikerGaleImpact(CCreature caster, CCreature target, int gfx) {
        if (target == null || gfx <= 0 || caster.getMap() != target.getMap()) return;
        final int x = target.getX(), y = target.getY();
        SC_EffectLocation.sendAndBroadcast(target, x, y, gfx);
        if (caster instanceof User pc && pc != target && !target.isInScreen(pc) && pc.isInScreen(x, y)) {
            SC_EffectLocation.send(pc, x, y, gfx);
        }
    }

    private static void sendEffectToTarget(final CCreature target, final int gfx) {
        if (target == null) return;
        if (target instanceof User) ((User) target).send_effect(gfx);
        else target.send_effect(gfx);
    }

    private static void sendStunSoundToTarget(final CCreature target, final int targetListSize, final boolean sendFailMsg280IfPc) {
        if (target == null) return;

        if (target instanceof User pc) {
            final long ss = SC_SkillSound.pack(pc.getId(), SHOCK_STUN_EFFECT);
            SC_SkillSound.sendPacked(pc, ss);
            SC_SkillSound.broadcastFastPacked(pc, ss);
            if (sendFailMsg280IfPc && targetListSize == 0) {
                SC_ServerMessage.send(pc, 280);
            }
        } else if (target instanceof CNPC) {
            SC_SkillSound.broadcastFast(target, target.getId(), SHOCK_STUN_EFFECT);
        }
    }

    private static void sendVisualImpact(User caster, CCreature target, int effectId) {
        if (target == null || target.getMap() != caster.getMap() || target.isDead()) return;
        if (target instanceof User pc
                && (pc.isInvisble() || pc.isGmInvis() || pc.isGhost() || pc.get_teleport())) return;
        SC_OnlyEffect.send(target, target.getId(), effectId);
        SC_OnlyEffect.broadcastFast(target, target.getId(), effectId);
    }

    private static int desperadoEffect(User caster, int castGfx) {
        return caster.isPassive(PassiveID.DESPERADO_ABSOLUTE.toInt()) ? 17233 : castGfx;
    }

    private static void sendSkillSoundToSelfAndWorld(final User player, final int targetId, final int gfx) {
        if (player == null) return;
        final long ss = SC_SkillSound.pack(targetId, gfx);
        SC_SkillSound.sendPacked(player, ss);
        SC_SkillSound.broadcastFastPacked(player, ss);
    }

    private static boolean isPcSummonPet(final int calcType, final CCreature cha) {
        if (cha == null) return false;

        if (calcType == PC_PC) return true;
        if (calcType != PC_NPC) return false;

        if (cha instanceof CSummon pet) {
            return pet.isExsistMaster();
        }
        return (cha instanceof CPet)
                || (cha instanceof CSupport);
    }

    private static int applyCritCastGfx(final int skillId, final int castgfx, final boolean crit) {
        if (!crit) return castgfx;

        switch (skillId) {
        case CSkillId.CALL_LIGHTNING: return 11737;
        case CSkillId.SUNBURST:       return 11760;
        case CSkillId.CONE_OF_COLD:   return CONE_VIOLET_PROJECTILE;
        case CSkillId.DISINTEGRATE:   return 11748;
        case CSkillId.ERUPTION:       return 11754;
        default:                       return castgfx;
        }
    }
}
