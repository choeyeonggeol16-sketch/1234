package l1j.server.server.model.world.residence;

import java.lang.management.ManagementFactory;
import java.sql.*;
import java.util.concurrent.*;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;

public final class AuctionSnapshotTest {
    static volatile int observed;
    static void publication()throws Exception{
        var board=new L1AuctionBoard();
        var first=new AuctionInfo(120001,"first",1,100);
        var second=new AuctionInfo(120002,"second",2,200);
        board.publishBid(first);
        var gate=new CyclicBarrier(4);
        var tasks=new Future<?>[4];
        int n=250000;
        try(var pool=Executors.newFixedThreadPool(4)){
            for(int i=0;i<4;i++){
                final int id=i;
                tasks[i]=pool.submit(()->{
                    gate.await();
                    for(int j=0;j<n;j++){
                        if(id<2) board.publishBid(((id+j)&1)==0?first:second);
                        else{
                            AuctionInfo bid=board.currentBid();
                            if(!bid.equals(first) && !bid.equals(second))throw new AssertionError("mixed bid");
                        }
                    }
                    return null;
                });
            }
            for(var task:tasks)task.get();
        }
        System.out.println("published=500000 observed=500000 mixed=0");
    }
    static boolean copyAndCheck(AuctionBoardTable table,int bidder,int clan){
        for(var row:table.getAuctionBoardTableList()){
            if(row.getBidderId()==bidder || row.getBidderClanId()==clan)return true;
        }
        return false;
    }
    static long allocations(AuctionBoardTable table,boolean copy,int checks){
        var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long start=mx.getCurrentThreadAllocatedBytes();
        int count=0;
        for(int i=0;i<checks;i++){
            if(copy?copyAndCheck(table,1_000_000+i,1_000_000+i):table.isInAuction(1_000_000+i,1_000_000+i))count++;
        }
        observed=count;
        return mx.getCurrentThreadAllocatedBytes()-start;
    }
    static void lookup()throws Exception{
        final String url="jdbc:h2:mem:auctionlookup;MODE=MySQL";
        try(var pool=new HikariDataSource();var db=DriverManager.getConnection(url);var s=db.createStatement()){
            pool.setJdbcUrl(url);pool.setMaximumPoolSize(2);
            var f=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");f.setAccessible(true);f.set(null,pool);
            s.execute("CREATE TABLE board_auction(house_id INT PRIMARY KEY,house_name VARCHAR,house_area INT,deadline TIMESTAMP,price INT,location VARCHAR,old_owner VARCHAR,old_owner_id INT,bidder VARCHAR,bidder_id INT,auction_id BIGINT,opening_price INT,seller_clan_id INT,bidder_clan_id INT)");
            var table=AuctionBoardTable.getInstance();
            for(int i=1;i<=250;i++){
                var b=new L1AuctionBoard();b.setHouseId(i);
                b.publishBid(new AuctionInfo(100000+i,"bidder"+i,i,10000+i));
                table.putCommitted(b);
            }
            for(int i=1;i<=250;i++){
                if(!table.isInAuction(i,99999) || !table.isInAuction(99999,10000+i))throw new AssertionError("missing bid");
            }
            for(int i=0;i<3;i++){allocations(table,true,2000);allocations(table,false,2000);}
            long old=allocations(table,true,10000), now=allocations(table,false,10000);
            if(observed!=0 || now>=old)throw new AssertionError("lookup allocation");
            System.out.println("boards=250 missChecks=10000 copyBytes="+old+" directBytes="+now);
        }
    }
    public static void main(String[] args)throws Exception{publication();lookup();}
}
