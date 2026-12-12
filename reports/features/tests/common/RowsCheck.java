import java.lang.reflect.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet; import java.sql.SQLException;
import java.util.*;
import java.security.MessageDigest;
import java.util.stream.Stream;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.character.action.listener.npc.NpcActionListener;
import l1j.server.server.model.character.skill.MagicSkillNumbers;
import l1j.server.server.templates.L1Npc;
public class RowsCheck {
    static final Path dir=Path.of("."),defs=Path.of(System.getProperty("base.defs"));
    static int total,negative,paired;
    static final Map<String,String> aliases=new HashMap<>();
    static String original(String name) { return aliases.getOrDefault(name,name); }
    static final Map<Class<?>,List<Field>> fields=new HashMap<>();
    static void check(boolean ok,String what) { if(!ok)throw new AssertionError(what); }
    static String dump(Object value) throws Exception {
        if(value==null)return "null";
        if(value instanceof Enum<?> e)return e.name();
        if(value instanceof L1Location p)return "loc("+p.getX()+","+p.getY()+","+p.getMapId()+")";
        if(value instanceof L1NpcInstance npc)return "npc("+npc.getX()+","+npc.getY()+","+npc.getMapId()+","+npc.getHomeX()+","+npc.getHomeY()+","+npc.getHeading()+","+npc.getLightSize()+","+npc.getSpawnLocation()+")";
        if(value instanceof List<?> list) {
            StringBuilder s=new StringBuilder("[");
            for(Object e:list)s.append(dump(e)).append(',');
            return s.append(']').toString();
        }
        if(value.getClass().isArray()){
            StringBuilder s=new StringBuilder("[");
            for(int i=0;i<Array.getLength(value);i++)s.append(dump(Array.get(value,i))).append(',');
            return s.append(']').toString();
        }
        if(!value.getClass().getName().startsWith("l1j."))return value.toString();
        var out=new StringBuilder(original(value.getClass().getSimpleName())+"(");
        for(Field f:fields.computeIfAbsent(value.getClass(),c->{
            var members=new ArrayList<Field>();
            for(;c!=null && c.getName().startsWith("l1j.");c=c.getSuperclass()){
                for(var member:c.getDeclaredFields()) {
                    if(Modifier.isStatic(member.getModifiers()) || member.isSynthetic())continue;
                    member.setAccessible(true); members.add(member);
                }
            }
            members.sort(Comparator.comparing(Field::getName));return members;
        })) out.append(f.getName()).append('=').append(dump(f.get(value))).append(',');
        return out.append(')').toString();
    }
    static final class Cursor implements InvocationHandler {
        CDefinitionScript.Rows rows;
        int stop,calls;
        final StringBuilder trace=new StringBuilder();
        final ResultSet sql=(ResultSet)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{ResultSet.class},this);
        @Override public Object invoke(Object obj,Method method,Object[] args)throws Exception {
            String name=method.getName(),col=(String)args[0];
            trace.append(name).append('(').append(col).append(')');
            if(++calls==stop)throw new SQLException("test-read-failure-"+stop,"TEST",stop);
            return switch(name) {
                case "getInt"->rows.getInt(col); case "getString"->rows.getString(col);
                case "getShort"->rows.getShort(col); case "getLong"->rows.getLong(col);
                case "getDouble"->rows.getDouble(col); case "getBoolean"->rows.getBoolean(col);
                default-> throw new AssertionError(name);
            };
        }
    }
    static Executable lookup(Class<?> c,String method,Class<?> arg){
        Stream<? extends Executable> all=method.equals(c.getSimpleName())?Arrays.stream(c.getConstructors()):Arrays.stream(c.getDeclaredMethods()).filter(m->m.getName().equals(method));
        var exe=all.filter(e->Arrays.asList(e.getParameterTypes()).contains(arg)).findFirst().orElseThrow();
        exe.setAccessible(true);
        return exe;
    }
    static String call(Executable e,Object input,boolean useCoords)throws Exception {
        Object receiver=null;
        if(e instanceof Method && !Modifier.isStatic(e.getModifiers())){
            if(e.getDeclaringClass()==NpcActionListener.class)receiver=NpcActionListener.newInstance();
            else receiver=e.getDeclaringClass().getConstructor().newInstance();
        }
        var types=e.getParameterTypes();
        Object[] args=new Object[types.length];
        L1NpcInstance npc=null;
        for(int i=0;i<types.length;i++){
            Class<?> t=types[i];
            if(t==ResultSet.class || t==CDefinitionScript.Rows.class)args[i]=input;
            else if(t==int.class)args[i]=i==3?0:i==5?32775:i==6?32774:123;
            else if(t==boolean.class)args[i]=useCoords;
            else if(t==int[].class)args[i]=new int[]{4,3};
            else if(t==List.class)args[i]=List.of();
            else if(t==NpcActionListener.class)args[i]=NpcActionListener.newInstance();
            else if(t==MagicSkillNumbers.class)args[i]=new MagicSkillNumbers(12,13,14,15,16,4);
            else if(t==L1Npc.class){var template=new L1Npc();template.setLightSize(1);args[i]=template;}
            else if(t==L1NpcInstance.class){npc=new L1NpcInstance(null);args[i]=npc;}
            else throw new AssertionError(t);
        }
        try {
            Object result=e instanceof Constructor<?> ctor?ctor.newInstance(args):((Method)e).invoke(receiver,args);
            return dump(result)+(receiver==null||result==receiver?"":dump(receiver))+(npc==null?"":dump(npc));
        } catch(InvocationTargetException invoked) {
            if(invoked.getCause() instanceof SQLException sql && "TEST".equals(sql.getSQLState()))return "SQL:"+sql.getErrorCode()+":"+sql.getMessage();
            throw invoked;
        }
    }
    static void update(MessageDigest h,String line) {h.update((line+"\n").getBytes(StandardCharsets.UTF_8));}
    static void test(String cls,String method,String name)throws Exception {
        Path path=defs.resolve(name+".tsv");
        if(name.equals("spawntest"))path=dir.resolve("spawntest.tsv");
        System.setProperty("rkern.definition."+name,path.toAbsolutePath().toString());
        var c=Class.forName(cls);
        var script=lookup(c,method,CDefinitionScript.Rows.class);
        var jdbc=lookup(c,method,ResultSet.class);
        MessageDigest h=MessageDigest.getInstance("SHA-256");
        int rows=0,errors=0;
        var cursor=new Cursor();
        try(var data=CDefinitionScript.open(name)){
            cursor.rows=data;
            while(data.next()){
                cursor.trace.setLength(0); cursor.stop=0; cursor.calls=0;
                boolean coords=rows%2==0;
                String a=call(script,data,coords),b=call(jdbc,cursor.sql,coords);
                check(a.equals(b),cls+" "+rows+" "+a+" vs "+b);
                update(h,a);update(h,cursor.trace.toString());
                if(rows==0) {
                    int calls=cursor.calls;
                    for(int stop:new TreeSet<>(List.of(1,calls))) {
                        cursor.trace.setLength(0);cursor.stop=stop; cursor.calls=0;
                        String value=call(jdbc,cursor.sql,coords);
                        check(value.startsWith("SQL:"+stop+":") || (method.equals("setInformation") && value.startsWith("false")),value);
                        check(cursor.calls==stop,"wrong failure order");
                        update(h,value); update(h,cursor.trace.toString()); errors++;
                    }
                }
                rows++;
            }
        }
        check(rows>0,"empty "+name);
        total+=rows; negative+=errors; paired++;
        System.out.println(original(c.getSimpleName())+"."+original(method)+" rows="+rows+" SQL-failures="+errors+" "+HexFormat.of().formatHex(h.digest()));
    }
    public static void main(String[] args)throws Exception{
        if ("after".equals(args[0])) {
            for(String line: Files.readAllLines(dir.resolve("types.tsv"))) {
                String[] parts=line.split("\\t");
                if(parts[1].startsWith("L1")) aliases.put(parts[2],parts[1]);
            }
        }
        Files.writeString(dir.resolve("spawntest.tsv"),"@columns\tlocx\tlocy\theading\tlocation\n@keys\n32761\t32762\t5\tA\n32765\t32766\t2\tB\n");
        for(String line:Files.readAllLines(dir.resolve("targets.tsv"))){
            String[] values=line.split("\t"); test(values[0],values[1],values[2]);
        }
        check(paired==25,"missing targets");
        System.out.println("PASS loaders="+paired+" rows="+total+" JDBC and TSV calls="+(total*2)+" SQL-failures="+negative);
    }
}
