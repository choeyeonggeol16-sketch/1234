import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class ReadTime {
    public static void main(String[] args) throws Exception {
        List<String> tables;
        try(var files=Files.list(Path.of(args[0],"script/definitions"))) {
            tables=files.map(p->p.getFileName().toString()).filter(n->n.endsWith(".tsv"))
                  .map(n->n.substring(0,n.length()-4)).sorted().toList();
        }
        if (tables.size()!=132) throw new AssertionError();
        var bean=ManagementFactory.getThreadMXBean();
        for (int i=0;i<4;i++) if (FieldsCheck.openAll(tables)!=184784) throw new AssertionError();
        long[] wall=new long[7], cpu=new long[7];
        for (int i=0;i<wall.length;i++) {
            long t=System.nanoTime(), c=bean.getCurrentThreadCpuTime();
            if (FieldsCheck.openAll(tables)!=184784) throw new AssertionError();
            cpu[i]=bean.getCurrentThreadCpuTime()-c;
            wall[i]=System.nanoTime()-t;
        }
        Arrays.sort(wall);
        Arrays.sort(cpu);
        System.out.println(wall[3]+" "+cpu[3]);
    }
}
