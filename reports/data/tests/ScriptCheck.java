import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.CDefinitionScript.Rows;

public final class ScriptCheck {
    static final com.sun.management.ThreadMXBean ALLOC =
            ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    static MessageDigest digest;
    static int errors;

    static void check(boolean good) {
        if (!good) throw new AssertionError();
    }
    static void hash(String s) {
        digest.update(s.getBytes(StandardCharsets.UTF_8));
        digest.update((byte)0);
    }

    // Measure table parsing and the numeric accesses used by the four loaders,
    // with no fixture writes, logging, checksums or row objects in the interval.
    static long scan(String table, int expected) throws Exception {
        long sum = 1;
        int count = 0;
        try (Rows rs = CDefinitionScript.open(table)) {
            while (rs.next()) {
                count++;
                switch (table) {
                    case "spr_info" -> {
                        sum = sum * 31 + rs.getInt("spr_id");
                        sum = sum * 31 + rs.getInt("spr_id");
                        sum = sum * 31 + rs.getInt("width");
                        sum = sum * 31 + rs.getInt("height");
                        sum = sum * 31 + rs.getInt("action_count");
                    }
                    case "spr_action" -> {
                        sum = sum * 31 + rs.getInt("spr_id");
                        sum = sum * 31 + rs.getInt("act_id");
                        sum = sum * 31 + Double.doubleToRawLongBits(rs.getDouble("framecount"));
                        sum = sum * 31 + Double.doubleToRawLongBits(rs.getDouble("framerate"));
                    }
                    default -> {
                        sum = sum * 31 + rs.getInt("mobId");
                        sum = sum * 31 + rs.getInt("itemId");
                        sum = sum * 31 + rs.getInt("min");
                        sum = sum * 31 + rs.getInt("max");
                        sum = sum * 31 + rs.getInt("chance");
                    }
                }
            }
        }
        check(count == expected);
        return sum;
    }
    static long measure(String table, int rows) throws Exception {
        long expected = scan(table, rows);
        check(scan(table, rows) == expected);
        long[] samples = new long[5];
        for (int i=0;i<samples.length;i++) {
            long start = ALLOC.getCurrentThreadAllocatedBytes();
            long sum = scan(table, rows);
            samples[i] = ALLOC.getCurrentThreadAllocatedBytes() - start;
            check(sum == expected);
        }
        Arrays.sort(samples);
        hash(table + " " + expected);
        System.out.println("ALLOC "+table+" rows="+rows+" medianBytes="+samples[2]+" checksum="+expected);
        return samples[2];
    }
    static void primary(String data, int count, String error) throws Exception {
        Files.writeString(input,data);
        int n=0;
        try (Rows rs = CDefinitionScript.open("fixture")) {
            while (rs.next()) {n++;hash(String.valueOf(rs.getString(1)));}
            check(error == null && n == count);
            rs.rewind();
            check(rs.next() == (n>0));
        } catch (SQLException e) {
            Throwable cause = e;
            while (cause.getCause()!=null) cause = cause.getCause();
            if (error == null || !cause.getMessage().endsWith(error)) throw e;
            hash(error);
        }
    }
    static Path input;
    static void keys() throws Exception {
        String header="@columns\ta\tb\tc\td\te\n";
        String row="A\tB\tC\tD\tE\n";
        String ids="";
        for(int k=0;k<=5;k++){
            if(k!=0) ids+="\t"+(char)('a'+k-1);
            String start=header+"@keys"+ids+"\n";
            primary(start+row+row,2,k==0?null:":4 duplicate primary key");
            primary(start+row+"\\N\tB\tC\tD\tE\n",2,k==0?null:":4 null primary key");
            primary(start+"1\tB\tC\tD\tE\n01\tB\tC\tD\tE\n",2,null);
        }
        primary(header+"@keys\tA\ta\n",0,": invalid primary key");
        primary(header+"@keys\tg\n",0,": invalid primary key");
        primary(header+"@keys\ta\tb\nX\\tY\tZ\tC\tD\tE\nX\tY\\tZ\tC\tD\tE\n",2,null);
        primary(header+"@keys\ta\tb\nAa\tBB\tC\tD\tE\nBB\tAa\tC\tD\tE\n",2,null);
        primary(header+"@keys\ta\tb\nA\t\\N\tC\tD\tE\n",0,":3 null primary key");
        primary(header+"@keys\ta\tb\nA\tB\n",0,":3 wrong field count");
        primary(header+"@keys\ta\n\\x\tB\tC\tD\tE\n",0,":3 invalid escape");
        String initial="@columns\titem_id\tnote\n@keys\titem_id\n42\tA\\tB\\\\N\n";
        Files.writeString(input,initial);
        System.setProperty("rkern.definition.autoloot",input.toString());
        CDefinitionScript.updateItemId("autoloot",17,true);
        check(Files.readString(input).equals(initial+"17\t\\N\n"));
        CDefinitionScript.updateItemId("autoloot",17,false);
        check(Files.readString(input).equals(initial));
        System.clearProperty("rkern.definition.autoloot");
        System.out.println("PASS keys=25 saveReload=2");
    }
    static void numbers() throws Exception {
        List<String> values=List.of("\\N",""," ","0","000","-0","+0","+","-"," 17 ","-128","127","128","-129",
            "32767","32768","-32768","-32769","+2147483647","2147483648","-2147483648","-2147483649",
            "999999999999999999","-999999999999999999","-9223372036854775808","9223372036854775807",
            "-9223372036854775809","9223372036854775808","000000000000000000000001",
            "1.9","-2.9","1e3","-1.2e-1","-0.69","0.5","123.99e-2","-9223372036854775808.99",
            "a","0000-","--123","++3","0x10","１２３","١٢","3.14.15","NaN","Infinity","3E+21","3-5");
        Files.writeString(input,"@columns\tn\n@keys\n"+String.join("\n",values)+"\n");
        int n=0;
        try (Rows rs=CDefinitionScript.open("fixture")) {
            while(rs.next()){
                String s=rs.getString(1);
                n++;
                for(int b:new int[]{8,16,32,64}){
                    long expected=0;
                    RuntimeException failure=null;
                    try {
                        if(s!=null && !s.isEmpty()) expected=new BigDecimal(s.trim()).setScale(0,RoundingMode.DOWN).longValueExact();
                        if(b<64 && expected!=(expected<<(64-b)>>(64-b))) throw new ArithmeticException("range");
                    } catch(RuntimeException x) {failure=x;}
                    try {
                        long actual=switch(b){
                            case 8 -> rs.getByte(1);
                            case 16 -> rs.getShort("N");
                            case 32 -> rs.getInt(1);
                            default -> rs.getLong("n");
                        };
                        check(failure==null && actual==expected);
                        hash(Long.toString(actual));
                    } catch(SQLException x){
                        check(failure!=null && x.getCause().getClass()==failure.getClass());
                        check(x.getMessage().endsWith(":"+(n+2)+" invalid value in column 1: "+s));
                        hash(x.getCause().toString());
                        errors++;
                    }
                    check(rs.wasNull()==(s==null));
                }
            }
        }
        check(n==values.size());
        System.out.println("PASS numeric="+4*n+" expectedErrors="+errors);
    }
    public static void main(String[] args) throws Exception {
        digest=MessageDigest.getInstance("SHA-256");
        check(ALLOC.isThreadAllocatedMemorySupported());
        ALLOC.setThreadAllocatedMemoryEnabled(true);
        input=Files.createTempFile("rkern-script-", ".tsv");
        try {
            System.setProperty("rkern.definition.fixture",input.toString());
            keys();
            numbers();
        } finally {
            System.clearProperty("rkern.definition.fixture");
            Files.deleteIfExists(input);
        }
        long total=measure("spr_action",79091)+measure("spr_info",29095)
                +measure("droplist",25851)+measure("droplist_adena",1934);
        System.out.println("ALLOC sumOfMedians="+total);
        System.out.println("PASS rows=135971 SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
}
