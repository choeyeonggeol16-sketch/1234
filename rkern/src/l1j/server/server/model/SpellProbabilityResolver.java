package l1j.server.server.model;

import static l1j.server.server.model.character.skill.L1SkillId.*;

import l1j.server.Config;
import l1j.server.server.datatables.UserProtectMonsterTable;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.SkillTraitProbability;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;
import l1j.server.server.model.network.core.sc.packet.SC_SkillHaste;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

/** Resolves a curse or probability spell before its effect handler runs. */
final class SpellProbabilityResolver {
    private static final int LEGACY = -1;
    private static final int FORBIDDEN = -2;

    private SpellProbabilityResolver() {}

    static boolean roll(CSkillDB definitions, L1Character caster, L1Character target, int skillId, int leverage) {
        if (caster == null || target == null) return false;
        final L1PcInstance player = caster instanceof L1PcInstance pc ? pc : null;
        final L1PcInstance targetPlayer = target instanceof L1PcInstance pc ? pc : null;
        final L1NpcInstance targetNpc = target instanceof L1NpcInstance npc ? npc : null;
        if (player != null && player.isGm()) return true;
        if (targetPlayer != null && dodgesSpell(targetPlayer)) return false;
        if (targetNpc != null && !passesEncounterRules(player, targetNpc)) return false;

        if (player != null && targetPlayer != null) {
            final boolean protectedZone = player.getZoneType() == 1 || targetPlayer.getZoneType() == 1;
            if (protectedZone && blocksInSafetyZone(skillId)) return false;
            if (skillId == CANCELLATION) {
                if (isFriendlyCancellation(player, targetPlayer)) return true;
                if (protectedZone || targetPlayer.isInvisble()) return false;
            }
        } else if (skillId == CANCELLATION && caster == target) {
            return true;
        }

        if (!canAffectTarget(player, targetPlayer, targetNpc, skillId)) return false;
        if (skillId == MIND_BREAK || skillId == IllUSION_AVATAR) return true;

        final int configured = configuredChance(definitions, skillId, caster, target, leverage);
        if (configured == FORBIDDEN) return false;

        final double chance;
        final int draw;
        final boolean landed;
        if (configured >= 0) {
            chance = configured / 100.0;
            draw = GameRandom.nextInt(SkillTraitProbability.BASIS_POINTS);
            landed = draw < configured;
        } else {
            int legacyChance = LegacySpellProbability.calculate(definitions, caster, target, skillId, leverage, true);
            int legacyDraw = GameRandom.nextInt(100);
            if (skillId == DARK_BLIND) {
                if (player != null) legacyDraw += GameRandom.nextInt(target.GetMDefendBySkill() + 1);
            } else {
                legacyChance = Math.min(legacyChance, 90);
            }
            if (player != null && skillId >= 1 && skillId <= 80) legacyChance += player.getMagicHit();
            chance = legacyChance;
            draw = legacyDraw;
            landed = draw <= chance;
        }

        boolean success = landed;
        if (landed && player != null && targetPlayer != null) {
            success = !absorbsWithMagicShield(definitions, player, targetPlayer, skillId);
        } else if (!landed && player != null && targetNpc != null) {
            applyNpcMissReaction(player, targetNpc, skillId);
        }
        if (Config.ALT_ATKMSG && targetPlayer != null && targetPlayer.isGm()) {
            final String displayDraw = configured >= 0 ? Double.toString(draw / 100.0) : Integer.toString(draw);
            SC_SystemMessage.send(targetPlayer, "\\fZ[" + targetPlayer.getName() + "] <== [" + caster.getName()
                    + "][확률:" + chance + "% (" + displayDraw + ")] [" + (success ? "성공" : "실패") + "]");
        }
        return success;
    }

    private static boolean dodgesSpell(L1PcInstance target) {
        final int chance = target.getMagicDodgeProbability();
        if (chance <= 0 || !GameRandom.isWinning(100, chance)) return false;
        SC_OnlyEffect.send(target, target.getId(), 10702);
        SC_OnlyEffect.broadcast(target, target.getId(), 10702);
        return true;
    }

    private static boolean passesEncounterRules(L1PcInstance player, L1NpcInstance target) {
        final var template = target.getNpcTemplate();
        final int npcId = template.get_npcId();
        if (npcId == 8500138) return false;
        if (player == null) return true;
        if (npcId >= 45912 && npcId <= 45915 && !player.hasSkillEffect(STATUS_HOLY_WATER)) return false;
        if (npcId == 45916 && !player.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) return false;
        if (npcId == 45941 && !player.hasSkillEffect(STATUS_HOLY_WATER_OF_EVA)) return false;
        if (npcId >= 46068 && npcId <= 46091 && player.getCurrentSpriteId() == 6035) return false;
        if (npcId >= 46092 && npcId <= 46106 && player.getCurrentSpriteId() == 6034) return false;
        return switch (template.get_gfxid()) {
            case 7684 -> player.hasSkillEffect(PAP_FIVEPEARLBUFF);
            case 7805 -> player.hasSkillEffect(PAP_MAGICALPEARLBUFF);
            case 7720 -> false;
            default -> true;
        };
    }

    private static boolean blocksInSafetyZone(int skillId) {
        return switch (skillId) {
            case CURSE_POISON, CURSE_BLIND, WEAPON_BREAK, SLOW, CURSE_PARALYZE, MANA_DRAIN, DARKNESS,
                    WEAKNESS, DISEASE, SILENCE, FOG_OF_SLEEPING, DECAY_POTION, SHOCK_STUN, ERASE_MAGIC,
                    EARTH_BIND, AREA_OF_SILENCE, WIND_SHACKLE, POLLUTE_WATER, STRIKER_GALE, GUARD_BREAK,
                    FEAR, HORROR_OF_DEATH, ICE_LANCE, ELEMENTAL_FALL_DOWN, RETURN_TO_NATURE, PHANTASM,
                    CONFUSION, DESPERADO, POWERRIP -> true;
            default -> false;
        };
    }

    private static boolean isFriendlyCancellation(L1PcInstance player, L1PcInstance target) {
        if (player.getId() == target.getId()) return true;
        final int clanId = player.getClanid();
        if (clanId > 0 && clanId == target.getClanid()) {
            SC_SystemMessage.send(target, "혈맹원 " + player.getName() + " 님이 캔슬레이션 마법을 시전했습니다.");
            return true;
        }
        if (player.isInParty() && player.getParty().isMember(target)) {
            SC_SystemMessage.send(target, "파티원 " + player.getName() + " 님이 캔슬레이션 마법을 시전했습니다.");
            return true;
        }
        return false;
    }

    private static boolean canAffectTarget(L1PcInstance player, L1PcInstance targetPlayer,
            L1NpcInstance targetNpc, int skillId) {
        if (targetPlayer != null) {
            if (player != null && isProtectedClanSpell(player, targetPlayer, skillId)) return false;
            if (!targetPlayer.hasSkillEffect(EARTH_BIND)) return true;
            return switch (skillId) {
                case MANA_DRAIN, CURSE_PARALYZE, THUNDER_GRAB, ERASE_MAGIC, SHOCK_STUN, EARTH_BIND,
                        BONE_BREAK, EMPIRE -> false;
                default -> true;
            };
        }
        final int npcId = targetNpc.getNpcId();
        if (player != null) {
            if (targetNpc.getLevel() >= Config.몹레벨 && targetNpc.getNpcTemplate().isCantResurrect()
                    && isBlockedAgainstHighLevelNpc(skillId)) return false;
            if (skillId == TAMING_MONSTER && npcId == 5042) return false;
        }
        if (targetNpc.hasSkillEffect(EARTH_BIND) && skillId != WEAPON_BREAK && skillId != CANCELLATION) return false;
        if (skillId != SILENCE && skillId != AREA_OF_SILENCE) return true;
        return switch (npcId) {
            case 45684, 45683, 45681, 45682, 900011, 900012, 900013, 900038, 900039, 900040,
                    5096, 5097, 5098, 5099, 5100 -> false;
            default -> true;
        };
    }

    private static boolean isBlockedAgainstHighLevelNpc(int skillId) {
        return switch (skillId) {
            case WEAPON_BREAK, SLOW, CURSE_PARALYZE, MANA_DRAIN, WEAKNESS, DISEASE, DECAY_POTION,
                    DESPERADO, QUAKE, ERASE_MAGIC, AREA_OF_SILENCE, EMPIRE, WIND_SHACKLE, STRIKER_GALE,
                    SHOCK_STUN, FOG_OF_SLEEPING, ICE_LANCE, POLLUTE_WATER, ELEMENTAL_FALL_DOWN,
                    RETURN_TO_NATURE, THUNDER_GRAB, ARMOR_BRAKE, DARKNESS -> true;
            default -> false;
        };
    }

    private static boolean isProtectedClanSpell(L1PcInstance player, L1PcInstance target, int skillId) {
        if (player.is_combat_field() || target.is_combat_field()) return false;
        if (player.getClanid() != Config.신규혈맹클랜
                && (target.getClanid() != Config.신규혈맹클랜 || player.IsGuilty())) return false;
        switch (skillId) {
            case EXTRA_HEAL, HEAL, GREATER_HEAL, HEAL_ALL, FULL_HEAL, NATURES_BLESSING -> { return false; }
            default -> { }
        }
        for (CWorldObject obj : CWorld.getInstance().getVisibleObjects(target)) {
            if (obj instanceof L1MonsterInstance monster
                    && UserProtectMonsterTable.getInstance().getUserProtectMonsterId(monster.getNpcId()) != 0) return false;
        }
        final String message = "중립유저는 상대방의 마법을 보호받고 있습니다";
        SC_SystemMessage.send(player, message);
        SC_SystemMessage.send(target, message);
        return true;
    }

    private static int configuredChance(CSkillDB definitions, int skillId, L1Character caster,
            L1Character target, int leverage) {
        final var ordinary = definitions.probability().forSkill(skillId);
        if (ordinary != null) {
            if (!ordinary.enabled() || blocksConfiguredSpell(caster, target, skillId)) return FORBIDDEN;
            if (skillId == TURN_UNDEAD && caster instanceof L1PcInstance && isTurnUndeadBlockedMap(caster.getMapId())) {
                return FORBIDDEN;
            }
            return ordinary.basisPoints(caster.GetStatBaseSp(), caster.getTotalMagicHitup() + caster.getMagicHit(),
                    caster.getLevel(), target.getLevel(), target.GetMDefendBySkill());
        }

        final var npcTrait = caster instanceof L1NpcInstance ? definitions.npcTrait(skillId) : null;
        final var trait = npcTrait == null ? definitions.traits().definition(skillId) : null;
        if (npcTrait == null && trait == null) return LEGACY;
        if (blocksConfiguredSpell(caster, target, skillId)) return FORBIDDEN;
        if (npcTrait != null) {
            final int base = LegacySpellProbability.calculate(definitions, caster, target, skillId, leverage, false);
            return SkillTraitProbability.applyTraitBasisPoints(npcTrait, caster, target, base * 100L, 0, 9000);
        }

        int bonus = 0;
        if (caster instanceof L1PcInstance player) {
            if (target instanceof L1PcInstance && (skillId == BONE_BREAK || skillId == CONFUSION || skillId == PHANTASM)) {
                final var equipped = player.getWeapon();
                if (equipped == null) return FORBIDDEN;
                if (skillId == BONE_BREAK && equipped.getItemId() == 202012) bonus = 5 * trait.levelRateBasisPoints();
            }
            switch (skillId) {
                case THUNDER_GRAB, GUARD_BREAK, DESPERADO, POWERRIP -> bonus += 100 * player.getImpactUp();
                case ARMOR_BRAKE -> {
                    bonus += 100 * player.getImpactUp();
                    if (player.isPassive(PassiveID.ARMOR_BREAK_DESTINY.toInt())) {
                        bonus += 300 * Math.max(0, caster.getLevel() - 84);
                    }
                }
                default -> { }
            }
        }
        return SkillTraitProbability.calculateBasisPoints(trait, caster, target, bonus);
    }

    private static boolean blocksConfiguredSpell(L1Character caster, L1Character target, int skillId) {
        return caster.isDead() || target.isDead() || caster.getCurrentHp() <= 0 || target.getCurrentHp() <= 0
                || (target.hasSkillEffect(ABSOLUTE_BARRIER) && !SkillUseHelper.isAbsoluteBarrierAllowed(skillId))
                || (target.hasSkillEffect(ICE_LANCE) && SkillUseHelper.isIceLanceBlockedDebuff(skillId));
    }

    private static boolean isTurnUndeadBlockedMap(int mapId) {
        return mapId == 15403 || mapId == 111 || mapId == 12862;
    }

    private static boolean absorbsWithMagicShield(CSkillDB definitions, L1PcInstance caster,
            L1PcInstance target, int skillId) {
        final boolean firstShield = target.hasSkillEffect(매직실드1);
        if (!target.hasSkillEffect(매직실드2)) return false;
        switch (skillId) {
            case CANCELLATION, CURSE_BLIND, WEAPON_BREAK, CURSE_PARALYZE, DARKNESS, WEAKNESS,
                    SHAPE_CHANGE, FOG_OF_SLEEPING, DECAY_POTION, DEATH_HEAL, STRIKER_GALE, POLLUTE_WATER,
                    AREA_OF_SILENCE, SILENCE, EARTH_BIND, ELEMENTAL_FALL_DOWN -> { }
            default -> { return false; }
        }
        final String name = definitions.getTemplate(skillId).getName();
        final String message = " 시전자: " + caster.getName() + " / 디버프면역: \\f3" + name;
        if (firstShield) {
            target.removeSkillEffect(매직실드1);
            SC_SystemMessage.send(target, "\\f9[매직실드]" + message);
        }
        final boolean expires = !firstShield && GameRandom.nextInt(100) + 1 > Config.매직실드확률;
        SC_SkillSound.send(target, target.getId(), 14446);
        SC_SkillSound.broadcast(target, target.getId(), 14446);
        if (!firstShield) {
            if (expires) {
                SC_SystemMessage.send(target, "\\f9[매직실드\\f3해제\\f9]" + message);
                target.removeSkillEffect(매직실드2);
            } else {
                SC_SystemMessage.send(target, "\\f9[매직실드]" + message);
            }
        }
        return true;
    }

    private static void applyNpcMissReaction(L1PcInstance caster, L1NpcInstance target, int skillId) {
        SC_SkillSound.send(caster, target.getId(), 13418);
        if (skillId != TURN_UNDEAD) return;
        target.setHate(caster, 1);
        if (GameRandom.nextInt(100) < 50) {
            SC_SkillSound.broadcast(target, target.getId(), 8987);
            SC_SkillHaste.broadcast(target, target.getId(), 1, 0);
            target.setMoveSpeed(1);
        }
    }
}
