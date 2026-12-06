package l1j.server.server.model.character.skill;

import java.util.Arrays;

import l1j.server.server.model.item.ItemScript;

/** Per-class chances for the skills a transformed Doppelganger can imitate. */
final class DoppelgangerSkillChances {
    // Matches the player class IDs used by CDoppelganger.
    private enum PlayerClass {
        CROWN, KNIGHT, ELF, WIZARD, DARK_ELF, DRAGON_KNIGHT, ILLUSIONIST, WARRIOR
    }

    private final int[] chances;

    private DoppelgangerSkillChances(int[] chances) {
        this.chances = chances;
    }

    static DoppelgangerSkillChances load() {
        return ItemScript.load("doppelganger-skills.txt", "rkern.doppelgangerSkills", (source, reader) -> {
            final PlayerClass[] classes = PlayerClass.values();
            final int[] chances = new int[classes.length];
            Arrays.fill(chances, -1);
            chances[PlayerClass.DARK_ELF.ordinal()] = 0;
            ItemScript.readRows(source, reader, fields -> {
                ItemScript.requireFields(fields, 2);
                final PlayerClass playerClass = PlayerClass.valueOf(fields[0]);
                final int chance = Integer.parseInt(fields[1]);
                if (playerClass == PlayerClass.DARK_ELF || chances[playerClass.ordinal()] >= 0
                        || chance < 0 || chance > 100) {
                    throw new IllegalArgumentException("Invalid or duplicate Doppelganger chance for " + playerClass);
                }
                chances[playerClass.ordinal()] = chance;
            });
            for (PlayerClass playerClass : classes) {
                if (chances[playerClass.ordinal()] < 0) {
                    throw new IllegalStateException(source + " missing Doppelganger chance for " + playerClass);
                }
            }
            return new DoppelgangerSkillChances(chances);
        });
    }

    int forClass(int classType) {
        return classType >= 0 && classType < chances.length ? chances[classType] : 0;
    }
}
