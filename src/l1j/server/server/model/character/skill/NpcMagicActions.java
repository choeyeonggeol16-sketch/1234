package l1j.server.server.model.character.skill;

import gnu.trove.map.hash.TLongLongHashMap;
import l1j.server.server.model.item.ItemScript;

/** Script-owned leverage and admission for NPC magic action slots. */
final class NpcMagicActions {
    private static final int DEDICATED = 1 << 16;
    private static final int INVALID = -1;
    private static final int DISABLED = -2;
    private final TLongLongHashMap actions;

    private NpcMagicActions(TLongLongHashMap actions) {
        this.actions = actions;
    }

    static NpcMagicActions loadCatalog() {
        return ItemScript.load("npc-magic-actions.txt", "rkern.skill.npcActions.path", (source, reader) -> {
            final var result = new TLongLongHashMap(1024);
            ItemScript.readRows(source, reader, row -> {
                if (row.length != 4 && row.length != 5) {
                    throw new IllegalArgumentException("Expected NPC, action, skill, leverage and optional mode");
                }
                final int npcId = Integer.parseInt(row[0]);
                final int action = Integer.parseInt(row[1]);
                final int skillId = Integer.parseInt(row[2]);
                final int leverage = Integer.parseInt(row[3]);
                if (npcId <= 0 || action < 0 || skillId <= 0
                        || leverage < 0 || leverage > 1_000) {
                    throw new IllegalArgumentException("Invalid NPC magic action " + npcId + "/" + action);
                }
                final int binding = row.length == 4 ? leverage : switch (row[4]) {
                    case "npc" -> leverage | DEDICATED;
                    case "disabled" -> DISABLED;
                    default -> throw new IllegalArgumentException("Unknown NPC action mode " + row[4]);
                };
                if (result.putIfAbsent(key(npcId, action), key(skillId, binding)) != 0) {
                    throw new IllegalArgumentException("Duplicate NPC magic action " + npcId + "/" + action);
                }
            });
            if (result.isEmpty()) throw new IllegalStateException(source + ": no NPC magic actions");
            return new NpcMagicActions(result);
        });
    }

    int leverage(int npcId, int action, int skillId) {
        final int binding = binding(npcId, action, skillId);
        return binding < 0 ? binding : binding & ~DEDICATED;
    }

    private int binding(int npcId, int action, int skillId) {
        if (skillId <= 0) return INVALID;
        final long packed = actions.get(key(npcId, action));
        return (int) (packed >>> Integer.SIZE) == skillId ? (int) packed : INVALID;
    }

    boolean isDisabled(int npcId, int action, int skillId) {
        return binding(npcId, action, skillId) == DISABLED;
    }

    boolean requiresNpcDefinition(int npcId, int action, int skillId) {
        final int binding = binding(npcId, action, skillId);
        return binding >= 0 && (binding & DEDICATED) != 0;
    }

    private static long key(int id, int subId) {
        return ((long) id << Integer.SIZE) | Integer.toUnsignedLong(subId);
    }
}
