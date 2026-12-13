import javax.tools.*;
import java.nio.file.*;
import java.security.*;
import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.util.*;
class Methods {
    record Occ(String name,int statements,String method) {}
    public static void main(String...args)throws Exception{
        var compiler=ToolProvider.getSystemJavaCompiler();
        var sha=MessageDigest.getInstance("SHA-256");
        for(String arg:args) {
            Path root=Path.of(arg);
            Map<String,ArrayList<Occ>> methods=new HashMap<>();
            Set<String> files=new HashSet<>(),names=new HashSet<>();
            int dup=0,types=0;
            try(var manager=compiler.getStandardFileManager(null,null,null);var stream=Files.walk(root)){
                var paths=stream.filter(p->p.toString().endsWith(".java")).sorted().toList();
                var diagnostics=new DiagnosticCollector<JavaFileObject>();
                var task=(JavacTask)compiler.getTask(null,manager,diagnostics,List.of("--enable-preview","--release","21","-encoding","UTF-8","-proc:none"),null,manager.getJavaFileObjectsFromPaths(paths));
                var pos=Trees.instance(task).getSourcePositions();
                for(var unit:task.parse()){
                    var file=Path.of(unit.getSourceFile().getName());
                    if(!files.add(HexFormat.of().formatHex(sha.digest(Files.readAllBytes(file)))))dup++;
                    if(!names.add(file.getFileName().toString().toLowerCase(Locale.ROOT)))types++;
                    new TreeScanner<Void,Void>(){
                        public Void visitMethod(MethodTree m,Void x){
                            if(m.getBody()!=null) {
                                String key=m.getBody().toString();
                                String name=file.getFileName()+":"+unit.getLineMap().getLineNumber(pos.getStartPosition(unit,m))+"#"+m.getName();
                                methods.computeIfAbsent(key,k->new ArrayList<>()).add(new Occ(name,m.getBody().getStatements().size(),m.getName().toString()));
                            }
                            return super.visitMethod(m,x);
                        }
                    }.scan(unit,null);
                }
                long errors=diagnostics.getDiagnostics().stream().filter(d->d.getKind()==Diagnostic.Kind.ERROR).count();
                System.out.printf("ROOT %s files=%d equalFiles=%d equalNames=%d methods=%d errors=%d%n",arg,paths.size(),dup,types,methods.values().stream().mapToInt(List::size).sum(),errors);
            }
            methods.entrySet().stream().filter(e->e.getValue().size()>1 && (e.getValue().getFirst().statements>=4||e.getKey().length()>=200))
                .sorted(Comparator.<Map.Entry<String,ArrayList<Occ>>>comparingInt(e->e.getKey().length()).reversed())
                .forEach(e->System.out.println(e.getKey().length()+" "+e.getValue().getFirst().statements+" "+e.getValue().size()+" "+HexFormat.of().formatHex(sha.digest(e.getKey().getBytes())).substring(0,16)+" "+e.getValue().stream().map(Occ::name).toList()));
        }
    }
}
