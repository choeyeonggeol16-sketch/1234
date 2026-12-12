package l1j.server.server.model.network.core.cs.packet;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.model.quest.CQuestSystem.ScriptStep;
import l1j.server.server.shared.GameRandom;

/** NPC command lookup and the existing quest receipt for configured dialogue actions. */
public final class NpcQuestScriptActions {
    private static final Logger LOG = Logger.getLogger(NpcQuestScriptActions.class.getName());
    private static final String HEADER =
            "npc\tcommand\ttype\tquest\tfrom\tnext\tchecks\tcosts\treward\tsuccess\tfailure\tmessage";
    private static volatile Int2ObjectOpenHashMap<Rule[]> current;

    private NpcQuestScriptActions() {}

    private enum Operation { PAGE, STEP, GRANT, EXCHANGE, DEBIT, CHEST }
    private enum Message { DEFAULT, QUIET, REQUIRED }
    private record ItemAmount(int id, int count) {}
    private record ItemCheck(ItemAmount item, boolean present) {}

    private record Rule(String command, Operation operation, int questId, int[] steps,
            int nextFirst, int nextLast, ScriptStep[] checks, ItemCheck[] itemChecks,
            ItemAmount[] costs, ItemAmount reward, String success, String failure, Message message) {
        boolean permitted(L1PcInstance pc, int step) {
            if (steps.length != 0 && Arrays.binarySearch(steps, step) < 0) return false;
            for (ScriptStep check : checks) {
                if (pc.getQuest().get_step(check.questId()) != check.expectedStep()) return false;
            }
            for (ItemCheck check : itemChecks) {
                if (pc.getInventory().HaveItemByClassId(check.item().id(), check.item().count()) != check.present())
                    return false;
            }
            return true;
        }
    }

    public static synchronized void initialize() {
        if (current == null) current = read();
    }

    public static synchronized boolean reload() {
        try {
            current = read();
            return true;
        } catch (RuntimeException invalid) {
            LOG.log(Level.WARNING, "Cannot load NPC quest actions", invalid);
            return false;
        }
    }

    private static Int2ObjectOpenHashMap<Rule[]> table() {
        var snapshot = current;
        if (snapshot != null) return snapshot;
        initialize();
        return current;
    }

    static boolean handle(L1PcInstance pc, CWorldObject object, int objectId, String command, int templateId) {
        if (!(object instanceof L1NpcInstance npc) || npc.getId() != objectId || npc.getNpcId() != templateId)
            return false;
        final Rule[] rules = table().get(templateId);
        if (rules == null) return false;
        for (Rule rule : rules) {
            if (!rule.command().equalsIgnoreCase(command)) continue;
            final int step = rule.questId() == 0 ? 0 : pc.getQuest().get_step(rule.questId());
            if (!rule.permitted(pc, step)) {
                if (rule.message() == Message.REQUIRED && pc.getNetConnection() != null)
                    SC_SystemMessage.send(pc, "퀘스트 진행 상태를 변경할 수 없습니다.");
                reply(pc, objectId, rule.failure());
            } else if (rule.operation() == Operation.PAGE) {
                reply(pc, objectId, rule.success());
            } else if (rule.operation() == Operation.STEP) {
                NpcQuestTransactions.requestQuestPage(pc, npc, objectId, rule.questId(), step,
                        rule.nextFirst(), rule.checks(), rule.success());
            } else {
                receipt(pc, npc, rule, step);
            }
            return true;
        }
        return false;
    }

    private static void receipt(L1PcInstance pc, L1NpcInstance npc, Rule rule, int expectedStep) {
        final int objectId = npc.getId();
        try (var tx = L1InventoryTransaction.begin(pc, rule.questId())) {
            if (pc.getQuest().get_step(rule.questId()) != expectedStep || !rule.permitted(pc, expectedStep)) {
                reply(pc, objectId, rule.failure());
                return;
            }
            for (ItemAmount cost : rule.costs()) {
                if (tx.debit(cost.id(), cost.count())) continue;
                if (rule.operation() == Operation.CHEST) {
                    SC_ServerMessage.send(pc, 337, CObjectDB.GetItem(cost.id()).getName());
                    reply(pc, objectId, rule.success());
                } else {
                    reply(pc, objectId, rule.failure());
                }
                return;
            }
            final L1ItemInstance reward = rule.reward() == null ? null
                    : tx.grant(rule.reward().id(), rule.reward().count());
            if (rule.reward() != null && reward == null) {
                switch (rule.operation()) {
                    case GRANT -> SC_SystemMessage.send(pc, "퀘스트 아이템을 수령할 수 없습니다.");
                    case CHEST -> SC_SystemMessage.send(pc, "보상 아이템을 지급할 수 없습니다.");
                    default -> reply(pc, objectId, rule.failure());
                }
                return;
            }
            final int next = rule.nextFirst() == rule.nextLast() ? rule.nextFirst()
                    : rule.nextFirst() + GameRandom.nextInt(rule.nextLast() - rule.nextFirst() + 1);
            final String npcName = npc.getNpcTemplate().get_name();
            CQuestSystem.StageScriptSteps(tx, pc.getId(), rule.questId(), expectedStep, next, rule.checks());
            tx.onFailure(() -> failedReceipt(pc, objectId, rule, true));
            tx.commitAfterInventoryRelease(
                    () -> pc.getQuest().applyCommittedScriptSteps(rule.questId(), next, rule.checks()), () -> {
                        if (reward != null) SC_ServerMessage.send(pc, 143, npcName, reward.getItem().getName());
                        reply(pc, objectId, rule.success());
                    });
        } catch (RuntimeException failure) {
            failedReceipt(pc, objectId, rule, false);
        }
    }

    private static void failedReceipt(L1PcInstance pc, int objectId, Rule rule, boolean persistence) {
        switch (rule.operation()) {
            case GRANT -> {
                SC_SystemMessage.send(pc, persistence ? "퀘스트 아이템 지급이 확정되지 않았습니다."
                        : "퀘스트 아이템 지급을 진행할 수 없습니다.");
                return;
            }
            case CHEST -> SC_SystemMessage.send(pc, persistence ? "보물지도 교환이 확정되지 않았습니다."
                    : "보물지도 교환을 진행할 수 없습니다.");
            case EXCHANGE -> {
                if (rule.message() == Message.DEFAULT)
                    SC_SystemMessage.send(pc, persistence ? "퀘스트 아이템 거래가 확정되지 않았습니다."
                            : "퀘스트 아이템 거래를 진행할 수 없습니다.");
            }
            default -> { }
        }
        reply(pc, objectId, rule.failure());
    }

    private static void reply(L1PcInstance pc, int objectId, String page) {
        if (page != null) SC_NPCTalkReturn.send(pc, objectId, page);
    }

    private static Int2ObjectOpenHashMap<Rule[]> read() {
        return ItemScript.load("npc-quest-actions.tsv", "rkern.npcQuestActions", NpcQuestScriptActions::parse);
    }

    private static Int2ObjectOpenHashMap<Rule[]> parse(String source, BufferedReader in) throws IOException {
        var grouped = new Int2ObjectOpenHashMap<List<Rule>>();
        boolean header = false;
        String line;
        int number = 0;
        while ((line = in.readLine()) != null) {
            number++;
            if (number == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            try {
                if (!header) {
                    require(HEADER.equals(line), "wrong columns");
                    header = true;
                    continue;
                }
                final String[] fields = line.split("\t", -1);
                ItemScript.requireFields(fields, 12);
                final int npc = positive(fields[0]);
                require(CObjectDB.GetNPC(npc) != null, "unknown NPC " + npc);
                final Rule rule = parseRule(fields);
                List<Rule> rules = grouped.computeIfAbsent(npc, ignored -> new ArrayList<>());
                require(rules.stream().noneMatch(row -> row.command().equalsIgnoreCase(rule.command())),
                        "duplicate NPC command " + rule.command());
                rules.add(rule);
            } catch (IllegalArgumentException invalid) {
                throw new IOException(source + ":" + number + " " + invalid.getMessage(), invalid);
            }
        }
        if (grouped.isEmpty()) throw new IOException(source + ": no quest actions");
        var result = new Int2ObjectOpenHashMap<Rule[]>(grouped.size());
        for (var entry : grouped.int2ObjectEntrySet()) result.put(entry.getIntKey(), entry.getValue().toArray(Rule[]::new));
        return result;
    }

    private static Rule parseRule(String[] fields) {
        final String command = fields[1];
        require(command.matches("[A-Za-z0-9_. -]{1,48}") && !command.isBlank(), "invalid command " + command);
        final Operation operation = Operation.valueOf(fields[2]);
        final int quest = fields[3].equals("-") ? 0 : positive(fields[3]);
        final int[] steps = parseSteps(fields[4]);
        final int[] next = parseNext(fields[5]);
        final var checks = new ArrayList<ScriptStep>();
        final var itemChecks = new ArrayList<ItemCheck>();
        if (!fields[6].equals("-")) {
            for (String expression : fields[6].split(",", -1)) {
                if (expression.startsWith("+") || expression.startsWith("!")) {
                    itemChecks.add(new ItemCheck(parseItem(expression.substring(1)), expression.charAt(0) == '+'));
                    continue;
                }
                final String[] check = expression.split(":", -1);
                require(check.length == 2 || check.length == 3, "invalid quest check " + expression);
                final int id = positive(check[0]);
                require(id != quest && checks.stream().noneMatch(value -> value.questId() == id),
                        "repeated quest condition " + id);
                final int update = check.length == 3 ? step(check[2]) : -1;
                require(update < 0 || operation == Operation.CHEST, "extra quest updates require CHEST");
                checks.add(new ScriptStep(id, step(check[1]), update));
            }
        }
        checks.sort(Comparator.comparingInt(ScriptStep::questId));
        final ItemAmount[] costs = fields[7].equals("-") ? new ItemAmount[0]
                : Arrays.stream(fields[7].split(",", -1)).map(NpcQuestScriptActions::parseItem).toArray(ItemAmount[]::new);
        final ItemAmount reward = fields[8].equals("-") ? null : parseItem(fields[8]);
        final String success = parsePage(fields[9]);
        final String failure = parsePage(fields[10]);
        final Message message = Message.valueOf(fields[11]);

        require(quest != 0 || (operation == Operation.PAGE && steps.length == 0), "missing primary quest");
        require(operation == Operation.PAGE ? next[0] < 0 : next[0] >= 0, "invalid next quest stage");
        require(operation == Operation.CHEST || next[0] == next[1], "stage ranges require CHEST");
        switch (operation) {
            case PAGE, STEP -> require(costs.length == 0 && reward == null, "unexpected items for " + operation);
            case GRANT -> require(costs.length == 0 && reward != null && steps.length != 0
                    && Arrays.binarySearch(steps, next[0]) < 0, "GRANT requires an advancing fixed stage and reward");
            case EXCHANGE -> require(costs.length != 0 && reward != null, "EXCHANGE requires materials and a reward");
            case DEBIT -> require(costs.length != 0 && reward == null, "DEBIT requires materials and no reward");
            case CHEST -> require(costs.length == 1 && reward != null && steps.length != 0
                    && checks.stream().anyMatch(check -> check.nextStep() >= 0),
                    "CHEST requires a material, reward and secondary step update");
        }
        require(message == Message.DEFAULT || operation == Operation.EXCHANGE && message == Message.QUIET
                || operation == Operation.STEP && message == Message.REQUIRED, "unexpected message policy");
        require(operation != Operation.STEP || itemChecks.isEmpty(), "STEP accepts quest conditions only");
        return new Rule(command, operation, quest, steps, next[0], next[1],
                checks.toArray(ScriptStep[]::new), itemChecks.toArray(ItemCheck[]::new),
                costs, reward, success, failure, message);
    }

    private static int[] parseSteps(String value) {
        if (value.equals("*") || value.equals("-")) return new int[0];
        return Arrays.stream(value.split(",", -1)).mapToInt(NpcQuestScriptActions::step).sorted().distinct().toArray();
    }

    private static int[] parseNext(String value) {
        if (value.equals("-")) return new int[] {-1, -1};
        final String[] range = value.split("\\.\\.", -1);
        require(range.length <= 2, "invalid step range " + value);
        final int first = step(range[0]);
        final int last = range.length == 1 ? first : step(range[1]);
        require(first <= last, "invalid step range order " + value);
        return new int[] {first, last};
    }

    private static String parsePage(String value) {
        if (value.equals("-")) return null;
        require(value.matches("[A-Za-z0-9_]{1,50}"), "invalid HTML page " + value);
        return value;
    }

    private static ItemAmount parseItem(String value) {
        final String[] fields = value.split(":", -1);
        require(fields.length == 2, "invalid item/count " + value);
        final int id = positive(fields[0]);
        require(CObjectDB.GetItem(id) != null, "unknown item " + id);
        return new ItemAmount(id, positive(fields[1]));
    }

    private static int positive(String value) {
        final int number = Integer.parseInt(value);
        require(number > 0, "expected positive number: " + value);
        return number;
    }

    private static int step(String value) {
        final int step = Integer.parseInt(value);
        require(step >= 0 && step <= 65535, "invalid quest stage " + value);
        return step;
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalArgumentException(reason);
    }
}
