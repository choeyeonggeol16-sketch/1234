import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import l1j.server.server.model.item.CDefinitionScript;
public class AllDefinitions {
    public static void main(String[] args)throws Exception{
        File[] files=Path.of(args[0],"script","definitions").toFile().listFiles(f->f.getName().endsWith(".tsv"));
        Arrays.sort(files, Comparator.comparing(File::getName));
        var digest=MessageDigest.getInstance("SHA-256");
        var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
        int rows=0,cells=0;
        for(File f:files){
            String table=f.getName().replace(".tsv","");
            String first;
            try (var r=Files.newBufferedReader(f.toPath())){first=r.readLine();if(first.startsWith("#"))first=r.readLine();}
            int cols=first.split("\t",-1).length-1;
            out.writeUTF(table);
            try(var r=CDefinitionScript.open(table)){
                while(r.next()){
                    rows++;
                    for(int i=1;i<=cols;i++){
                        cells++;
                        String s=r.getString(i);
                        out.writeBoolean(r.wasNull());
                        if(s!=null)out.writeUTF(s);
                    }
                }
            }
        }
        System.out.println("PASS definitions="+files.length+" rows="+rows+" cells="+cells+" SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
}
