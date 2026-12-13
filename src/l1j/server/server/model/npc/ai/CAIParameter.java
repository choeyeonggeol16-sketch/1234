package l1j.server.server.model.npc.ai;

import java.nio.file.Files;
import java.nio.file.Path;
import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.ItemScript;

/** Immutable tuning shared by queues of the same NPC class. A reload affects new queues only. */
record CAIParameter(float attackDecay, float attackBoost, float skillDecay,
        float sightAttack, float attackedScale, float clanAttackedScale) {
    static final CAIParameter DEFAULT = new CAIParameter(6.6f, 300f, 66000f, 200f, 2000f, 600f);
    private static final String FILE = "npc_ai_param.tsv";
    private static final String PROPERTY = "rkern.npc_ai_param";
    private static final String HEADER = "npcid\tattack_decay\tattack_boost\tskill_decay\tsight_attack\tattacked_scale\tclan_attacked_scale";

    CAIParameter {
        // The blocked-target floor must still beat the ordinary walk priority.
        if (!(sightAttack > CDesirePQ.MOVE_AROUND_VALUE))
            throw new IllegalArgumentException("sight_attack must exceed move-around priority");
    }

    static void loadInto(TIntObjectHashMap<CAIParameter> profiles, CObjectDB.NpcData templates) {
        // Installations predating this optional script retain the stock profile.
        if (System.getProperty(PROPERTY) == null && Files.notExists(Path.of("script", FILE))
                && Files.notExists(Path.of("src", "script", FILE))
                && Files.notExists(Path.of("rkern", "src", "script", FILE))
                && CAIParameter.class.getResource("/script/" + FILE) == null) return;
        ItemScript.load(FILE, PROPERTY, (source, reader) -> {
            String header = reader.readLine();
            if (header != null && header.startsWith("\uFEFF")) header = header.substring(1);
            if (!HEADER.equals(header)) throw new IllegalArgumentException(source + " expected " + HEADER);
            ItemScript.readRows(source + " (after header)", reader, row -> {
                ItemScript.requireFields(row, 7);
                int id = Integer.parseInt(row[0]);
                if (id <= 0 || !CObjectDB.CreatesMonster(templates.getTemplate(id)))
                    throw new IllegalArgumentException("Expected a monster NPC " + id);
                var profile = new CAIParameter(value(row[1], DEFAULT.attackDecay),
                        value(row[2], DEFAULT.attackBoost), value(row[3], DEFAULT.skillDecay),
                        value(row[4], DEFAULT.sightAttack), value(row[5], DEFAULT.attackedScale),
                        value(row[6], DEFAULT.clanAttackedScale));
                if (profiles.putIfAbsent(id, profile.equals(DEFAULT) ? DEFAULT : profile) != null)
                    throw new IllegalArgumentException("Duplicate NPC " + id);
            });
            return profiles;
        });
    }

    private static float value(String text, float fallback) {
        if (text.equals("*")) return fallback;
        float value = Float.parseFloat(text);
        if (!Float.isFinite(value) || value < 0 || value > CDesirePQ.MAX_DESIRE_VALUE)
            throw new IllegalArgumentException("Invalid AI value " + text);
        return value;
    }
}
