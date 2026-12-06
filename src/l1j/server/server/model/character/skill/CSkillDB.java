package l1j.server.server.model.character.skill;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.HealFormula;
import l1j.server.server.model.character.skill.acquire.CSkillAcquireDB;
import l1j.server.server.model.npc.CTripleArrowArcher;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.eKind;

/** Immutable skill metadata, combat scripts and acquisition index published as one snapshot. */
public final class CSkillDB {
    private static final Logger LOG = Logger.getLogger(CSkillDB.class.getName());
    private static final String METADATA = """
            SELECT skill_id, name, skill_level, skill_number, mpConsume, hpConsume, itemConsumeId,
                itemConsumeCount, reuseDelay, buffDuration, target, target_to, type, lawful, ranged,
                area, through, id, nameid, action_id, action_id2, action_id3, castgfx, castgfx2,
                castgfx3, sysmsgID_happen, sysmsgID_stop, sysmsgID_fail
            """;

    private final TIntObjectHashMap<L1Skills> skills;
    private final CSkillAcquireDB acquisition;
    private final MagicBalance magicBalance;
    private final CMagicProbability.Catalog probability;
    private final HealFormula.Catalog healing;
    private final SkillTraitProbability.Catalog traits;
    private final CNpcSkillDB npcSkills;
    private final CTripleArrowArcher.ChanceCatalog npcTripleArrows;
    private final DoppelgangerSkillChances doppelgangerChances;

    private CSkillDB(TIntObjectHashMap<L1Skills> skills, Connection con, MagicBalance magicBalance,
            CMagicProbability.Catalog probability, HealFormula.Catalog healing, SkillTraitProbability.Catalog traits,
            CNpcSkillDB npcSkills, CTripleArrowArcher.ChanceCatalog npcTripleArrows,
            DoppelgangerSkillChances doppelgangerChances) throws SQLException {
        this.skills = skills;
        this.magicBalance = magicBalance;
        this.probability = probability;
        this.healing = healing;
        this.traits = traits;
        this.npcSkills = npcSkills;
        this.npcTripleArrows = npcTripleArrows;
        this.doppelgangerChances = doppelgangerChances;
        this.acquisition = new CSkillAcquireDB(this, con);
    }

    private static final class Holder {
        private static volatile CSkillDB instance = load();
    }

    public static CSkillDB getInstance() {
        return Holder.instance;
    }

    public static synchronized boolean reload() {
        CSkillDB current = Holder.instance;
        try {
            Holder.instance = load();
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.SEVERE, "Skill reload failed; retaining " + current.skills.size() + " definitions", failure);
            return false;
        }
    }

    private static CSkillDB load() {
        final var numbers = MagicSkillNumbers.loadCatalog();
        final var balance = MagicBalance.load();
        final var probability = CMagicProbability.loadCatalog();
        final var healing = HealFormula.loadCatalog();
        final var traits = SkillTraitProbability.loadCatalog();
        final var npcActions = NpcMagicActions.loadCatalog();
        final var npcTripleArrows = CTripleArrowArcher.loadTripleArrowChances();
        final var doppelgangerChances = DoppelgangerSkillChances.load();
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            final var definitions = loadTemplates(con, METADATA + "FROM skills", numbers, healing, 1024);
            if (definitions.isEmpty()) throw new SQLException("Empty skill definitions");
            final var dedicated = loadTemplates(con, METADATA + "FROM npc_skills", numbers, healing, 32);
            final var npcSkills = new CNpcSkillDB(con, dedicated, npcActions, definitions);
            return new CSkillDB(definitions, con, balance, probability, healing, traits, npcSkills,
                    npcTripleArrows, doppelgangerChances);
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not load skill definitions", failure);
        }
    }

    private static TIntObjectHashMap<L1Skills> loadTemplates(Connection con, String sql,
            TIntObjectHashMap<MagicSkillNumbers> numbers, HealFormula.Catalog healing, int capacity)
            throws SQLException {
        final var definitions = new TIntObjectHashMap<L1Skills>(capacity);
        try (PreparedStatement query = con.prepareStatement(sql); ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                final int id = rows.getInt("skill_id");
                final MagicSkillNumbers numeric = numbers.get(id);
                if (numeric == null) throw new SQLException("Missing script values for skill " + id);
                final L1Skills skill = new L1Skills(rows, numeric);
                if (skill.getType() == L1Skills.TYPE_ATTACK && numeric.damageDiceCount() > 0
                        && numeric.damageDice() == 0) {
                    throw new SQLException("Attack skill " + id + " has dice count without sides");
                }
                if (skill.getType() == L1Skills.TYPE_HEAL && !healing.supports(id)) {
                    throw new SQLException("Missing healing definition for skill " + id);
                }
                if (id <= 0 || skill.getName() == null || definitions.putIfAbsent(id, skill) != null) {
                    throw new SQLException("Invalid or duplicate skill definition: " + id);
                }
            }
        }
        return definitions;
    }

    public L1Skills getTemplate(int skillId) {
        return skills.get(skillId);
    }

    public L1Skills getNpcTemplate(int skillId) {
        final L1Skills dedicated = npcSkills.getTemplate(skillId);
        return dedicated != null ? dedicated : skills.get(skillId);
    }

    public CSkillAcquireDB acquireDB() {
        return acquisition;
    }

    public MagicBalance magicBalance() {
        return magicBalance;
    }

    public CMagicProbability.Catalog probability() {
        return probability;
    }

    public HealFormula.Catalog healing() {
        return healing;
    }

    public SkillTraitProbability.Catalog traits() {
        return traits;
    }

    public eKind npcTrait(int skillId) {
        return npcSkills.trait(skillId);
    }

    public int npcTripleArrowChance(int npcId) {
        return npcTripleArrows.chancePercent(npcId);
    }

    public int doppelgangerSkillChance(int classType) {
        return doppelgangerChances.forClass(classType);
    }

    /** Negative identifies an action that cannot be executed. */
    public int npcMagicLeverage(int npcId, int action, int skillId) {
        return npcSkills.leverage(npcId, action, skillId);
    }
}
