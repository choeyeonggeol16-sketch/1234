package l1j.server.server.model.npc.ai;

import java.sql.SQLException;
import java.util.HashSet;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.npc.ai.CNpcSpecialAction.AIClass;

/** Class-level NPC scripts. Only the loader can edit a not-yet-published table. */
public final class CNPCAIManager {
    static final int ANCIENT_GUARDIAN = 707026;
    private static final CReloadableNPCEventHandler EVENTS = new CReloadableNPCEventHandler(new CNPCAIManager());

    private final TIntObjectHashMap<CNpcSpecialAction> classes = new TIntObjectHashMap<>(8);
    private final TIntObjectHashMap<CAIParameter> parameters = new TIntObjectHashMap<>(0);
    private long possibleIds;

    static CAIParameter GetAIParameter(CNPC npc) {
        final var current = EVENTS.InterlockedGetEventHandler();
        if (current.parameters.isEmpty()) return CAIParameter.DEFAULT;
        final var template = npc.getNpcTemplate();
        if (template == null) return CAIParameter.DEFAULT;
        final var profile = current.parameters.get(template.get_npcId());
        return profile != null ? profile : CAIParameter.DEFAULT;
    }

    // Preserve built-in behaviour for tools and before script bootstrapping.
    private CNPCAIManager() {
        final var ship = new CNpcSpecialAction(AIClass.MoveShip, 0, -10, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        AddClass(91234, ship);
        AddClass(91236, ship);
        AddClass(91237, ship);
        AddClass(5095, new CNpcSpecialAction(AIClass.SandStorm, 0, 0, 2, 30, 0, 0, 0, 0, 0, 0, 0));
        AddClass(7210040, new CNpcSpecialAction(AIClass.FieldTrap, 0, 0, 2, 0, 0, 0, 0, 40, 60, 70, 80));
        AddClass(ANCIENT_GUARDIAN, new CNpcSpecialAction(AIClass.AncientGuardian, 0, 0, 0, 0, 90, 4, 200, 0, 0, 0, 0));
    }

    CNpcSpecialAction FindClass(int npcId) {
        // Most NPCs have no special action. Colliding IDs are checked in full.
        return (possibleIds & (1L << (npcId & 63))) == 0 ? null : classes.get(npcId);
    }

    private void AddClass(int npcId, CNpcSpecialAction action) {
        if (classes.putIfAbsent(npcId, action) != null)
            throw new IllegalArgumentException("Duplicate NPC AI " + npcId);
        possibleIds |= 1L << (npcId & 63);
    }

    private void ReplaceClass(int npcId, CNpcSpecialAction action) {
        if (classes.get(npcId).aiClass() != action.aiClass())
            throw new IllegalArgumentException("Unexpected NPC AI class for " + npcId);
        classes.put(npcId, action);
    }

    static boolean HandleEvent(CNPC npc, CNpcSpecialAction.Event event) {
        return EVENTS.InterlockedHandleEvent(npc, event);
    }

    /** All stock rows are required. A partial file never disables another script. */
    public static synchronized int LoadNPCAI() {
        final CNPCAIManager staged = new CNPCAIManager();
        final var seen = new HashSet<Integer>();
        final var templates = CObjectDB.LoadNPC();
        int npcId = 0;
        try (var rows = CDefinitionScript.open("npc_ai")) {
            while (rows.next()) {
                npcId = Number(rows, "npcid");
                final var template = templates.getTemplate(npcId);
                if (npcId <= 0 || template == null || !seen.add(npcId))
                    throw new IllegalArgumentException("Unknown or duplicate NPC");
                final var action = new CNpcSpecialAction(AIClass.valueOf(rows.getString("ai_class")),
                        Number(rows, "dx"), Number(rows, "dy"), Number(rows, "range"), Number(rows, "scatter"),
                        Number(rows, "hp_percent"), Number(rows, "wake_action"), Number(rows, "wait_ms"),
                        Number(rows, "cut1"), Number(rows, "cut2"), Number(rows, "cut3"), Number(rows, "cut4"));
                if (action.aiClass() == AIClass.AncientGuardian && npcId != ANCIENT_GUARDIAN)
                    throw new IllegalArgumentException("Guardian state needs its original NPC");
                final boolean merchant = action.aiClass() == AIClass.SandStorm || action.aiClass() == AIClass.FieldTrap;
                final int expected = CObjectDB.ResolveNPCType(merchant ? "CShopKeeper" : "CMonster");
                if (template.getCreationType() != expected)
                    throw new IllegalArgumentException("Incompatible NPC type " + template.getImpl());
                if (staged.FindClass(npcId) == null) staged.AddClass(npcId, action);
                else staged.ReplaceClass(npcId, action);
            }
            if (seen.size() != staged.classes.size())
                throw new IllegalArgumentException("Missing built-in NPC AI definition");
        } catch (SQLException | RuntimeException invalid) {
            throw new IllegalStateException("npc_ai.tsv NPC " + npcId + " - " + invalid.getMessage(), invalid);
        }
        // Publish both tables together. A malformed profile leaves both old tables active.
        CAIParameter.loadInto(staged.parameters, templates);
        EVENTS.InterlockedSetEventHandler(staged);
        return staged.classes.size();
    }

    // Rows.getInt permits missing and fractional numeric fields in legacy tables.
    private static int Number(CDefinitionScript.Rows rows, String column) throws SQLException {
        try {
            return Integer.parseInt(rows.getString(column));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid integer for " + column, invalid);
        }
    }
}
