import java.sql.*;
import java.lang.reflect.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.*;

public class RankingTest {
    static class Pool extends HikariDataSource {
        @Override public Connection getConnection() throws SQLException {
            var c=super.getConnection();
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(p,m,a)->{
                if(m.getName().equals("prepareStatement") && a.length==1 && ((String)a[0]).contains("FROM kda"))
                    return c.prepareStatement((String)a[0],ResultSet.TYPE_SCROLL_INSENSITIVE,ResultSet.CONCUR_READ_ONLY);
                try {return m.invoke(c,a);} catch(InvocationTargetException e){throw e.getCause();}
            });
        }
    }
    static void check(boolean ok,String what) {if(!ok)throw new AssertionError(what);}
    static class Player extends L1PcInstance {
        CUserSocket client;
        @Override public CUserSocket getNetConnection(){return client;}
    }
    static Player pc;
    static int frames;
    static MessageDigest digest;
    static Runnable prepare(int type, CUserSocket c,int n) {
        return switch(type){
            case 0 -> SC_EnchantRanking.prepareRead(c,n);
            case 1 -> SC_EnchantRanking1.prepareRead(c,n);
            case 2 -> SC_KillRanking.prepareRead(c,n);
            default -> () -> {pc.client=c;SC_KillRanking.sendList(pc,null);};
        };
    }
    static void exercise(int type,int index) throws Exception {
        var c=new CUserSocket();
        Runnable work=prepare(type,c,index);
        check(c.begins==0,"deferred");
        work.run();
        check(c.commits==1 && c.aborts==0,"successful");
        digest.update(c.wire);
        frames++;
        var text=new String(c.wire,Charset.forName("MS949"));
        if(type!=3) {
            var fmt=new java.text.SimpleDateFormat("yy/MM/dd");
            fmt.setTimeZone(TimeZone.getTimeZone(Config.TIME_ZONE));
            check(text.contains(fmt.format(new java.util.Date())),"date");
            check(text.contains(new String[]{"메티스","GM","운영자"}[type]),"author");
        }
        if(type==2 && index==1)check(text.contains("한글용사"),"KDA data");
        if(type==0 && index==3)check(text.contains("멋진용사"),"currency data");
        if(type==1 && index==2)check(text.contains("alpha"),"warehouse data");
        if(type==3)check(text.contains("KILL [71위 ~ 80위]"),"list content");
    }
    static void failures(int type) {
        prepare(type,null,2).run();
        CUserSocket c=new CUserSocket();
        var work=prepare(type,c,2);
        c.connected=false;
        work.run();check(c.begins==(type==1?1:0),"original socket policy");
        c.connected=true;c.live=false;
        work.run();check(c.begins==(type==1?1:0),"client disconnected");
        int before=c.commits;
        c.live=true;c.reserve=false;
        work.run();check(c.commits==before && c.aborts==0,"reserve failure");
        c.reserve=true;c.accept=false;
        work.run();check(c.aborts==1 && c.commits==before+1,"commit rejected");
        c.throwCommit=true;
        try {work.run();throw new AssertionError("exception swallowed");}
        catch(IllegalStateException expected) {check(expected.getMessage().equals("test"),"commit exception");}
        check(c.aborts==2 && c.commits==before+2,"commit exception cleanup");
        System.out.printf("type=%d checks=%d/%d begin=%d commit=%d abort=%d%n",type,c.checks,c.customerChecks,c.begins,c.commits,c.aborts);
    }
    public static void main(String[] args)throws Exception {
        digest=MessageDigest.getInstance("SHA-256");
        try(var pool=new Pool()) {
            pool.setJdbcUrl("jdbc:h2:mem:ranks;MODE=MySQL;DB_CLOSE_DELAY=-1");
            pool.setMaximumPoolSize(3);
            var f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            f.setAccessible(true);f.set(null,pool);
            try(var connection=pool.getConnection();var s=connection.createStatement()){
                s.execute("CREATE TABLE characters(objid int, char_name varchar, AccessLevel int, Exp int)");
                s.execute("CREATE TABLE accounts(login varchar,access_level int)");
                s.execute("CREATE TABLE character_items(char_id int, item_id int, count int, enchantlvl int)");
                s.execute("CREATE TABLE character_warehouse(account_name varchar,item_id int,count int)");
                s.execute("CREATE TABLE kda(objid int,name varchar,killing int,death int,is_chart varchar)");
                s.execute("INSERT INTO accounts VALUES('alpha',0)");
                s.execute("INSERT INTO characters VALUES(1,'멋진용사',0,55),(2,'GM',100,1000),(3,'한글💡테스트',0,12)");
                s.execute("INSERT INTO character_items VALUES(1,40308,5010,0),(3,40308,200,0),(2,40308,6000,0),(1,400254,101,0),(3,600254,95,0)");
                s.execute("INSERT INTO character_warehouse VALUES('alpha',40308,900),('alpha',400254,200),('alpha',600254,100)");
                s.execute("INSERT INTO kda VALUES(1,'한글용사',400,0,'true'),(2,'Test',100,22,'false')");
                var items=CObjectDB.LoadItem();
                s.execute("INSERT INTO character_items VALUES(1,"+items._weapons.keys()[0]+",1,9),(3,"+items._armors.keys()[0]+",1,3)");
            }
            pc=new Player();Config.랭킹순위=8;
            for(String zone:List.of("Asia/Seoul","GMT-12:00","no-such-zone")) {
                Config.TIME_ZONE=zone;
                for(int n=0;n<=9;n++) {
                    exercise(0,n);exercise(2,n);
                    if(n<=3)exercise(1,n);
                }
                exercise(3,0);
            }
            for(int t=0;t<=3;t++)failures(t);
            check(pool.getHikariPoolMXBean().getActiveConnections()==0,"pool still active");
            System.out.println("frames="+frames+" sha256="+HexFormat.of().formatHex(digest.digest()));
        }
    }
}
