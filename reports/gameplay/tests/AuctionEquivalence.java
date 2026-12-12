package l1j.server.server.model.world.residence;

import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;

public final class AuctionEquivalence {
    static final String URL = "jdbc:h2:mem:auction;MODE=MySQL;DB_CLOSE_DELAY=-1";
    static final long FUTURE = 2_000_000_000_000L, PAST = 1_000_000_000_000L;
    static boolean after;
    static Class<?> domain;
    static void check(boolean test,String msg){ if(!test)throw new AssertionError(msg); }
    static Method access(Class<?> owner,String name,Class<?>...args)throws Exception{
        var m=owner.getDeclaredMethod(name,args);m.setAccessible(true);return m;
    }
    // H2 has no storage-engine column. Preserve the table-existence check, and
    // adapt the engine metadata query only. Every auction statement runs on H2.
    static Connection mysqlMetadata(Connection db){
        return (Connection) Proxy.newProxyInstance(AuctionEquivalence.class.getClassLoader(),new Class<?>[]{Connection.class},(p,m,args)->{
            if(m.getName().equals("prepareStatement") && args[0] instanceof String q && q.startsWith("SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES "))
                args[0]="SELECT LOWER(TABLE_NAME), 'InnoDB' FROM information_schema.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND LOWER(TABLE_NAME) IN "+q.substring(q.indexOf('(' ,q.indexOf(" IN ")));
            try{return m.invoke(db,args);}catch(InvocationTargetException ex){throw ex.getCause();}
        });
    }
    static void setup(Connection db)throws Exception{
        try(var st=db.createStatement()){
            st.execute("CREATE TABLE board_auction(house_id INT PRIMARY KEY,house_name VARCHAR,house_area INT,deadline TIMESTAMP,price INT,location VARCHAR,old_owner VARCHAR,old_owner_id INT,bidder VARCHAR,bidder_id INT,auction_id BIGINT,opening_price INT,seller_clan_id INT,bidder_clan_id INT)");
            st.execute("CREATE TABLE house(house_id INT PRIMARY KEY,is_on_sale INT,tax_deadline TIMESTAMP)");
            st.execute("CREATE TABLE characters(objid INT PRIMARY KEY)");
            st.execute("CREATE TABLE clan_data(clan_id INT PRIMARY KEY,leader_id INT,hashouse INT)");
            st.execute("CREATE TABLE character_pending_credits(credit_id VARCHAR PRIMARY KEY,char_id INT,amount INT,reason VARCHAR)");
            for(int i=10;i<=100;i+=10){
                int house=switch(i){case 10->1;case 40->3;case 60->4;default->0;};
                st.executeUpdate("INSERT INTO characters VALUES("+i+")");
                st.executeUpdate("INSERT INTO clan_data VALUES("+i*10+","+(i==80?81:i)+","+house+")");
            }
            for(int i=1;i<=7;i++)st.executeUpdate("INSERT INTO house VALUES("+i+",1,NULL)");
        }
        for(int i=1;i<=7;i++){
            int seller=switch(i){case 1->10;case 3->40;case 4->60;default->0;};
            int bidder=switch(i){case 3->50;case 5->80;case 6->70;default->0;};
            int price=bidder==0 ? 100000 : 155557;
            try(var ps=db.prepareStatement("INSERT INTO board_auction VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)")){
                ps.setInt(1,i);ps.setString(2,"집"+i);ps.setInt(3,i*7);
                ps.setTimestamp(4,new Timestamp(i==1||i==7?FUTURE:PAST));
                ps.setInt(5,price);ps.setString(6,"방"+i);ps.setString(7,seller==0?"":"s"+seller);
                ps.setInt(8,seller);ps.setString(9,bidder==0?"":"b"+bidder);ps.setInt(10,bidder);
                ps.setLong(11,9000+i);ps.setInt(12,100000);ps.setInt(13,seller*10);ps.setInt(14,bidder*10);
                ps.executeUpdate();
            }
        }
    }
    static AuctionBoardTable load()throws Exception{
        var ctor=AuctionBoardTable.class.getDeclaredConstructor();ctor.setAccessible(true);return ctor.newInstance();
    }
    static boolean participating(AuctionBoardTable boards,int bidder,int clan)throws Exception{
        if(after)return (boolean)access(boards.getClass(),"isInAuction",int.class,int.class).invoke(boards,bidder,clan);
        for(var b:boards.getAuctionBoardTableList())if(b.getBidderId()==bidder || b.getBidderClanId()==clan)return true;
        return false;
    }
    static long deadline(int days){
        var c=Calendar.getInstance(TimeZone.getTimeZone(Config.TIME_ZONE));c.add(Calendar.DATE,days);
        c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        return c.getTimeInMillis();
    }
    static String describe(L1AuctionBoard b){
        return b.getHouseId()+"/"+b.getHouseName()+"/"+b.getHouseArea()+"/"+b.getLocation()+"/"+
            b.getOpeningPrice()+"/"+b.getPrice()+"/"+b.getOldOwner()+"/"+b.getOldOwnerId()+"/"+
            b.getSellerClanId()+"/"+b.getBidder()+"/"+b.getBidderId()+"/"+b.getBidderClanId();
    }
    static void listing()throws Exception{
        var house=new L1House();house.setHouseId(88);house.setHouseName("한옥");house.setHouseArea(13);house.setLocation("마을");
        var make=access(after?domain:L1AuctionTransaction.class,after?"open":"boardFor",L1House.class,int.class);
        var entry=(L1AuctionBoard)make.invoke(null,house,100000);
        check(entry.getAuctionId()>0 && entry.getDeadline().getTimeInMillis()==deadline(1),"listing deadline");
        check(L1AuctionTransaction.validRound(entry),"opening");
        System.out.println("listing="+describe(entry));
        entry.setBidderId(22);entry.setBidderClanId(220);entry.setPrice(120000);entry.setBidder("입찰자");
        check(L1AuctionTransaction.validRound(entry) && entry.getBidderId()==22 && entry.getBidderClanId()==220 &&
                entry.getPrice()==120000 && entry.getBidder().equals("입찰자"),"old setters");
        entry.setSellerClanId(220);entry.setOldOwnerId(23);
        check(!L1AuctionTransaction.validRound(entry),"self sale");
        entry.setSellerClanId(230);entry.setDeadline(null);
        check(!L1AuctionTransaction.validRound(entry),"null deadline");
        System.out.println("legacy getters/setters and invalid listing checks passed");
    }
    interface Action {void run()throws Exception;}
    static void reject(Connection db,String name,Action action)throws Exception{
        try{action.run();throw new AssertionError("accepted: "+name);}
        catch(SQLException expected){db.rollback();System.out.println(name+"="+expected.getMessage());}
    }
    static String rows(Connection db,String query)throws Exception{
        StringJoiner data=new StringJoiner(" ");
        try(var s=db.createStatement();var r=s.executeQuery(query)){
            while(r.next()){
                var row=new StringJoiner("/");
                for(int i=1;i<=r.getMetaData().getColumnCount();i++)row.add(r.getString(i));
                data.add(row.toString());
            }
        }
        return data.toString();
    }
    static void test(Connection db)throws Exception{
        db.setAutoCommit(false);
        var table=load();
        check(table.getAuctionBoardTableList().size()==7,"loaded");
        for(int i=1;i<=7;i++)check(L1AuctionTransaction.validRound(table.getAuctionBoardTable(i)),"valid board");
        check(participating(table,50,999) && participating(table,999,800) && !participating(table,11,110),"participation");
        System.out.println("loaded=7 bid lookup matched by payer, clan and absent");
        var b=table.getAuctionBoardTable(1);
        reject(db,"stale-id",()->L1AuctionTransaction.placeBid(db,b,9133,20,200,"new",101000));
        reject(db,"low-bid",()->L1AuctionTransaction.placeBid(db,b,9001,20,200,"new",100000));
        reject(db,"seller",()->L1AuctionTransaction.placeBid(db,b,9001,10,100,"s10",100010));
        reject(db,"too-late",()->L1AuctionTransaction.placeBid(db,table.getAuctionBoardTable(2),9002,20,200,"late",110000));
        reject(db,"future-close",()->L1AuctionTransaction.settle(db,b,FUTURE));
        L1AuctionTransaction.placeBid(db,b,9001,20,200,"first",110000);db.commit();
        reject(db,"stale-row",()->L1AuctionTransaction.placeBid(db,b,9001,30,300,"second",120000));
        reject(db,"duplicate",()->L1AuctionTransaction.placeBid(db,table.getAuctionBoardTable(7),9007,20,200,"other",120000));
        var next=load().getAuctionBoardTable(1);
        L1AuctionTransaction.placeBid(db,next,9001,30,300,"second",120000);db.commit();
        var won=load().getAuctionBoardTable(1);
        check(won.getBidderId()==30 && won.getBidderClanId()==300 && won.getPrice()==120000 && won.getBidder().equals("second"),"bid image");
        System.out.println("outbid="+describe(won));
        for(int i=2;i<=6;i++){
            var board=table.getAuctionBoardTable(i);
            var result=L1AuctionTransaction.settle(db,board,PAST);
            db.commit();
            check(result.sold()==(i==3||i==6) && result.relist()==(i==2||i==5),"settlement");
            check(result.nextDeadline()==deadline(result.relist()?1:Config.HOUSE_TAX_INTERVAL),"settlement deadline");
            System.out.println("settle="+i+" sold="+result.sold()+" relist="+result.relist()+" credit="+result.creditRecipient());
            var loaded=load().getAuctionBoardTable(i);
            if(result.relist()){
                check(loaded.getAuctionId()==result.auctionId() && loaded.getAuctionId()!=board.getAuctionId()
                    && loaded.getPrice()==100000 && loaded.getBidderId()==0 && loaded.getDeadline().getTimeInMillis()==result.nextDeadline(),"fresh row");
                if(after){
                    var copy=(L1AuctionBoard)access(domain,"relist",L1AuctionBoard.class,long.class,int.class,Calendar.class)
                            .invoke(null,board,result.auctionId(),board.getOpeningPrice(),loaded.getDeadline());
                    check(copy!=board && copy.getAuctionId()==loaded.getAuctionId() && describe(copy).equals(describe(loaded))
                        && copy.getDeadline().equals(loaded.getDeadline()),"fresh in-memory round vs SQL");
                }
                reject(db,"stale-relist-"+i,()->L1AuctionTransaction.settle(db,board,PAST));
            }else check(loaded==null,"retired row");
        }
        var credits=rows(db,"SELECT char_id, amount, reason FROM character_pending_credits ORDER BY char_id");
        check(credits.equals("20/110000/AUCTION_REFUND 40/140001/AUCTION_PROCEEDS 80/155557/AUCTION_REFUND"),"credits "+credits);
        System.out.println("credits="+credits);
        var owners=rows(db,"SELECT clan_id,hashouse FROM clan_data WHERE hashouse<>0 ORDER BY clan_id");
        check(owners.equals("100/1 500/3 600/4 700/6"),"owners "+owners);
        System.out.println("owners="+owners);
    }
    public static void main(String[] args)throws Exception{
        after="after".equals(args[0]);
        if(after)domain=Class.forName(AuctionEquivalence.class.getPackageName()+".CAuctionAgit");
        Config.TIME_ZONE="Asia/Seoul";Config.HOUSE_TAX_INTERVAL=10;
        try(var pool=new HikariDataSource();var db=DriverManager.getConnection(URL)){
            pool.setJdbcUrl(URL);pool.setMaximumPoolSize(3);
            Field f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");f.setAccessible(true);f.set(null,pool);
            setup(db);listing();test(mysqlMetadata(db));
        }
    }
}
