package l1j.server.server.model.character.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.skill.CItemTriggerRecovery;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.inventory.EquipmentEnchantOptions;
import l1j.server.server.model.item.proc.CItemTriggerSkill;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Definition;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Profile;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Snapshot;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Visibility;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

/** Equipment publishes the worn trigger slots. Combat reads them without reading inventory rows. */
public final class CItemTriggerSkills {
    private static final Logger LOG = Logger.getLogger(CItemTriggerSkills.class.getName());
    private static final Comparator<Worn> SLOT_ORDER =
            Comparator.comparingInt(Worn::priority).thenComparingInt(Worn::slot).thenComparingInt(Worn::objectId);
    private static final int SILENT_PROC = -1;
    private static final int SOUND_ID_MASK = 0x00ff_ffff;
    private static final int PUMPKIN_MASK = 1 << Kind.values().length;
    private static final int DEFENSE_MASK = bit(Kind.DAMAGE_REDUCTION);
    private static final int RECOVERY_MASK = bit(Kind.HP_RECOVERY) | bit(Kind.MP_RECOVERY);
    private static final int VALAKAS_BIT = 1;
    private static final int FAFURION_BIT = 4;
    private static final int VALAKAS_IGNORE_SHIFT = 3;

    private record Worn(int itemId, int objectId, int enchant, int definitionIndex,
                        Kind kind, int priority, int slot) {}

    private static final Worn[] NO_WORN = new Worn[0];

    private final Worn[] worn;
    private final Worn[] spellReductions;
    private final Worn divineArmor;
    private final int blessingIndex;
    private final int mask;
    private final int dragonArmorMask;

    private CItemTriggerSkills(Worn[] worn, Worn[] spellReductions, Worn divineArmor,
                               int blessingIndex, int mask, int dragonArmorMask) {
        this.worn = worn;
        this.spellReductions = spellReductions;
        this.divineArmor = divineArmor;
        this.blessingIndex = blessingIndex;
        this.mask = mask;
        this.dragonArmorMask = dragonArmorMask;
    }

    public static CItemTriggerSkills validate(Snapshot catalog, List<L1ItemInstance> armors,
                                              int[] accessorySlots) {
        ArrayList<Worn> entries = null;
        ArrayList<Worn> spellReductions = null;
        Worn divineArmor = null;
        int blessingIndex = -1;
        int mask = 0;
        int dragonArmorMask = 0;
        int valakasArmorIgnore = 0;
        for (int i = 0; i < armors.size(); i++) {
            final L1ItemInstance item = armors.get(i);
            if (!item.isEquipped()) continue;
            final int itemId = item.getItemId();
            final List<Definition> definitions = catalog.definitionsFor(itemId);
            if (definitions.isEmpty()) continue;
            final int dragonArmor = dragonArmorBit(itemId);
            dragonArmorMask |= dragonArmor;
            if (dragonArmor == VALAKAS_BIT) {
                valakasArmorIgnore = Math.max(valakasArmorIgnore,
                        EquipmentEnchantOptions.valakasArmorIgnore(itemId, item.getEnchantLevel()));
            }
            Worn halphas = null;
            int itemBlessingIndex = -1;
            for (int index = 0; index < definitions.size(); index++) {
                final Definition definition = definitions.get(index);
                if (definition.kind() == Kind.HALPHAS_BLESSING) {
                    // Keep the same slot when a live reload changes availability.
                    itemBlessingIndex = index;
                    continue;
                }
                if (!definition.enabled() && dragonArmor == 0) continue;
                final var entry = new Worn(itemId, item.getId(), item.getEnchantLevel(), index,
                        definition.kind(), definition.priority(), orderSlot(item, accessorySlots, i));
                if (definition.kind() == Kind.HALPHAS_DIVINITY) {
                    halphas = entry;
                    continue;
                }
                if (definition.kind() == Kind.SPELL_DAMAGE_REDUCTION) {
                    if (spellReductions == null) spellReductions = new ArrayList<>(1);
                    spellReductions.add(entry);
                    continue;
                }
                if (entries == null) entries = new ArrayList<>();
                entries.add(entry);
                if (definition.kind() != Kind.HP_RECOVERY || dragonArmor != FAFURION_BIT)
                    mask |= bit(definition.kind());
                if (definition.profile() == Profile.PUMPKIN_LEGACY) mask |= PUMPKIN_MASK;
            }
            if (halphas != null && (divineArmor == null || SLOT_ORDER.compare(halphas, divineArmor) < 0)) {
                divineArmor = halphas;
                blessingIndex = itemBlessingIndex;
            }
        }
        dragonArmorMask |= valakasArmorIgnore << VALAKAS_IGNORE_SHIFT;
        if (entries == null && spellReductions == null && divineArmor == null) return null;
        if (entries != null) entries.sort(SLOT_ORDER);
        return new CItemTriggerSkills(entries == null ? NO_WORN : entries.toArray(Worn[]::new),
                spellReductions == null ? NO_WORN : spellReductions.toArray(Worn[]::new),
                divineArmor, blessingIndex, mask, dragonArmorMask);
    }

    public boolean hasHitDeliveryTriggers() {
        return worn.length != 0 || divineArmor != null;
    }

    public Definition divineDefinition(Snapshot catalog) {
        return divineArmor == null ? null : definition(catalog, divineArmor);
    }

    public int divineEnchant() {
        return divineArmor == null ? 0 : divineArmor.enchant();
    }

    public int divineItemObjectId() {
        return divineArmor == null ? 0 : divineArmor.objectId();
    }

    private static int orderSlot(L1ItemInstance item, int[] accessorySlots, int order) {
        if (accessorySlots != null) {
            for (int i = 0; i < accessorySlots.length; i++) {
                if (accessorySlots[i] == item.getId()) return i;
            }
        }
        return 32 + order;
    }

    private static int dragonArmorBit(int itemId) {
        if (isValakasArmorItem(itemId)) return VALAKAS_BIT;
        if (itemId >= 22204 && itemId <= 22207) return 2;
        if (isFafurionArmorItem(itemId)) return FAFURION_BIT;
        return 0;
    }

    public static boolean isValakasArmorItem(int itemId) { return itemId >= 22208 && itemId <= 22211; }

    private static boolean isFafurionArmorItem(int itemId) { return itemId >= 22200 && itemId <= 22203; }

    public boolean hasValakasArmor() { return (dragonArmorMask & VALAKAS_BIT) != 0; }
    public boolean hasLindviorArmor() { return (dragonArmorMask & 2) != 0; }
    public boolean hasFafurionArmor() { return (dragonArmorMask & FAFURION_BIT) != 0; }

    public static int valakasArmorIgnore(L1PcInstance owner) {
        final CItemTriggerSkills active = CCreatureSkillMod.GetItemTriggerSkills(owner);
        return active == null ? 0 : active.dragonArmorMask >>> VALAKAS_IGNORE_SHIFT;
    }

    private static int bit(Kind kind) {
        return 1 << kind.ordinal();
    }

    private static Definition definition(Snapshot catalog, Worn entry) {
        return catalog.definitionsFor(entry.itemId()).get(entry.definitionIndex());
    }

    public static int applySpellDamageReduction(L1PcInstance owner, int skillId, int damage) {
        final CItemTriggerSkills active = CCreatureSkillMod.GetItemTriggerSkills(owner);
        if (active == null || active.spellReductions.length == 0) return damage;
        final Snapshot catalog = CItemTriggerSkill.current();
        int reduction = 0;
        for (Worn entry : active.spellReductions) {
            final Definition definition = definition(catalog, entry);
            final int percent = definition.spellReductionPercent(skillId);
            if (percent > reduction && roll(definition, entry.enchant())) reduction = percent;
        }
        return (int) ((long) damage * (100 - reduction) / 100);
    }

    public static int criticalSound(L1PcInstance owner, Kind kind) {
        final CItemTriggerSkills active = CCreatureSkillMod.GetItemTriggerSkills(owner);
        if (active == null || (active.mask & bit(kind)) == 0) return 0;
        final Snapshot catalog = CItemTriggerSkill.current();
        for (Worn entry : active.worn) {
            if (entry.kind() != kind) continue;
            final Definition definition = definition(catalog, entry);
            if (roll(definition, entry.enchant())) {
                final int sound = sound(definition);
                return sound == 0 ? SILENT_PROC : sound;
            }
        }
        return 0;
    }

    /** Each distinct worn earring can contribute its own flat damage. */
    public static long bonusPhysicalHit(L1PcInstance owner) {
        final CItemTriggerSkills active = CCreatureSkillMod.GetItemTriggerSkills(owner);
        if (active == null || (active.mask & bit(Kind.BONUS_PHYSICAL_DAMAGE)) == 0) return 0L;
        final Snapshot catalog = CItemTriggerSkill.current();
        int amount = 0;
        int sound = 0;
        for (Worn entry : active.worn) {
            if (entry.kind() != Kind.BONUS_PHYSICAL_DAMAGE) continue;
            final Definition definition = definition(catalog, entry);
            if (roll(definition, entry.enchant())) {
                amount += (int) amount(definition, entry.enchant());
                if (sound == 0) sound = sound(definition);
            }
        }
        return packAttackSounds(sound, amount);
    }

    /**
     * Evaluate each worn candidate once. Shield, helmet, earrings and rings
     * use a single strongest reduction, with the first worn slot winning ties.
     */
    public long damageReduction(Snapshot catalog) {
        if ((mask & DEFENSE_MASK) == 0) return 0L;
        int strongest = 0;
        int sound = 0;
        for (Worn entry : worn) {
            if (entry.kind() != Kind.DAMAGE_REDUCTION) continue;
            final Definition definition = definition(catalog, entry);
            if (!roll(definition, entry.enchant())) continue;
            final int amount = (int) amount(definition, entry.enchant());
            if (amount > strongest) {
                strongest = amount;
                sound = sound(definition);
            }
        }
        return packAttackSounds(sound, strongest);
    }

    /** The legacy Pumpkin heal precedes the incoming HP delta. */
    public int triggerLegacyPumpkin(Snapshot catalog, L1PcInstance owner, L1Character attacker) {
        if ((mask & PUMPKIN_MASK) == 0 || GameUtils.isBlessed(owner)) return 0;
        for (Worn entry : worn) {
            if (entry.kind() != Kind.HP_RECOVERY) continue;
            final Definition definition = definition(catalog, entry);
            if (definition.profile() != Profile.PUMPKIN_LEGACY || !roll(definition, entry.enchant())) continue;
            if (CItemTriggerRecovery.ApplyHp(owner, attacker, amount(definition, entry.enchant()), true)) {
                owner.setSkillEffect(L1SkillId.ARMOR_BLESSING, (int) definition.reuseMillis());
                return sound(definition);
            }
        }
        return 0;
    }

    /** Fafurion recovers before the accepted hit reduces HP, clipped at max HP. */
    public int recoverFafurionBeforeDamage(Snapshot catalog, L1PcInstance owner, L1Character attacker) {
        if (!hasFafurionArmor() || owner.getEquipment().getItemTriggerSkills() != this) return 0;
        for (Worn entry : worn) {
            if (entry.kind() != Kind.HP_RECOVERY || !isFafurionArmorItem(entry.itemId())) continue;
            final Definition definition = definition(catalog, entry);
            if (roll(definition, entry.enchant())) {
                CItemTriggerRecovery.ApplyHp(owner, attacker, amount(definition, entry.enchant()), false);
                return sound(definition);
            }
        }
        return 0;
    }

    /** Low word holds the changed vitals; high word holds the configured recovery effect. */
    public long recoverHalphasBlessing(Snapshot catalog, L1PcInstance owner, L1Character attacker) {
        if (blessingIndex < 0 || owner.getEquipment().getItemTriggerSkills() != this
                || (owner.getCurrentHp() >= owner.getMaxHp() && owner.getCurrentMp() >= owner.getMaxMp())) {
            return 0L;
        }
        final Definition trigger = catalog.definitionsFor(divineArmor.itemId()).get(blessingIndex);
        final var blessing = trigger.blessing();
        if (blessing == null) return 0L;
        final long reuse = blessing.reuseMillis();
        if (reuse != 0 && !owner.getEquipment().isHalphasBlessingReuseReady(System.nanoTime())) return 0L;
        final int enchant = divineArmor.enchant();
        if (!roll(trigger, enchant)) return 0L;

        final int hp = inclusiveAmount(blessing.minHp(enchant), blessing.maxHp(enchant));
        final int mp = inclusiveAmount(blessing.minMp(enchant), blessing.maxMp(enchant));
        final int changed = CItemTriggerRecovery.ApplyHalphasBlessing(owner, attacker, hp, mp);
        if (changed == 0) return 0L;
        if (reuse != 0) owner.getEquipment().startHalphasBlessingReuse(System.nanoTime(), reuse);
        final int gfx = blessing.effectId(enchant);
        final int effect = changed < 0 || gfx == 0 ? 0 : gfx | (blessing.visibility().ordinal() << 24);
        return ((long) effect << 32) | Integer.toUnsignedLong(changed);
    }

    private static int inclusiveAmount(int min, int max) {
        return min == max ? min : GameRandom.nextInt(min, max + 1);
    }

    /** Called by the victim's controller after a committed hit leaves it alive. */
    public void recover(Snapshot catalog, L1PcInstance owner, L1Character attacker) {
        if ((mask & RECOVERY_MASK) == 0) return;
        for (Worn entry : worn) {
            if (entry.kind() != Kind.HP_RECOVERY && entry.kind() != Kind.MP_RECOVERY) continue;
            if (entry.kind() == Kind.HP_RECOVERY && isFafurionArmorItem(entry.itemId())) continue;
            if (owner.isDead() || owner.getCurrentHp() <= 0) return;
            final Definition definition = definition(catalog, entry);
            if (definition.profile() == Profile.PUMPKIN_LEGACY) continue;
            final boolean mp = entry.kind() == Kind.MP_RECOVERY;
            final boolean hasReuse = mp && definition.reuseMillis() > 0;
            final long now = hasReuse ? System.nanoTime() : 0L;
            if (mp && (owner.getCurrentMp() >= owner.getMaxMp()
                    || (hasReuse && !owner.getEquipment().isLindviorReuseReady(now)))) continue;
            if (!roll(definition, entry.enchant())) continue;
            final double amount = amount(definition, entry.enchant());
            final boolean applied = mp
                    ? CItemTriggerRecovery.ApplyMp(owner, (int) amount)
                    : CItemTriggerRecovery.ApplyHp(owner, attacker, amount, false);
            if (applied) {
                if (hasReuse) {
                    owner.getEquipment().startLindviorReuse(now, definition.reuseMillis());
                }
                playSound(owner, sound(definition));
            }
        }
    }

    private static boolean roll(Definition definition, int enchant) {
        if (!definition.enabled()) return false;
        final int chance = definition.chanceBasisPoints(enchant);
        return chance >= 10_000 || (chance > 0 && GameRandom.nextInt(10_000) < chance);
    }

    private static double amount(Definition definition, int enchant) {
        final var range = definition.amount(enchant);
        if (range.min() == range.max()) return range.min();
        final int end = range.maximumInclusive() ? range.max() + 1 : range.max();
        final int rolled = GameRandom.nextInt(range.min(), end);
        return definition.scaleAmount(rolled, enchant);
    }

    private static int sound(Definition definition) {
        return definition.effectId() == 0 ? 0
                : definition.effectId() | (definition.visibility().ordinal() << 24);
    }

    public static long packAttackSounds(int criticalSound, int accessorySound) {
        return ((long) criticalSound << 32) | Integer.toUnsignedLong(accessorySound);
    }

    // Three packet sounds fit in the existing damage event word.
    private static final int COMPACT_SOUND_BITS = 19;
    private static final int COMPACT_SOUND_MASK = (1 << COMPACT_SOUND_BITS) - 1;
    private static final long THREE_SOUNDS = 1L << 60;

    public static long withWeaponMagicSound(long sounds, int weaponMagicSound) {
        if (weaponMagicSound <= 0) return sounds;
        return THREE_SOUNDS
                | compactSound((int) (sounds >>> 32))
                | ((long) compactSound((int) sounds) << COMPACT_SOUND_BITS)
                | ((long) compactSound(weaponMagicSound) << (COMPACT_SOUND_BITS * 2));
    }

    private static int compactSound(int sound) {
        return sound <= 0 ? 0 : (sound & 0xffff) | ((sound >>> 24) << 16);
    }

    public static void playAttackSounds(L1PcInstance owner, long sounds) {
        if ((sounds >>> 60) == (THREE_SOUNDS >>> 60)) {
            for (int shift = 0; shift < COMPACT_SOUND_BITS * 3; shift += COMPACT_SOUND_BITS) {
                final int sound = (int) (sounds >>> shift) & COMPACT_SOUND_MASK;
                playSound(owner, (sound & 0xffff) | ((sound >>> 16) << 24));
            }
        } else {
            playSound(owner, (int) (sounds >>> 32));
            playSound(owner, (int) sounds);
        }
    }

    public static void playSound(L1PcInstance owner, int sound) {
        if (sound <= 0 || owner.isLogoutStarted()) return;
        final int gfx = sound & SOUND_ID_MASK;
        final int visibility = sound >>> 24;
        try {
            if (visibility == Visibility.SELF.ordinal()) SC_SkillSound.send(owner, owner.getId(), gfx);
            else if (visibility == Visibility.BROADCAST.ordinal()) SC_SkillSound.broadcast(owner, owner.getId(), gfx);
            else if (visibility == Visibility.SELF_AND_BROADCAST.ordinal())
                SC_SkillSound.sendAndBroadcast(owner, owner.getId(), gfx);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Armor trigger sound failed for " + owner.getId(), failure);
        }
    }
}
