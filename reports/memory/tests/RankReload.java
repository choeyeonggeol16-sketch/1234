import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.rank.loader.RankUserLoader;

public final class RankReload {
    static final String URL = "jdbc:h2:mem:ranks;MODE=MySQL;DB_CLOSE_DELAY=-1";
    static final class Pool extends HikariDataSource {
        Runnable onClose;
        @Override public Connection getConnection() throws SQLException {
            var con = super.getConnection();
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        try {
                            Object result = method.invoke(con,args);
                            if (method.getName().equals("close") && onClose != null) {
                                Runnable action = onClose;
                                onClose = null;
                                action.run();
                            }
                            return result;
                        } catch (InvocationTargetException ex) { throw ex.getCause(); }
                    });
        }
    }
    public static void main(String[] args) throws Exception {
        Config.GMCODE = 200;
        try (var pool = new Pool(); var db = DriverManager.getConnection(URL); var statement = db.createStatement()) {
            pool.setJdbcUrl(URL);
            var dbField = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            dbField.setAccessible(true);
            dbField.set(null, pool);
            statement.execute("CREATE TABLE accounts(login VARCHAR, Banned INT)");
            statement.execute("CREATE TABLE characters(objid INT, Exp INT, char_name VARCHAR, Class INT, level INT, Banned INT, AccessLevel INT, account_name VARCHAR)");
            statement.execute("INSERT INTO characters VALUES(123, 100, 'Rank123', 0, 75, 0, 0, 'a'),(124, 200, 'Rank124', 0, 75, 0, 0, 'b')");
            var leaver = new RankRetention.Player(123);
            var online = new RankRetention.Player(124);
            CWorld world = CWorld.getInstance();
            world.storeObject(leaver);
            world.storeObject(online);
            var old = RankUserLoader.getInstance();
            RankRetention.check(old.get(123).get_characterInstance()==leaver,"initial attach");
            pool.onClose = () -> {
                leaver.experience = 830;
                leaver.logout = true;
                old.offUser(leaver);
                world.removeObject(leaver);
            };
            RankUserLoader.reload();
            var next = RankUserLoader.getInstance();
            RankRetention.check(next!=old && pool.onClose==null,"reload transition");
            RankRetention.check(world.getPlayer(leaver.getName())==null,"directory removal");
            var stale = next.get(123).get_characterInstance();
            RankRetention.check((stale==null)==args[0].equals("after"),"stale PC after reload");
            online.experience = 1010;
            RankRetention.check(next.get(124).get_characterInstance()==online && next.get(124).get_exp()==1010,"live player");
            RankRetention.check(next.get(123).get_exp()==830,"offline EXP");
            System.out.printf("rank reload %s stale=%d/1 offlineEXP=%d liveEXP=%d%n",args[0],stale==null?0:1,next.get(123).get_exp(), next.get(124).get_exp());
        }
    }
}
