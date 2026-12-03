package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.L1SkillId.FAUST_SPIRIT_SHOCK_STUN;
import static l1j.server.server.model.character.skill.L1SkillId.MOB_RANGE_STUN_ALT_19;
import static l1j.server.server.model.character.skill.L1SkillId.MOB_TIKAL_RANGE_STUN;
import static l1j.server.server.model.character.skill.L1SkillId.Mob_RANGESTUN_30;
import static l1j.server.server.model.character.skill.L1SkillId.PONOS_SHOCK_STUN;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Logger;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.eKind;

/** NPC spell metadata and action bindings in the published skill snapshot. */
final class CNpcSkillDB {
    private static final Logger LOG = Logger.getLogger(CNpcSkillDB.class.getName());
    private final TIntObjectHashMap<L1Skills> dedicated;
    private final NpcMagicActions actions;
    private final TIntObjectHashMap<eKind> traits;

    CNpcSkillDB(Connection con, TIntObjectHashMap<L1Skills> dedicated, NpcMagicActions actions,
            TIntObjectHashMap<L1Skills> shared) throws SQLException {
        this.dedicated = dedicated;
        this.actions = actions;
        this.traits = ItemScript.load("npc-skill-traits.txt", "rkern.skill.npcTraits.path", (source, reader) -> {
            final var result = new TIntObjectHashMap<eKind>();
            ItemScript.readRows(source, reader, row -> {
                ItemScript.requireFields(row, 2);
                final int id = Integer.parseInt(row[0]);
                final L1Skills skill = dedicated.get(id);
                if (skill == null || skill.getType() != L1Skills.TYPE_PROBABILITY) {
                    throw new IllegalArgumentException("Missing NPC probability metadata for trait skill " + id);
                }
                if (result.putIfAbsent(id, eKind.valueOf(row[1])) != null) {
                    throw new IllegalArgumentException("Duplicate NPC trait skill " + id);
                }
            });
            for (int id : new int[] {MOB_TIKAL_RANGE_STUN, MOB_RANGE_STUN_ALT_19, Mob_RANGESTUN_30,
                    PONOS_SHOCK_STUN, FAUST_SPIRIT_SHOCK_STUN}) {
                if (result.get(id) != eKind.ABILITY || dedicated.get(id).getBuffDuration() <= 0) {
                    throw new IllegalStateException(source + ": expected an ability stun with duration for " + id);
                }
            }
            return result;
        });
        validateActions(con, shared);
    }

    L1Skills getTemplate(int id) {
        return dedicated.get(id);
    }

    eKind trait(int id) {
        return traits.get(id);
    }

    int leverage(int npcId, int action, int skillId) {
        return actions.leverage(npcId, action, skillId);
    }

    private void validateActions(Connection con, TIntObjectHashMap<L1Skills> shared) throws SQLException {
        try (PreparedStatement query = con.prepareStatement("SELECT mobid, actNo, SkillId FROM mobskill "
                + "WHERE type = 2 AND SkillId > 0"); ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                final int npcId = rows.getInt("mobid");
                final int action = rows.getInt("actNo");
                final int skillId = rows.getInt("SkillId");
                final String slot = npcId + "/" + action + " skill " + skillId;
                if (actions.isDisabled(npcId, action, skillId)) {
                    LOG.fine("NPC magic action disabled in the script: " + slot);
                    continue;
                }
                if (actions.leverage(npcId, action, skillId) < 0) {
                    throw new SQLException("Missing or mismatched NPC magic action " + slot);
                }
                if (dedicated.get(skillId) == null
                        && (actions.requiresNpcDefinition(npcId, action, skillId) || shared.get(skillId) == null)) {
                    throw new SQLException("Missing NPC magic metadata for action " + slot);
                }
            }
        }
    }
}
