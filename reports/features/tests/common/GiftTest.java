import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.logging.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.warehouse.CPackageWareHouse;
import l1j.server.server.model.inventory.warehouse.Warehouse;

public final class GiftTest {
    static final String[] tables={"character_supplementary_service","character_package_warehouse"};
    static final String url="jdbc:h2:mem:gift;MODE=MySQL;DB_CLOSE_DELAY=-1";
    static boolean fixed;
    static class Pool extends HikariDataSource {
        int peak;
        @Override public Connection getConnection() throws SQLException {
            var c=super.getConnection();
            peak=Math.max(peak,getHikariPoolMXBean().getActiveConnections());
            return c;
        }
        void idle() { check(getHikariPoolMXBean().getActiveConnections()==0,"connection still active"); }
    }
    static void check(boolean ok,String label) { if(!ok)throw new AssertionError(label); }
    static Pool init(int capacity) throws Exception {
        Pool p=new Pool();
        p.setJdbcUrl(url);
        p.setMaximumPoolSize(capacity);
        p.setConnectionTimeout(270L);
        Field f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        f.setAccessible(true);f.set(null,p);
        return p;
    }
    static void account(int mode,String key,int item,int enchant,int n) throws Exception {
        if(mode==0)Warehouse.present(key,item,enchant,n);
        else CPackageWareHouse.present(key,item,enchant,n);
    }
    static void levels(int mode,int lo,int hi,int item,int enchant,int n) throws Exception {
        if(mode==0)Warehouse.present(lo,hi,item,enchant,n);
        else CPackageWareHouse.present(lo,hi,item,enchant,n);
    }
    static int rows(Connection c,String name,String filter) throws Exception {
        try(var st=c.createStatement();var r=st.executeQuery("SELECT COUNT(*) FROM "+name+" "+filter)) {
            r.next();return r.getInt(1);
        }
    }
    static String fingerprint(Connection c,String name) throws Exception {
        var digest=MessageDigest.getInstance("SHA-256");
        try(var st=c.createStatement();var r=st.executeQuery("SELECT * FROM "+name+" ORDER BY id")) {
            while(r.next())for(int i=1;i<=11;i++)digest.update((r.getString(i)+"|").getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    static void equivalence(Connection c,int mode,Pool p) throws Exception {
        String table=tables[mode];
        account(mode,"*",40308,3,7);
        levels(mode,20,40,40005,-1,1003);
        account(mode,"gamma",40308,2,CInventory.MAX_AMOUNT);
        account(mode,"nobody",40308,0,3);
        levels(mode,40,20,40308,0,99);
        account(mode,"alpha",1999999999,0,3);
        p.idle();
        int count=2010;
        check(rows(c,table,"")==count,"row count");
        check(rows(c,table,"WHERE count=7 AND item_id=40308 AND enchantlvl=3")==3,"account wildcard");
        for(String key:new String[]{"alpha","beta"})check(rows(c,table,"WHERE account_name='"+key+"' AND item_id=40005 AND enchantlvl=-1 AND count=1")==1003,"distinct & inclusive "+key);
        check(rows(c,table,"WHERE account_name='gamma' AND count="+CInventory.MAX_AMOUNT)==1,"specific account");
        check(rows(c,table,"WHERE is_equipped=0 AND durability=0 AND charge_count=0 AND remaining_time=0 AND is_id="+(1-mode))==count,"different identification");
        for(int invalid:new int[]{0,-1,CInventory.MAX_AMOUNT+1}) {
            try {account(mode,"alpha",40308,0,invalid); throw new AssertionError("invalid count");}
            catch(IllegalArgumentException expected){}
        }
        try(var st=c.createStatement()) {
            st.execute("ALTER TABLE "+table+" ADD CONSTRAINT forbid"+mode+" CHECK (account_name <> 'beta' OR enchantlvl <> 99)");
        }
        String hash=fingerprint(c,table);
        try {levels(mode,20,40,40005,99,1003);throw new AssertionError("missing rollback");}
        catch(SQLException expected){}
        check(hash.equals(fingerprint(c,table)) && rows(c,table,"")==count,"all rows rolled back");
        p.idle();
        System.out.printf("equivalence %s rows=%d id_flag=%d rollback=OK SHA256=%s%n",table,count,1-mode,hash);
    }
    static void oneConnection(Connection c,int mode,Pool p) throws Exception {
        int completed=0,timeout=0;
        for(int i=0;i<2;i++) {
            try {
                if(i==0) account(mode,"gamma",40308,0,14);
                else levels(mode,20,40,40308,0,15);
                completed++;
            } catch(RuntimeException ex) {
                if(!(ex.getCause() instanceof SQLTransientConnectionException))throw ex;
                timeout++;
            }
            p.idle();
        }
        int added=rows(c,tables[mode],"")-2010;
        check(completed==(fixed?2:0) && timeout==(fixed?0:2) && added==(fixed?3:0),"pool size 1");
        System.out.printf("pool=1 %s requests=2 completed=%d timeout=%d newRows=%d active=0%n",tables[mode],completed,timeout,added);
    }
    public static void main(String[] args) throws Exception {
        fixed=args[0].equals("after");
        Logger.getLogger("").setLevel(Level.OFF);
        try(var c=DriverManager.getConnection(url);var st=c.createStatement()) {
            st.execute("CREATE TABLE accounts(login VARCHAR PRIMARY KEY,other VARCHAR)");
            st.execute("INSERT INTO accounts(login) VALUES('alpha'),('beta'),('gamma')");
            st.execute("CREATE TABLE characters(account_name VARCHAR,level INT)");
            st.execute("INSERT INTO characters VALUES('alpha',20),('alpha',21),('beta',40),('gamma',41),('gamma',19)");
            for(String table:tables)st.execute("CREATE TABLE "+table+"(id INT PRIMARY KEY,account_name VARCHAR,item_id INT,item_name VARCHAR,count INT,is_equipped INT,enchantlvl INT,is_id INT,durability INT,charge_count INT,remaining_time INT)");
            int count=CWorld.getInstance().objectCount();
            try(Pool p=init(3)) {
                for(int mode=0;mode<2;mode++)equivalence(c,mode,p);
                check(p.peak==(fixed?1:2),"peak="+p.peak);
                System.out.println("normal pool peak simultaneous connections="+p.peak);
            }
            try(Pool p=init(1)) {for(int mode=0;mode<2;mode++)oneConnection(c,mode,p);}
            check(CWorld.getInstance().objectCount()==count,"world registration");
            System.out.println("world object delta=0");
        }
    }
}
