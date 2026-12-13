// 스킬 특성별 설정에 따라 성공 확률을 계산한다.
package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.CSkillId.AREA_OF_SILENCE;
import static l1j.server.server.model.character.skill.CSkillId.ARMOR_BRAKE;
import static l1j.server.server.model.character.skill.CSkillId.BONE_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.CONFUSION;
import static l1j.server.server.model.character.skill.CSkillId.DARK_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.DESPERADO;
import static l1j.server.server.model.character.skill.CSkillId.EARTH_BIND;
import static l1j.server.server.model.character.skill.CSkillId.ELEMENTAL_FALL_DOWN;
import static l1j.server.server.model.character.skill.CSkillId.EMPIRE;
import static l1j.server.server.model.character.skill.CSkillId.ERASE_MAGIC;
import static l1j.server.server.model.character.skill.CSkillId.FEAR;
import static l1j.server.server.model.character.skill.CSkillId.GUARD_BREAK;
import static l1j.server.server.model.character.skill.CSkillId.HORROR_OF_DEATH;
import static l1j.server.server.model.character.skill.CSkillId.MOB_SHOCKSTUN_30;
import static l1j.server.server.model.character.skill.CSkillId.NPC_STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.PANIC;
import static l1j.server.server.model.character.skill.CSkillId.PHANTASM;
import static l1j.server.server.model.character.skill.CSkillId.POLLUTE_WATER;
import static l1j.server.server.model.character.skill.CSkillId.POWERRIP;
import static l1j.server.server.model.character.skill.CSkillId.SHOCK_STUN;
import static l1j.server.server.model.character.skill.CSkillId.STRIKER_GALE;
import static l1j.server.server.model.character.skill.CSkillId.THUNDER_GRAB;
import static l1j.server.server.model.character.skill.CSkillId.TOMAHAWK;

import gnu.trove.map.hash.TIntObjectHashMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.regex.Pattern;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.utils.eKind;

public final class SkillTraitProbability {
    public static final int BASIS_POINTS = 10_000;
    private static final Pattern PERCENT = Pattern.compile("[0-9]{1,3}(?:\\.[0-9]{1,2})?");

    private SkillTraitProbability() {}

    public record Definition(eKind trait, int baseBasisPoints, int levelRateBasisPoints,
                             int minBasisPoints, int maxBasisPoints) {
        public Definition {
            if (trait == null || baseBasisPoints < 0 || baseBasisPoints > BASIS_POINTS
                    || levelRateBasisPoints < 0 || levelRateBasisPoints > BASIS_POINTS
                    || minBasisPoints < 0 || minBasisPoints > maxBasisPoints
                    || maxBasisPoints > BASIS_POINTS) {
                throw new IllegalArgumentException("invalid trait probability definition");
            }
        }
    }

    public static final class Catalog {
        private final TIntObjectHashMap<Definition> definitions;

        private Catalog(TIntObjectHashMap<Definition> definitions) {
            this.definitions = definitions;
        }

        public Definition definition(int skillId) {
            return definitions.get(skillId);
        }
    }

    public static Catalog loadCatalog() {
        return ItemScript.load("skill-trait-probability.txt", "rkern.skill.trait.path",
                SkillTraitProbability::parseCatalog);
    }

    public static int calculateBasisPoints(Definition definition, CCreature attacker,
                                           CCreature target, int baseBonusBp) {
        return applyTraitBasisPoints(definition.trait(), attacker, target,
                baseWithLevel(definition, attacker.getLevel(), target.getLevel(), baseBonusBp),
                definition.minBasisPoints(), definition.maxBasisPoints());
    }

    public static int applyTraitBasisPoints(eKind trait, CCreature attacker, CCreature target,
                                            long baseBasisPoints, int minimum, int maximum) {
        int pierce = attacker.GetSpecialPierce(trait);
        int resist = target.GetSpecialResistance(trait);
        if (trait != eKind.ALL) {
            pierce += attacker.GetSpecialPierce(eKind.ALL);
            resist += target.GetSpecialResistance(eKind.ALL);
        }
        return applyTraitBasisPoints(baseBasisPoints, pierce, resist, minimum, maximum);
    }

    public static int calculateBasisPoints(Definition definition, int attackerLevel, int targetLevel,
                                           int pierce, int resist, int baseBonusBp) {
        return applyTraitBasisPoints(baseWithLevel(definition, attackerLevel, targetLevel, baseBonusBp),
                pierce, resist, definition.minBasisPoints(), definition.maxBasisPoints());
    }

    private static long baseWithLevel(Definition definition, int attackerLevel, int targetLevel, int baseBonusBp) {
        return definition.baseBasisPoints() + (long) baseBonusBp
                + ((long) attackerLevel - targetLevel) * definition.levelRateBasisPoints();
    }

    private static int applyTraitBasisPoints(long base, int pierce, int resist, int minimum, int maximum) {
        final long factorPercent = Math.clamp(100L + pierce - resist, 5L, 200L);
        final long scaledChance = (Math.max(0L, base) * factorPercent + 50L) / 100L;
        return Math.clamp(scaledChance, minimum, maximum);
    }

    static Catalog parseCatalog(String source, BufferedReader reader) throws IOException {
        final TIntObjectHashMap<eKind> required = requiredTraits();
        final TIntObjectHashMap<Definition> definitions = new TIntObjectHashMap<>(required.size());
        String raw;
        int number = 0;
        while ((raw = reader.readLine()) != null) {
            number++;
            if (number == 1 && raw.startsWith("\uFEFF")) raw = raw.substring(1);
            final int comment = raw.indexOf('#');
            final String line = (comment < 0 ? raw : raw.substring(0, comment)).strip();
            if (line.isEmpty()) continue;
            try {
                final int separator = line.indexOf('=');
                if (separator < 0) throw new IllegalArgumentException("expected skill ID = definition");
                final int skillId = Integer.parseInt(line.substring(0, separator).strip());
                final String[] fields = line.substring(separator + 1).split(",", -1);
                if (fields.length != 5) throw new IllegalArgumentException("expected five definition fields");

                final eKind trait = eKind.valueOf(fields[4].strip());
                final eKind expected = required.get(skillId);
                if (expected == null) throw new IllegalArgumentException("unregistered trait skill " + skillId);
                if (trait != expected) {
                    throw new IllegalArgumentException("skill " + skillId + " requires " + expected);
                }
                final Definition definition = new Definition(trait, parsePercent(fields[0]),
                        parsePercent(fields[1]), parsePercent(fields[2]), parsePercent(fields[3]));
                if (definitions.putIfAbsent(skillId, definition) != null) {
                    throw new IllegalArgumentException("duplicate trait skill " + skillId);
                }
            } catch (IllegalArgumentException invalid) {
                throw new IllegalStateException(source + ":" + number + " " + invalid.getMessage(), invalid);
            }
        }
        required.forEachKey(id -> {
            if (!definitions.containsKey(id)) {
                throw new IllegalStateException(source + " missing trait skill " + id);
            }
            return true;
        });
        return new Catalog(definitions);
    }

    private static int parsePercent(String field) {
        final String value = field.strip();
        if (!PERCENT.matcher(value).matches()) throw new IllegalArgumentException("invalid percentage " + value);
        return new BigDecimal(value).movePointRight(2).intValueExact();
    }

    private static TIntObjectHashMap<eKind> requiredTraits() {
        final TIntObjectHashMap<eKind> result = new TIntObjectHashMap<>(20);
        addTraits(result, eKind.ABILITY, SHOCK_STUN, EMPIRE, MOB_SHOCKSTUN_30);
        addTraits(result, eKind.FEAR, POWERRIP, TOMAHAWK, DESPERADO);
        addTraits(result, eKind.DRAGON_SPELL, GUARD_BREAK, FEAR, THUNDER_GRAB, HORROR_OF_DEATH,
                CONFUSION, BONE_BREAK, PHANTASM, PANIC);
        addTraits(result, eKind.SPIRIT, DARK_BLIND, ARMOR_BRAKE, ELEMENTAL_FALL_DOWN, ERASE_MAGIC, EARTH_BIND,
                AREA_OF_SILENCE, POLLUTE_WATER, STRIKER_GALE, NPC_STRIKER_GALE);
        return result;
    }

    private static void addTraits(TIntObjectHashMap<eKind> result, eKind trait, int... skillIds) {
        for (int id : skillIds) result.put(id, trait);
    }
}
