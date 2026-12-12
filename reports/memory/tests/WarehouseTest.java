import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.inventory.warehouse.Warehouse;
import l1j.server.server.model.inventory.CInventory;

public class WarehouseTest {
    static final String URL = "jdbc:h2:mem:gift;MODE=MySQL;DB_CLOSE_DELAY=-1";
    static int opened, closed, inserts, closes, commits, rollbacks, batches;
    static class Pool extends HikariDataSource {
        @Override public Connection getConnection() throws SQLException {
            var connection = super.getConnection();
            ++opened;
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,args)->{
                if (m.getName().equals("close")) ++closed;
                if (m.getName().equals("commit")) ++commits;
                if (m.getName().equals("rollback")) ++rollbacks;
                Object result = invoke(connection,m,args);
                if (m.getName().equals("prepareStatement") && ((String)args[0]).startsWith("INSERT INTO character_supplementary_service")) {
                    ++inserts;
                    return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{PreparedStatement.class},(p,method,arguments)->{
                        if (method.getName().equals("close")) ++closes;
                        if (method.getName().equals("executeBatch")) ++batches;
                        return invoke(result,method,arguments);
                    });
                }
                return result;
            });
        }
    }
    static Object invoke(Object instance, Method m, Object[] args) throws Throwable {
        try { return m.invoke(instance,args); }
        catch (InvocationTargetException e) { throw e.getCause(); }
    }
    static void check(boolean result, String what) { if (!result) throw new AssertionError(what); }
    static int selectCount(Connection checkConnection, String filter) throws SQLException {
        try (Statement stmt=checkConnection.createStatement(); ResultSet rows=stmt.executeQuery("SELECT COUNT(*) FROM character_supplementary_service "+filter)) {
            rows.next();
            return rows.getInt(1);
        }
    }
    static void printResults(Connection con) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (Statement stmt = con.createStatement(); ResultSet rs = stmt.executeQuery("SELECT * FROM character_supplementary_service ORDER BY id")) {
            while (rs.next()) {
                for (int i=1;i<=11;i++) digest.update((rs.getString(i)+"|").getBytes(StandardCharsets.UTF_8));
            }
        }
        System.out.println("sorted 11-column SHA-256 " + HexFormat.of().formatHex(digest.digest()));
    }
    public static void main(String[] args) throws Exception {
        boolean patched = Boolean.parseBoolean(args[0]);
        try (var pool = new Pool(); var con = DriverManager.getConnection(URL); var st = con.createStatement()) {
            pool.setJdbcUrl(URL);
            pool.setMaximumPoolSize(3);
            var dbField = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            dbField.setAccessible(true);
            dbField.set(null,pool);
            st.execute("CREATE TABLE accounts(login VARCHAR PRIMARY KEY)");
            st.execute("INSERT INTO accounts VALUES('alpha'),('beta')");
            st.execute("CREATE TABLE characters(account_name VARCHAR,level INT)");
            st.execute("INSERT INTO characters VALUES ('alpha',25),('alpha',30),('beta',3)");
            st.execute("CREATE TABLE character_supplementary_service(id INT PRIMARY KEY, account_name VARCHAR,item_id INT,item_name VARCHAR,count INT,is_equipped INT,enchantlvl INT,is_id INT,durability INT,charge_count INT,remaining_time INT)");
            CWorld world = CWorld.getInstance();
            int start = world.objectCount();
            Warehouse.present("*",40308,2,25);
            Warehouse.present(15,35,40005,-1,1003);
            Warehouse.present("beta",40308,0,CInventory.MAX_AMOUNT);
            Warehouse.present("nobody",40005,0,12);
            check(selectCount(con,"")==1006,"row count");
            check(selectCount(con,"WHERE item_id = 40005 AND count = 1 AND account_name = 'alpha' AND enchantlvl = -1")==1003,"non-stack rows");
            check(selectCount(con,"WHERE item_id = 40308 AND count = 25 AND enchantlvl = 2")==2,"stack rows");
            check(selectCount(con,"WHERE count = 2000000000 AND account_name='beta'")==1,"limit");
            check(selectCount(con,"WHERE is_id = 1 AND durability = 0 AND is_equipped = 0 AND remaining_time = 0 AND charge_count = 0")==1006,"defaults");
            printResults(con);
            System.out.printf("success rows=1006 worldDelta=%d inserts=%d explicitlyClosed=%d batches=%d commits=%d%n",world.objectCount()-start,inserts,closes,batches,commits);
            check(world.objectCount()-start == (patched ? 0 : 1006),"world size");
            check(inserts == (patched ? 3 : 1006),"statements");
            if (patched) {
                check(closes == inserts && batches == 4 && commits == 3,"statement/use counts");
                for (int count : new int[]{0,-1,CInventory.MAX_AMOUNT+1}) {
                    try { Warehouse.present("alpha",40308,0,count); throw new AssertionError("invalid count"); }
                    catch (IllegalArgumentException expected) {}
                }
            }
            st.execute("ALTER TABLE character_supplementary_service ADD CONSTRAINT first_thousand CHECK (id < " + (0x10000000+1006+1000) + ")");
            try {
                Warehouse.present("alpha",40005,0,1001);
                throw new AssertionError("missing SQL failure");
            } catch (Exception expected) {
                if (patched) check(expected instanceof SQLException,"SQL error");
            }
            check(selectCount(con,"")==1006,"transaction rollback");
            check(rollbacks==1 && opened==closed && pool.getHikariPoolMXBean().getActiveConnections()==0,"rollback and closed connections");
            check(world.objectCount()-start == (patched ? 0 : 2007),"failed allocation registry");
            if (patched) check(closes == inserts && batches == 6,"all statements closed and batches executed");
            System.out.printf("after row 1001 failure: rows=%d worldDelta=%d rollbacks=%d inserts=%d explicitlyClosed=%d batches=%d connections=%d/%d%n",selectCount(con,""),world.objectCount()-start,rollbacks,inserts,closes,batches,opened,closed);
        }
    }
}
