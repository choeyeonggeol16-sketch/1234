import java.nio.file.*;
import java.util.*;
import javax.tools.ToolProvider;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

/** Structural counts from javac. Equal text alone cannot establish equal semantics. */
public final class SourceAudit {
    public static void main(String[] args) throws Exception {
        int min=args.length>2 ? Integer.parseInt(args[2]) : 300;
        var compiler=ToolProvider.getSystemJavaCompiler();
        var methods=new HashMap<String,List<String>>();
        var oldNames=new ArrayList<String>();
        var files=new TreeMap<String,Integer>(String.CASE_INSENSITIVE_ORDER);
        try (var manager=compiler.getStandardFileManager(null,null,null);
             var paths=Files.walk(Path.of(args[0]))) {
            var java=paths.filter(p->p.toString().endsWith(".java")).sorted().toList();
            var task=(JavacTask)compiler.getTask(null,manager,null,
                List.of("--enable-preview","--release","21","-proc:none"),null,manager.getJavaFileObjectsFromPaths(java));
            var positions=Trees.instance(task).getSourcePositions();
            for (var unit:task.parse()) {
                String name=Path.of(unit.getSourceFile().getName()).getFileName().toString();
                files.merge(name,1,Integer::sum);
                new TreeScanner<Void,Void>() {
                    @Override public Void visitClass(ClassTree node,Void arg) {
                        if(node.getSimpleName().toString().startsWith("L1"))oldNames.add(node.getSimpleName().toString());
                        return super.visitClass(node,arg);
                    }
                    @Override public Void visitMethod(MethodTree node,Void arg) {
                        if(node.getBody()!=null && !name.startsWith("AppCenterPackedAssets") && !name.equals("AppCenterAssets.java")) {
                            String key=node.getBody().toString();
                            if(key.length()>=min) {
                                var loc=unit.getLineMap().getLineNumber(positions.getStartPosition(unit,node));
                                methods.computeIfAbsent(key,k->new ArrayList<>()).add(name+":"+loc+"#"+node.getName());
                            }
                        }
                        return super.visitMethod(node,arg);
                    }
                }.scan(unit,null);
            }
            var groups=methods.entrySet().stream().filter(e->e.getValue().size()>1)
                .sorted(Comparator.<Map.Entry<String,List<String>>>comparingInt(e->e.getKey().length()).reversed()
                        .thenComparing(e->e.getValue().getFirst())).toList();
            long repeated=files.values().stream().filter(n->n>1).count();
            System.out.println("sources="+java.size()+" L1_types="+oldNames.size()+" same_file_name_groups="+repeated);
            System.out.println("identical_body_groups_"+min+"_chars_or_more="+groups.size());
            for(var g:groups)System.out.println(g.getKey().length()+" "+String.join(", ",g.getValue()));
            if(args.length>1 && args[1].equals("final") && (!oldNames.isEmpty()||repeated!=0))throw new AssertionError(oldNames);
        }
    }
}
