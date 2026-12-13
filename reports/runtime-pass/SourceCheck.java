import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import com.sun.tools.javac.parser.ScannerFactory;
import com.sun.tools.javac.parser.Tokens.TokenKind;
import com.sun.tools.javac.util.Context;

public class SourceCheck {
    static final ScannerFactory factory=ScannerFactory.instance(new Context());
    static final Pattern header=Pattern.compile("// (?=[^\\n]*[가-힣])[^\\n]+\\n");
    static final Pattern unwanted=Pattern.compile("(?i)off|엔시|엔씨|ncsoft|\\bNC\\b|/\\*");
    static final Pattern imports=Pattern.compile("(?m)^import (.+);$");
    static final Pattern fq=Pattern.compile("(?<![\\w$.])(?:l1j\\.server|java\\.(?:lang|util|io|math|text|sql|net|nio|awt|security|time)|javax\\.swing|gnu\\.trove|it\\.unimi|org\\.w3c)\\.");
    static final Set<String> seen=new HashSet<>();
    static int files, gpl2, gpl3, literals, oldImport, newImport, oldStar;
    static void check(boolean cond,Object cause) {
        if(!cond)throw new AssertionError(cause);
    }
    static List<String> read(Path path, boolean clean) throws Exception {
        String text=Files.readString(path);
        var lex=factory.newScanner(text,false);
        List<String> constants=new ArrayList<>();
        StringBuilder noStrings=new StringBuilder();
        int prev=0;
        if (clean) {
            int br=text.indexOf('\n');
            String top=text.substring(0,br);
            check(header.matcher(text).lookingAt() && !unwanted.matcher(top).find() && seen.add(top),path);
            if(top.contains("GPL 2 이상"))gpl2++;
            if(top.contains("GPL 3 이상"))gpl3++;
            prev=br+1;
        }
        for(;;) {
            lex.nextToken();
            var t=lex.token();
            if(clean)check(text.substring(prev,t.pos).isBlank(),path+" extra comment at "+prev);
            if(t.kind==TokenKind.EOF) break;
            if(t.kind==TokenKind.STRINGLITERAL || t.kind==TokenKind.CHARLITERAL) {
                constants.add(text.substring(t.pos,t.endPos));
            } else if(clean) {
                noStrings.append(text,prev,t.endPos);
            }
            prev=t.endPos;
        }
        var names=new HashSet<String>();
        var it=imports.matcher(text);
        while(it.find()){
            var n=it.group(1);
            if (clean) {
                check(!n.endsWith(".*") && names.add(n),path+" import "+n);
                newImport++;
            } else {
                oldImport++;
                if(n.endsWith(".*"))oldStar++;
            }
        }
        if(clean) {
            String body=noStrings.toString().replaceAll("(?m)^\\s*(?:package|import) [^;]*;","");
            var f=fq.matcher(body);
            if(f.find())throw new AssertionError(path+" "+f.group());
            var ids=new HashSet<String>(Arrays.asList(body.split("[^\\p{L}\\p{N}_$]+")));
            for(String n:names)check(ids.contains(n.substring(n.lastIndexOf('.')+1)),path+" "+n);
            literals+=constants.size();
        }
        return constants;
    }
    public static void main(String... args)throws Exception{
        Path original=Path.of(args[0]),current=Path.of(args[1]);
        for(var path:Files.walk(current).filter(p->p.toString().endsWith(".java")).sorted().toList()){
            var expected=read(original.resolve(current.relativize(path)),false);
            var data=read(path,true);
            if(args.length==2)check(expected.equals(data),path+" literal changes");
            files++;
        }
        check(files==1697 && gpl2==82 && gpl3==1,files);
        System.out.println("PASS "+files+" distinct Korean headers, no body comments, GPL 2+ "+gpl2+", GPL 3+ "+gpl3);
        if(args.length==2)System.out.println("PASS "+literals+" string and character literals unchanged in comment/import pass");
        System.out.println("PASS "+oldImport+" => "+newImport+" import lines, "+oldStar+" => 0 wildcard imports, no duplicate imports or missing name uses");
    }
}
