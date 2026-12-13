package l1j.server.server.model.ai.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import l1j.server.server.model.npc.dialog.NPCTalkDataTable;

/** Independent JVM only. Uses synthetic graphs and a temporary two-row NPC table. */
public final class ManagerDataCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static PathGraph oneNode(int id) {
        return new PathGraph(id, 0, 0, 1, 1, new int[1], new int[1], new int[1], new byte[1], new int[0]);
    }

    @SuppressWarnings("unchecked")
    private static void paths() throws Exception {
        var data = PathNodeWorld.class.getDeclaredField("graphs");
        data.setAccessible(true);
        var graphs = (ConcurrentHashMap<Integer, PathGraph>) data.get(PathNodeWorld.getInstance());
        check(graphs.isEmpty() && PathNodeWorld.ReportPathNodes().contains("적재된 맵 없음"));
        check(graphs.isEmpty());

        // Two nodes and one edge in two sections occupy 46 bytes, a singleton 21 bytes.
        graphs.put(0, new PathGraph(0, 0, 0, 17, 16, new int[]{0, 16}, new int[]{0, 0},
                new int[]{0, 1}, new byte[]{1, 0}, new int[]{1}));
        graphs.put(1, oneNode(1));
        String current = PathNodeWorld.ReportPathNodes();
        check(current.contains("맵 2개") && current.contains("노드 3개") && current.contains("연결 1개")
                && current.contains("67 B") && !current.contains("일부"));
        check(graphs.size() == 2);

        // A report must complete while another thread holds the regular graph loader's monitor.
        synchronized (graphs) {
            FutureTask<String> read = new FutureTask<>(PathNodeWorld::ReportPathNodes);
            Thread.ofPlatform().daemon().start(read);
            check(read.get(5, TimeUnit.SECONDS).equals(current));
        }
        graphs.clear();
        for (int i = 0; i < 1024; i++) graphs.put(i, oneNode(i));
        check(!PathNodeWorld.ReportPathNodes().contains("일부"));
        graphs.put(1024, oneNode(1024));
        String capped = PathNodeWorld.ReportPathNodes();
        check(capped.contains("맵 1024개") && capped.contains("일부") && capped.contains("21504 B"));
        check(graphs.size() == 1025);
        graphs.clear();
        System.out.println("PASS path report empty, two graphs, exact array payload, no loader lock, cap at 1024 maps");
    }

    private static void dialogues() throws Exception {
        String key = "rkern.definition.npcaction";
        String old = System.getProperty(key);
        Path source = Files.createTempFile("dialogue-check-", ".tsv");
        try {
            // An accidental lazy load would fail on this empty file.
            System.setProperty(key, source.toString());
            check(NPCTalkDataTable.ReportNpcTalk().contains("미초기화"));
            String first = "@columns\tnpcid\tnormal_action\tcaotic_action\tteleport_url\tteleport_urla\n"
                    + "@keys\tnpcid\n1\ttalk\tother\t\t\n";
            Files.writeString(source, first);
            NPCTalkDataTable.reload();
            check(NPCTalkDataTable.ReportNpcTalk().contains("1건"));
            Files.writeString(source, first + "2\ttalk2\tother2\t\t\n");
            check(NPCTalkDataTable.ReportNpcTalk().contains("1건"));
            NPCTalkDataTable.reload();
            var selected = NPCTalkDataTable.getInstance();
            Files.delete(source);
            synchronized (NPCTalkDataTable.class) {
                FutureTask<String> read = new FutureTask<>(NPCTalkDataTable::ReportNpcTalk);
                Thread.ofPlatform().daemon().start(read);
                check(read.get(5, TimeUnit.SECONDS).contains("2건"));
            }
            check(NPCTalkDataTable.getInstance() == selected && selected.getTemplate(2) != null);
            System.out.println("PASS NPC dialogue report uninitialized, single published generation, no reload or loader lock");
        } finally {
            Files.deleteIfExists(source);
            if (old == null) System.clearProperty(key); else System.setProperty(key, old);
        }
    }

    public static void main(String[] args) throws Exception {
        paths();
        dialogues();
    }
}
