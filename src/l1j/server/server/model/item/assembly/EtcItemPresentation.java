package l1j.server.server.model.item.assembly;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.ObjIntConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.Config;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.attack.L1WeaponAttrEnchantHelper;
import l1j.server.server.model.character.effect.PcClanBuffEffects;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.model.item.cooking.CookingRegistry;
import l1j.server.server.model.item.function.CashScrollPotionEffects;
import l1j.server.server.model.item.function.SpellBookItems;
import l1j.server.server.templates.L1Item;
import l1j.server.server.utils.ItemPresentOutStream;

/** Renders ETC item metadata and the effects shared with consumable handlers. */
final class EtcItemPresentation {
    private enum Phase { BEFORE_DOLL, BEFORE_POTENTIAL, DETAIL, BRIEF }

    private enum NumericOption {
        WEAPON_HIT(5), DAMAGE(6), CLASS_MASK(7, ItemPresentOutStream::writeClass),
        STR(8), DEX(9), CON(10), WIS(11), INT(12), CHA(13), MAX_HP(14), MR(15), SP(17),
        RANGED_HIT(24), FIRE_RESIST(27), WATER_RESIST(28), WIND_RESIST(29), EARTH_RESIST(30),
        MAX_MP(32), RANGED_DAMAGE(35), EXP(36), HP_RECOVERY(37), MP_RECOVERY(38), MAGIC_HIT(40),
        MELEE_DAMAGE(47), MELEE_HIT(48), MAGIC_CRITICAL(50), ARMOR_CLASS(56), PVP_DAMAGE(59),
        PVP_REDUCTION(60), REDUCTION(63), ALIGNMENT(75, ItemPresentOutStream::writeLawful),
        SKILL_STEP(77, (out, tier) -> out.writeStep(Math.max(0, tier - 1))),
        USE_LEVEL(79, ItemPresentOutStream::writeUseLevel),
        ABSOLUTE_HP_RECOVERY(87), ABSOLUTE_MP_RECOVERY(88), MAGIC_DODGE(89), WEIGHT(90),
        PENETRATE(94), HEAL_DEFENCE(96), REDUCTION_IGNORE(97), BOW_CRITICAL(99), MELEE_CRITICAL(100),
        FOUSLAYER(101), TITAN(102), PERCENT_DAMAGE(103), ATTR_DAMAGE(109), BLESS_EFFICIENCY(116),
        ABILITY_RESIST(117), SPIRIT_RESIST(118), DRAGON_RESIST(119), FEAR_RESIST(120), ALL_RESIST(121),
        ABILITY_PIERCE(122), SPIRIT_PIERCE(123), DRAGON_PIERCE(124), FEAR_PIERCE(125), ALL_PIERCE(126);

        private final int opcode;
        private final ObjIntConsumer<ItemPresentOutStream> metadataWriter;

        NumericOption(int opcode) {
            this(opcode, null);
        }

        NumericOption(int opcode, ObjIntConsumer<ItemPresentOutStream> metadataWriter) {
            this.opcode = opcode;
            this.metadataWriter = metadataWriter;
        }

        Action parse(String value) {
            final int amount = Integer.parseInt(value);
            if (metadataWriter != null) {
                if (amount < 0 || amount > 255) throw new IllegalArgumentException(name() + " exceeds one byte");
                return (id, out) -> metadataWriter.accept(out, amount);
            }
            final boolean meleeDamagePenalty = this == MELEE_DAMAGE && amount < 0;
            if (!meleeDamagePenalty && !ItemPresentOutStream.isNativeOptionValue(opcode, amount)) {
                throw new IllegalArgumentException(name() + " cannot represent " + amount);
            }
            return (id, out) -> out.writeNativeOption(opcode, amount);
        }
    }

    @FunctionalInterface
    private interface Action {
        void write(int itemId, ItemPresentOutStream out);
    }

    private record Rule(int classType, int opcode, Action action) {
        boolean isNumeric() { return opcode != 0; }
        boolean appliesTo(int viewerClass) { return classType == -1 || classType == viewerClass; }
    }

    private static final Phase[] PHASES = Phase.values();
    private static final int OPCODE_WORDS_PER_CLASS = 3;
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^{}]+)}");
    private static final TIntObjectHashMap<Rule[][]> DEFINITIONS = loadDefinitions();

    private EtcItemPresentation() {}

    static void initialize() {
        // Class initialization validates and compiles the tooltip file before game startup.
    }

    static boolean hasBrief(int itemId) {
        final Rule[][] rules = DEFINITIONS.get(itemId);
        return rules != null && rules[Phase.BRIEF.ordinal()] != null;
    }

    static void writeBrief(L1ItemInstance item, ItemPresentOutStream out) {
        final int itemId = item.getItemId();
        final int classType = classType(item._cha);
        final Rule[][] rules = DEFINITIONS.get(itemId);
        writeOptions(item, classType, rules, out, true, false);
        final Rule[] briefRules = rules == null ? null : rules[Phase.BRIEF.ordinal()];
        if (briefRules != null) {
            for (Rule entry : briefRules) {
                if (!entry.isNumeric() && entry.appliesTo(classType)) entry.action.write(itemId, out);
            }
        }
    }

    static void writeFull(L1ItemInstance item, L1PcInstance viewer, ItemPresentOutStream out) {
        write(item, viewer, out, false, false);
    }

    static void writeCompact(L1ItemInstance item, L1PcInstance viewer, ItemPresentOutStream out) {
        write(item, viewer, out, true, false);
    }

    static void writeDollIcon(L1ItemInstance item, L1PcInstance viewer, ItemPresentOutStream out) {
        write(item, viewer, out, false, true);
    }

    private static void write(L1ItemInstance item, L1PcInstance viewer, ItemPresentOutStream out, boolean compact, boolean dollIcon) {
        writeBase(item, out);
        writeOptions(item, classType(viewer), DEFINITIONS.get(item.getItemId()), out, compact, dollIcon);
        if (item.isUndeadDmg()) {
            out.writeC(114);
            out.writeD(1);
        }
        out.writeC(130);
        out.writeD(item.getItem().isTradable() ? 7 : 6);
    }

    private static void writeOptions(L1ItemInstance item, int classType, Rule[][] rules,
                                     ItemPresentOutStream out, boolean numericOnly, boolean dollIcon) {
        final L1Item template = item.getItem();
        final int itemId = template.getItemId();
        int bookMetadata = writeRules(rules, Phase.BEFORE_DOLL, itemId, classType, out, numericOnly);
        DollOptionPresentation.write(out, itemId, !numericOnly, dollIcon);
        bookMetadata |= writeRules(rules, Phase.BEFORE_POTENTIAL, itemId, classType, out, numericOnly);
        CashScrollPotionEffects.writeTooltip(itemId, out);
        PcClanBuffEffects.writeItemTooltip(itemId, out);
        if (!numericOnly) DollOptionPresentation.writePotential(item, out);
        bookMetadata |= writeRules(rules, Phase.DETAIL, itemId, classType, out, numericOnly);
        bookMetadata |= writeRules(rules, Phase.BRIEF, itemId, classType, out, true);
        CookingRegistry.writeItemOptions(out, itemId);

        if (!SpellBookItems.writeLearningTooltip(template, bookMetadata, out)
                && (bookMetadata & SpellBookItems.DISPLAY_USE_LEVEL) == 0
                && template.getMinLevel() != 0) out.writeUseLevel(template.getMinLevel());
        out.writeNativeOption(35, template.getDmgModifier());
        out.writeNativeOption(24, template.getHitModifier());
        out.writeNativeOption(109, L1WeaponAttrEnchantHelper.arrowElementalBonus(itemId));
    }

    static void writeBase(L1ItemInstance item, ItemPresentOutStream out) {
        final L1Item template = item.getItem();
        switch (template.getType()) {
            case 2 -> out.writeLightRange(template.getLightRange());
            case 7 -> out.writeFoodVolume(template.getFoodVolume());
            case 0, 15 -> out.writeDMG(template.getDmgSmall(), template.getDmgLarge());
            default -> out.writeC(23);
        }
        out.writeC(template.getMaterial());
        out.writeD(item.getWeight());
    }

    private static int classType(L1PcInstance viewer) {
        return viewer == null ? -1 : viewer.getType();
    }

    private static int writeRules(Rule[][] rules, Phase phase, int itemId, int classType,
                                   ItemPresentOutStream out, boolean numericOnly) {
        final Rule[] entries = rules == null ? null : rules[phase.ordinal()];
        if (entries == null) return 0;
        int bookMetadata = 0;
        for (Rule entry : entries) {
            if ((!numericOnly || entry.isNumeric()) && entry.appliesTo(classType)) {
                entry.action.write(itemId, out);
                bookMetadata |= switch (entry.opcode) {
                    case 7 -> SpellBookItems.DISPLAY_CLASS;
                    case 77 -> SpellBookItems.DISPLAY_STEP;
                    case 79 -> SpellBookItems.DISPLAY_USE_LEVEL;
                    default -> 0;
                };
            }
        }
        return bookMetadata;
    }

    private static TIntObjectHashMap<Rule[][]> loadDefinitions() {
        return ItemScript.load("etc-item-tooltips.txt", "rkern.etc.tooltips", (source, reader) -> {
            final var profiles = new TIntObjectHashMap<EnumMap<Phase, List<Rule>>>();
            ItemScript.readRows(source, reader, row -> addRule(profiles, row));
            final var compiled = new TIntObjectHashMap<Rule[][]>(profiles.size());
            profiles.forEachEntry((id, phases) -> {
                final Rule[][] entries = new Rule[PHASES.length][];
                phases.forEach((phase, rules) -> entries[phase.ordinal()] = rules.toArray(Rule[]::new));
                validateUniqueOpcodes(id, entries);
                compiled.put(id, entries);
                return true;
            });
            return compiled;
        });
    }

    private static void addRule(TIntObjectHashMap<EnumMap<Phase, List<Rule>>> profiles, String[] row) {
        if (row.length < 3) throw new IllegalArgumentException("Expected phase, item IDs and option");
        final Phase phase = Phase.valueOf(row[0]);
        final String[] selector = row[2].split("@", -1);
        if (selector.length > 2) throw new IllegalArgumentException("Invalid option selector " + row[2]);
        final int classType = selector.length == 1 ? -1 : Integer.parseInt(selector[1]);
        if (selector.length == 2 && (classType < 0 || classType > 7)) {
            throw new IllegalArgumentException("Invalid class " + classType);
        }
        final Rule rule = parseRule(classType, selector[0], row);
        for (String entry : row[1].split(",", -1)) {
            final String[] ends = entry.split("\\.\\.", -1);
            if (ends.length > 2) throw new IllegalArgumentException("Invalid item ID range " + entry);
            final int first = Integer.parseInt(ends[0]);
            final int last = ends.length == 1 ? first : Integer.parseInt(ends[1]);
            if (first <= 0 || last < first) {
                throw new IllegalArgumentException("Invalid item ID range " + entry);
            }
            for (long id = first; id <= last; id++) {
                EnumMap<Phase, List<Rule>> phases = profiles.get((int) id);
                if (phases == null) {
                    phases = new EnumMap<>(Phase.class);
                    profiles.put((int) id, phases);
                }
                phases.computeIfAbsent(phase, unused -> new ArrayList<>()).add(rule);
            }
        }
    }

    private static void validateUniqueOpcodes(int itemId, Rule[][] phases) {
        final long[] seen = new long[8 * OPCODE_WORDS_PER_CLASS];
        for (Rule[] rules : phases) {
            if (rules == null) continue;
            for (Rule rule : rules) {
                if (!rule.isNumeric()) continue;
                final int firstClass = rule.classType == -1 ? 0 : rule.classType;
                final int lastClass = rule.classType == -1 ? 7 : rule.classType;
                final long bit = 1L << (rule.opcode & 63);
                for (int type = firstClass; type <= lastClass; type++) {
                    final int index = type * OPCODE_WORDS_PER_CLASS + (rule.opcode >>> 6);
                    if ((seen[index] & bit) != 0) {
                        throw new IllegalArgumentException("Duplicate tooltip opcode " + rule.opcode
                                + " on ETC item " + itemId + " for class " + type);
                    }
                    seen[index] |= bit;
                }
            }
        }
    }

    private static Rule parseRule(int classType, String option, String[] row) {
        if (option.equals("COOKING_DURATION")) {
            ItemScript.requireFields(row, 3);
            return new Rule(classType, ItemPresentOutStream.EFFECT_DURATION_OPCODE,
                    (id, out) -> CookingRegistry.writeItemDuration(out, id));
        }
        ItemScript.requireFields(row, 4);
        final String value = row[3];
        if (option.equals("TEXT")) return new Rule(classType, 0, textAction(value));
        return switch (option) {
            case "EFFECT_DURATION" -> parseEffectDuration(classType, value);
            case "SKILL_DURATION" -> parseSkillDuration(classType, value);
            case "MP_DRAIN" -> parseFlag(classType, 16, value);
            case "HP_DRAIN" -> parseFlag(classType, 34, value);
            case "PROBABILITY_REDUCTION" -> parsePair(classType, 64, value);
            case "POTION_RECOVERY" -> parsePair(classType, 65, value);
            case "PROBABILITY_DAMAGE" -> parsePair(classType, 95, value);
            default -> {
                final NumericOption numeric = NumericOption.valueOf(option);
                yield new Rule(classType, numeric.opcode, numeric.parse(value));
            }
        };
    }

    private static Rule parseEffectDuration(int classType, String value) {
        final Action duration = switch (value) {
            case "${혈맹버프지속시간}분" -> (id, out) -> out.writeEffectDuration(60L * Config.혈맹버프지속시간);
            case "${버서크시간}초" -> (id, out) -> out.writeEffectDuration(Config.버서크시간);
            default -> {
                final int seconds = Integer.parseInt(value);
                if (!ItemPresentOutStream.isEffectDurationValue(seconds)) {
                    throw new IllegalArgumentException("Effect duration must be 1..65535 seconds");
                }
                yield (id, out) -> out.writeEffectDuration(seconds);
            }
        };
        return new Rule(classType, ItemPresentOutStream.EFFECT_DURATION_OPCODE, duration);
    }

    private static Rule parseSkillDuration(int classType, String value) {
        final int skillId = Integer.parseInt(value);
        if (skillId <= 0) throw new IllegalArgumentException("Invalid duration skill " + skillId);
        return new Rule(classType, ItemPresentOutStream.EFFECT_DURATION_OPCODE, (id, out) -> {
            final var skill = CSkillDB.getInstance().getTemplate(skillId);
            if (skill != null) out.writeEffectDuration(skill.getBuffDuration());
        });
    }

    private static Rule parseFlag(int classType, int opcode, String value) {
        if (!value.equals("1")) throw new IllegalArgumentException("Flag opcode " + opcode + " must be 1");
        return new Rule(classType, opcode, (id, out) -> out.writeNativeFlag(opcode));
    }

    private static Rule parsePair(int classType, int opcode, String value) {
        final String[] parts = value.split(",", -1);
        if (parts.length != 2) throw new IllegalArgumentException("Expected two values for opcode " + opcode);
        final int first = Integer.parseInt(parts[0].strip());
        final int second = Integer.parseInt(parts[1].strip());
        if (!ItemPresentOutStream.isNativePairValue(opcode, first, second)) {
            throw new IllegalArgumentException("Invalid pair " + value + " for opcode " + opcode);
        }
        return new Rule(classType, opcode, (id, out) -> out.writeNativePair(opcode, first, second));
    }

    private static Action textAction(String source) {
        final String text = source.replace("\\s", " ");
        if (text.isEmpty()) throw new IllegalArgumentException("Empty tooltip text");
        final var matcher = PLACEHOLDER.matcher(text);
        if (!matcher.find()) {
            if (text.contains("${")) throw new IllegalArgumentException("Invalid tooltip placeholder " + text);
            return (id, out) -> out.writeText(text);
        }

        final List<String> literals = new ArrayList<>();
        final List<Supplier<String>> values = new ArrayList<>();
        int end = 0;
        do {
            final String literal = text.substring(end, matcher.start());
            if (literal.contains("${")) throw new IllegalArgumentException("Invalid tooltip placeholder " + text);
            literals.add(literal);
            values.add(configValue(matcher.group(1)));
            end = matcher.end();
        } while (matcher.find());
        final String suffix = text.substring(end);
        if (suffix.contains("${")) throw new IllegalArgumentException("Invalid tooltip placeholder " + text);

        return (id, out) -> {
            final var rendered = new StringBuilder(text.length());
            for (int i = 0; i < values.size(); i++) {
                rendered.append(literals.get(i)).append(values.get(i).get());
            }
            out.writeText(rendered.append(suffix).toString());
        };
    }

    private static Supplier<String> configValue(String key) {
        return switch (key) {
            case "고급갯수" -> () -> String.valueOf(Config.고급갯수);
            case "데몰리션대기" -> () -> String.valueOf(Config.데몰리션대기);
            case "데몰리션엠피" -> () -> String.valueOf(Config.데몰리션엠피);
            case "리버레이션대기" -> () -> String.valueOf(Config.리버레이션대기);
            case "매스이뮨대기시간" -> () -> String.valueOf(Config.매스이뮨대기시간);
            case "매스이뮨마돌" -> () -> String.valueOf(Config.매스이뮨마돌);
            case "매스이뮨엠피" -> () -> String.valueOf(Config.매스이뮨엠피);
            case "매직실드대기" -> () -> String.valueOf(Config.매직실드대기);
            case "버닝샷대기" -> () -> String.valueOf(Config.버닝샷대기);
            case "버서크대기시간" -> () -> String.valueOf(Config.버서크대기시간);
            case "버서크시간" -> () -> String.valueOf(Config.버서크시간);
            case "비전대기시간" -> () -> String.valueOf(Config.비전대기시간);
            case "비전엠피" -> () -> String.valueOf(Config.비전엠피);
            case "쉐도우대기" -> () -> String.valueOf(Config.쉐도우대기);
            case "악세사리" -> () -> String.valueOf(CEnchantOptionDB.current().setting("악세사리"));
            case "어드밴스대기" -> () -> String.valueOf(Config.어드밴스대기);
            case "어드밴스레벨" -> () -> String.valueOf(Config.어드밴스레벨);
            case "어벤저대기" -> () -> String.valueOf(Config.어벤저대기);
            case "엘븐스트라이크대기" -> () -> String.valueOf(Config.엘븐스트라이크대기);
            case "영웅갯수" -> () -> String.valueOf(Config.영웅갯수);
            case "영웅유물" -> () -> String.valueOf(Config.영웅유물);
            case "이뮨투함블레이드군주피" -> () -> String.valueOf(Config.이뮨투함블레이드군주피);
            case "이뮨투함블레이드기사피" -> () -> String.valueOf(Config.이뮨투함블레이드기사피);
            case "이뮨투함블레이드다엘피" -> () -> String.valueOf(Config.이뮨투함블레이드다엘피);
            case "이뮨투함블레이드대기" -> () -> String.valueOf(Config.이뮨투함블레이드대기);
            case "이뮨투함블레이드레벨" -> () -> String.valueOf(Config.이뮨투함블레이드레벨);
            case "이뮨투함블레이드법사피" -> () -> String.valueOf(Config.이뮨투함블레이드법사피);
            case "이뮨투함블레이드요정피" -> () -> String.valueOf(Config.이뮨투함블레이드요정피);
            case "이뮨투함블레이드용기사피" -> () -> String.valueOf(Config.이뮨투함블레이드용기사피);
            case "이뮨투함블레이드전사피" -> () -> String.valueOf(Config.이뮨투함블레이드전사피);
            case "이뮨투함블레이드환술피" -> () -> String.valueOf(Config.이뮨투함블레이드환술피);
            case "일반갯수" -> () -> String.valueOf(Config.일반갯수);
            case "전설갯수" -> () -> String.valueOf(Config.전설갯수);
            case "포텐셜대기시간" -> () -> String.valueOf(Config.포텐셜대기시간);
            case "프라임대기시간" -> () -> String.valueOf(Config.프라임대기시간);
            case "혈맹버프지속시간" -> () -> String.valueOf(Config.혈맹버프지속시간);
            case "혈맹버프회복" -> () -> String.valueOf(Config.혈맹버프회복);
            case "혈맹포인트최대" -> () -> String.valueOf(Config.혈맹포인트최대);
            case "혈맹포인트최소" -> () -> String.valueOf(Config.혈맹포인트최소);
            case "희귀갯수" -> () -> String.valueOf(Config.희귀갯수);
            default -> throw new IllegalArgumentException("Unknown tooltip config key " + key);
        };
    }
}
