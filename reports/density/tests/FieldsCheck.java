import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.*;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.CDefinitionScript.Rows;

public final class FieldsCheck {
    static Instrumentation inst;
    public static void premain(String args, Instrumentation agent) { inst = agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    // Row arrays, text and backing arrays of one open cursor. Exclude indexes and metadata.
    static void arrays(String table) throws Exception {
        Field storage = String.class.getDeclaredField("value"), data = Rows.class.getDeclaredField("rows");
        storage.setAccessible(true);
        data.setAccessible(true);
        long bytes = 0;
        int cells = 0, strings = 0;
        var seen = Collections.newSetFromMap(new IdentityHashMap<>());
        try (var rows = CDefinitionScript.open(table)) {
            var values = (List<?>)data.get(rows);
            for (Object entry : values) {
                String[] row = (String[])entry;
                cells += row.length;
                bytes += inst.getObjectSize(row);
                for (String text : row) {
                    if (text == null || !seen.add(text)) continue;
                    strings++;
                    bytes += inst.getObjectSize(text);
                    Object array = storage.get(text);
                    if (seen.add(array)) bytes += inst.getObjectSize(array);
                }
            }
            System.out.printf("SIZE %s bytes=%d strings=%d rows=%d cells=%d%n",table,bytes,strings,values.size(),cells);
        }
    }

    static final String HEADER = "@columns\titemId\tQty\t테스트\tLast\n@keys\n";
    static final Path path = Path.of("fields.tsv").toAbsolutePath();
    static void invalid(String content, String error) throws Exception {
        Files.writeString(path,content);
        try (var ignored = CDefinitionScript.open("fields")) { throw new AssertionError(error); }
        catch (SQLException e) {
            Throwable t=e;
            while (t.getCause()!=null) t=t.getCause();
            check(t.getMessage().endsWith(error));
        }
    }
    static void fixtures() throws Exception {
        System.setProperty("rkern.definition.fields",path.toString());
        var decoded = new String[] {null,"", "0", "1", "9", "00", "01","10", "a", "aa", "Aa", "BB",
                " 1", "1 ", "-1", "١", "０", "💠", "한글", "\\", "\\N", "\t","\0","\b","\u001a","\n","\r","a\\tb"};
        var encoded = new String[] {"\\N","", "0", "1", "9", "00", "01","10", "a", "aa", "Aa", "BB",
                " 1", "1 ", "-1", "١", "０", "💠", "한글", "\\\\", "\\\\N", "\\t","\\0","\\b","\\Z","\\n","\\r","a\\\\tb"};
        var random = new Random(774);
        int[][] choices = new int[5000][4];
        var content = new StringBuilder(HEADER);
        for (int i=0;i<choices.length;i++) {
            for (int j=0;j<4;j++) {
                int id = i==0 || random.nextBoolean() ? random.nextInt(encoded.length) : choices[i-1][j];
                choices[i][j]=id;
                content.append(encoded[id]).append(j==3 ? '\n' : '\t');
            }
        }
        Files.writeString(path,content);
        String[] aliases={"itemId","QTY","테스트","last"};
        try (var rows=CDefinitionScript.open("fields")) {
            check(rows.hasColumn("ItemID") && !rows.hasColumn("foo"));
            for (int pass=0;pass<2;pass++) {
                for (int[] row : choices) {
                    check(rows.next());
                    for (int j=0;j<4;j++) {
                        String want = decoded[row[j]];
                        check(Objects.equals(rows.getString(aliases[j]),want) && rows.wasNull()==(want==null));
                        check(Objects.equals(rows.getString(j+1),want) && rows.wasNull()==(want==null));
                    }
                }
                check(!rows.next());
                rows.rewind();
            }
        }
        invalid(HEADER+"\\x\t\t\n","wrong field count");
        invalid(HEADER+"\\x\t\t\t\t\n","wrong field count");
        invalid(HEADER+"\\x\t\t\t\n","invalid escape");
        invalid(HEADER+"\t\t\t\\\n","incomplete escape");
        invalid("@columns\tid\tId\n@keys\n","invalid or duplicate column Id");
        Files.writeString(path,"@columns\tid\n@keys\n\n1\n\n");
        try(var rows=CDefinitionScript.open("fields")) {
            for(String text : List.of("","1","")) check(rows.next() && rows.getString(1).equals(text));
            check(!rows.next());
        }
        System.out.println("PASS 20000 generated fields, escapes, nulls, rewind, mixed case, malformed widths and errors");
    }
    static int openAll(List<String> tables) throws Exception {
        int n=0;
        for (var table:tables) {
            try(var rows=CDefinitionScript.open(table)) {
                while(rows.next()) n++;
            }
        }
        return n;
    }
    public static void main(String[] args) throws Exception {
        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        List<String> tables;
        try(var files=Files.list(Path.of(args[0],"script/definitions"))) {
            tables=files.map(p->p.getFileName().toString()).filter(n->n.endsWith(".tsv"))
                  .map(n->n.substring(0,n.length()-4)).sorted().toList();
        }
        check(tables.size()==132);
        long[] samples=new long[5];
        for(int n=-2;n<5;n++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            int count=openAll(tables);
            long delta=bean.getCurrentThreadAllocatedBytes()-start;
            check(count==184784);
            if (n>=0) samples[n]=delta;
        }
        Arrays.sort(samples);
        System.out.printf("ALLOC allTables bytes=%d runs=%s%n",samples[2],Arrays.toString(samples));
        for (String table:List.of("npc","spawnlist","spr_action","droplist")) arrays(table);
        fixtures();
    }
}
