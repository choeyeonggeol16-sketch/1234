package l1j.server.server.model.world.residence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1PendingCredit;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;

/** Existing auction actions share one CacheD resource lane and receipt engine. */
public final class L1AuctionTransaction {
    public static final int ORDER_KEY=CacheD.accountOrderKey("$auction-global");
    private static final Logger LOG=Logger.getLogger(L1AuctionTransaction.class.getName());
    private static final AtomicBoolean RELOADING = new AtomicBoolean();
    private L1AuctionTransaction() {}

    // Reload never waits on a CIO callback. Set the gate before inspecting
    // CacheD, and recheck it in each writer after reserving ORDER_KEY.
    static void reloadTables(Runnable reload) {
        if (!RELOADING.compareAndSet(false, true)) throw new IllegalStateException("Residence reload in progress");
        try {
            if (!CacheD.getInstance().isWarehouseOwnerIdle(ORDER_KEY))
                throw new IllegalStateException("Residence transaction in progress");
            reload.run();
        } finally {
            RELOADING.set(false);
        }
    }

    private static boolean currentHouse(L1House house) {
        return !RELOADING.get() && HouseTable.getInstance().getHouseTable(house.getHouseId()) == house;
    }

    private record Round(int houseId, long id, long deadline, int opening, int price,
            int sellerId, int sellerClan, int payerId, int bidderClan) {
        static Round capture(L1AuctionBoard board) {
            synchronized (board) {
                Calendar deadline = board.getDeadline();
                return new Round(board.getHouseId(), board.getAuctionId(),
                        deadline == null ? 0L : deadline.getTimeInMillis(), board.getOpeningPrice(),
                        board.getPrice(), board.getOldOwnerId(), board.getSellerClanId(),
                        board.getBidderId(), board.getBidderClanId());
            }
        }

        boolean valid() {
            return houseId > 0 && id > 0 && deadline > 0 && opening > 0 && price >= opening
                    && price <= CInventory.MAX_AMOUNT && sellerId >= 0 && sellerClan >= 0
                    && (sellerId == 0) == (sellerClan == 0)
                    && (payerId == 0 ? bidderClan == 0 && price == opening
                                     : payerId > 0 && bidderClan > 0 && payerId != sellerId && bidderClan != sellerClan);
        }

        void lock(Connection con) throws SQLException {
            if (con.getAutoCommit() || !valid()) throw new SQLException("Invalid auction transaction");
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT auction_id,deadline,opening_price,price,old_owner_id,seller_clan_id,bidder_id,bidder_clan_id "
                    + "FROM board_auction WHERE house_id=? FOR UPDATE")) {
                ps.setInt(1, houseId);
                try (ResultSet row = ps.executeQuery()) {
                    if (!row.next() || row.getLong(1) != id || !new Timestamp(deadline).equals(row.getTimestamp(2))
                            || row.getInt(3) != opening || row.getInt(4) != price || row.getInt(5) != sellerId
                            || row.getInt(6) != sellerClan || row.getInt(7) != payerId || row.getInt(8) != bidderClan)
                        throw new CTransaction.ReceiptRejectedException("Auction round changed");
                }
            }
            try (PreparedStatement ps = con.prepareStatement("SELECT is_on_sale FROM house WHERE house_id=? FOR UPDATE")) {
                ps.setInt(1, houseId);
                try (ResultSet row = ps.executeQuery()) {
                    if (!row.next() || row.getInt(1) != 1) throw new SQLException("House not listed");
                }
            }
        }
    }

    static boolean validRound(L1AuctionBoard board) { return Round.capture(board).valid(); }

    // The legacy migration assigns a house number only to its initial round.
    private static long newRoundId(long previous) {
        long id;
        do { id = GameRandom.secureToken() | (1L << 32); } while (id == previous);
        return id;
    }

    public static void bid(L1PcInstance pc, int houseId, int amount, long expectedAuctionId) {
        if (pc == null || expectedAuctionId <= 0 || amount <= 0 || amount > CInventory.MAX_AMOUNT) return;
        final L1Clan clan = pc.getClan();
        if (clan == null || !pc.isCrown() || pc.getLevel() < 15 || clan.getLeaderId() != pc.getId()
                || pc.getClanid() != clan.getClanId() || clan.getHouseId() != 0) return;
        final AuctionBoardTable boards = AuctionBoardTable.getInstance();
        final L1AuctionBoard board = boards.getAuctionBoardTable(houseId);
        if (board == null) return;
        final Round round = Round.capture(board);
        final int bidder = pc.getId(), clanId = clan.getClanId();
        final String name = pc.getName();
        if (round.id != expectedAuctionId || round.deadline <= System.currentTimeMillis()
                || amount <= round.price || bidder == round.sellerId || clanId == round.sellerClan) return;
        for (L1AuctionBoard existing : boards.getAuctionBoardTableList())
            if (existing.getBidderId() == bidder || existing.getBidderClanId() == clanId) return;
        try (L1InventoryTransaction tx = L1InventoryTransaction.begin(pc, ORDER_KEY)) {
            if (RELOADING.get() || boards != AuctionBoardTable.getInstance()
                    || boards.getAuctionBoardTable(houseId) != board || !round.equals(Round.capture(board))) return;
            if (!tx.debit(40308, amount)) return;
            tx.sql(con -> placeBid(con, round, expectedAuctionId, bidder, clanId, name, amount));
            tx.commit(() -> {
                synchronized (board) {
                    if (AuctionBoardTable.getInstance() != boards || boards.getAuctionBoardTable(houseId) != board
                            || !round.equals(Round.capture(board)))
                        throw new IllegalStateException("Auction memory changed after commit");
                    board.setPrice(amount);
                    board.setBidder(name);
                    board.setBidderId(bidder);
                    board.setBidderClanId(clanId);
                }
                if (round.payerId > 0) L1PendingCredit.notifyOnline(round.payerId);
            });
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "입찰을 완료하지 못했습니다. 잔액을 확인해 주세요.");
        }
    }

    static void placeBid(Connection con, L1AuctionBoard board, long expectedAuctionId,
            int bidderId, int bidderClanId, String name, int amount) throws SQLException {
        placeBid(con, Round.capture(board), expectedAuctionId, bidderId, bidderClanId, name, amount);
    }

    private static void placeBid(Connection con, Round round, long expectedAuctionId,
            int bidderId, int bidderClanId, String name, int amount) throws SQLException {
        if (round.id != expectedAuctionId || bidderId <= 0 || bidderClanId <= 0
                || bidderId == round.sellerId || bidderClanId == round.sellerClan
                || amount <= round.price || amount > CInventory.MAX_AMOUNT)
            throw new CTransaction.ReceiptRejectedException("Invalid auction bid");
        CTransaction.requireTransactionalTables(con, "board_auction", "clan_data", "house", "characters");
        round.lock(con);
        if (round.deadline <= System.currentTimeMillis() || !eligibleClan(con, bidderClanId, bidderId))
            throw new CTransaction.ReceiptRejectedException("Auction ended or bidder changed");
        if (!currentOwner(con, round.houseId).matches(round))
            throw new CTransaction.ReceiptRejectedException("Auction seller changed");
        requirePayer(con, bidderId);
        // A new leader cannot make a second outstanding bid for the same clan.
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT house_id FROM board_auction WHERE bidder_id=? OR bidder_clan_id=? LIMIT 1 FOR UPDATE")) {
            ps.setInt(1, bidderId);
            ps.setInt(2, bidderClanId);
            try (ResultSet rows = ps.executeQuery()) {
                if (rows.next()) throw new CTransaction.ReceiptRejectedException("Auction bidder already active");
            }
        }
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE board_auction SET price=?,bidder=?,bidder_id=?,bidder_clan_id=? "
                + "WHERE house_id=? AND auction_id=? AND deadline>NOW()")) {
            ps.setInt(1, amount); ps.setString(2, name); ps.setInt(3, bidderId); ps.setInt(4, bidderClanId);
            ps.setInt(5, round.houseId); ps.setLong(6, round.id);
            if (ps.executeUpdate() != 1) throw new CTransaction.ReceiptRejectedException("Auction closed");
        }
        if (round.payerId > 0) L1PendingCredit.prepare(round.payerId, round.price, "AUCTION_REFUND").apply(con);
    }

    private static void requirePayer(Connection con, int payerId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT objid FROM characters WHERE objid=? FOR UPDATE")) {
            ps.setInt(1, payerId);
            try (ResultSet rows = ps.executeQuery()) {
                if (!rows.next()) throw new SQLException("Auction bidder missing");
            }
        }
    }

    private record HouseOwner(int clanId, int leaderId) {
        boolean matches(Round round) { return clanId == round.sellerClan && leaderId == round.sellerId; }
    }

    private static HouseOwner currentOwner(Connection con, int houseId) throws SQLException {
        int ownerClan = 0, ownerLeader = 0;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT clan_id,leader_id FROM clan_data WHERE hashouse=? FOR UPDATE")) {
            ps.setInt(1, houseId);
            try (ResultSet rows = ps.executeQuery()) {
                if (rows.next()) {
                    ownerClan = rows.getInt(1);
                    ownerLeader = rows.getInt(2);
                    if (ownerClan <= 0 || rows.next()) throw new SQLException("Ambiguous house owner");
                }
            }
        }
        return new HouseOwner(ownerClan, ownerLeader);
    }

    private static boolean eligibleClan(Connection con, int clanId, int leaderId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT leader_id,hashouse FROM clan_data WHERE clan_id=? FOR UPDATE")) {
            ps.setInt(1, clanId);
            try (ResultSet rows = ps.executeQuery()) {
                return rows.next() && rows.getInt(1) == leaderId && rows.getInt(2) == 0;
            }
        }
    }
    public static void list(L1PcInstance pc,L1House house,int price) {
        if(pc==null || house==null || price<100000 || price>=CInventory.MAX_AMOUNT || pc.getClan()==null
                || pc.getClan().getLeaderId()!=pc.getId() || pc.getClan().getHouseId()!=house.getHouseId() || house.isOnSale())return;
        L1AuctionBoard board=boardFor(house,price);board.setOldOwner(pc.getName());board.setOldOwnerId(pc.getId());
        board.setSellerClanId(pc.getClanid());
        final int seller = pc.getId();
        try(L1InventoryTransaction tx=L1InventoryTransaction.begin(pc,ORDER_KEY)) {
            if (!currentHouse(house) || house.isOnSale()) return;
            tx.requireTables("board_auction","house","clan_data");
            tx.sql(con->{
                try(PreparedStatement ps=con.prepareStatement("SELECT hashouse FROM clan_data WHERE leader_id=? AND clan_id=? FOR UPDATE")) {
                    ps.setInt(1,seller); ps.setInt(2,board.getSellerClanId());
                    try(ResultSet rows=ps.executeQuery()){if(!rows.next() || rows.getInt(1)!=house.getHouseId())throw new SQLException("House ownership changed");}
                }
                insert(con,board);
                try(PreparedStatement ps=con.prepareStatement("UPDATE house SET is_on_sale=1,is_purchase_basement=1 WHERE house_id=? AND is_on_sale=0")) {
                    ps.setInt(1,house.getHouseId());if(ps.executeUpdate()!=1)throw new SQLException("House already on auction");
                }
            });
            tx.commit(()->{
                house.setOnSale(true);
                house.setPurchaseBasement(true);
                AuctionBoardTable.getInstance().putCommitted(board);
                CWorldAgitTimer.houseChanged(house.getHouseId());
            });
        } catch(RuntimeException failure){SC_SystemMessage.send(pc,"경매 등록을 완료하지 못했습니다.");}
    }
    private static L1AuctionBoard boardFor(L1House house,int price) {
        L1AuctionBoard b=new L1AuctionBoard();b.setHouseId(house.getHouseId());b.setHouseName(house.getHouseName());
        b.setHouseArea(house.getHouseArea());b.setLocation(house.getLocation());b.setPrice(price);
        Calendar deadline=Calendar.getInstance(java.util.TimeZone.getTimeZone(Config.TIME_ZONE));deadline.add(Calendar.DATE,1);
        deadline.set(Calendar.MINUTE,0);deadline.set(Calendar.SECOND,0);deadline.set(Calendar.MILLISECOND,0);
        b.setAuctionId(newRoundId(0L));b.setOpeningPrice(price);
        b.setDeadline(deadline);b.setOldOwner("");b.setOldOwnerId(0);b.setBidder("");b.setBidderId(0);return b;
    }
    private static void insert(java.sql.Connection con,L1AuctionBoard b)throws SQLException {
        if (!validRound(b)) throw new SQLException("Invalid auction listing");
        try(PreparedStatement ps=con.prepareStatement("INSERT INTO board_auction "
                +"(house_id,house_name,house_area,deadline,price,location,old_owner,old_owner_id,bidder,bidder_id,auction_id,opening_price,seller_clan_id,bidder_clan_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
            ps.setInt(1,b.getHouseId());ps.setString(2,b.getHouseName());ps.setInt(3,b.getHouseArea());
            ps.setTimestamp(4,new Timestamp(b.getDeadline().getTimeInMillis()));ps.setInt(5,b.getPrice());ps.setString(6,b.getLocation());
            ps.setString(7,b.getOldOwner());ps.setInt(8,b.getOldOwnerId());ps.setString(9,b.getBidder());ps.setInt(10,b.getBidderId());
            ps.setLong(11,b.getAuctionId());ps.setInt(12,b.getOpeningPrice());ps.setInt(13,b.getSellerClanId());ps.setInt(14,b.getBidderClanId());
            if(ps.executeUpdate()!=1)throw new SQLException("Auction insert failed");
        }
    }
    /** Rename uses the same CacheD global house/auction lane, not JDBC on the
     * CIO owner. Ownership and the original name are checked inside COMMIT.
     */
    public static void renameHouse(L1PcInstance pc, int houseId, String name) {
        if (pc == null || name == null || name.isEmpty() || name.length() > 16 || houseId <= 0)
            return;
        final L1Clan clan = pc.getClan();
        if (!pc.isCrown() || clan == null || clan.getLeaderId() != pc.getId()
                || clan.getHouseId() != houseId) {
            SC_SystemMessage.send(pc, "아지트 이름 변경 권한이 없습니다.");
            return;
        }
        final int clanId = clan.getClanId();
        final HouseTable houses = HouseTable.getInstance();
        final L1House house = houses.getHouseTable(houseId);
        if (house == null || house.isOnSale()) {
            SC_SystemMessage.send(pc, "아지트 이름을 변경할 수 없습니다.");
            return;
        }
        final String originalName = house.getHouseName();
        if (java.util.Objects.equals(originalName, name)) return;
        try (L1InventoryTransaction tx = L1InventoryTransaction.begin(pc, ORDER_KEY)) {
            if (!currentHouse(house)) return;
            tx.requireTables("house", "clan_data");
            tx.sql(con -> {
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE house SET house_name=? WHERE house_id=? AND house_name=? "
                        + "AND is_on_sale=0 AND EXISTS (SELECT 1 FROM clan_data "
                        + "WHERE clan_id=? AND leader_id=? AND hashouse=?)")) {
                    ps.setString(1, name);
                    ps.setInt(2, houseId);
                    ps.setString(3, originalName);
                    ps.setInt(4, clanId);
                    ps.setInt(5, pc.getId());
                    ps.setInt(6, houseId);
                    if (ps.executeUpdate() != 1)
                        throw new SQLException("House rename owner/state before-image changed");
                }
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc, "아지트 이름 변경을 완료하지 못했습니다."));
            tx.commit(() -> {
                if (HouseTable.getInstance() != houses || houses.getHouseTable(houseId) != house
                        || pc.getClan() != clan || pc.getClanid() != clanId
                        || clan.getLeaderId() != pc.getId() || clan.getHouseId() != houseId
                        || house.isOnSale() || !java.util.Objects.equals(originalName, house.getHouseName()))
                    throw new IllegalStateException("House rename memory preimage changed after COMMIT");
                house.setHouseName(name);
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "House rename not admitted houseId=" + houseId, failure);
            SC_SystemMessage.send(pc, "아지트 이름 변경을 시작하지 못했습니다.");
        }
    }

    /** Basement purchase and currency debit must commit in the same durable receipt. */
    public static boolean upgradeBasement(L1PcInstance pc, L1House house) {
        if (pc == null || house == null || !pc.isCrown() || pc.getClan() == null)
            return false;
        final int houseId = house.getHouseId(), clanId = pc.getClanid();
        final HouseTable houses = HouseTable.getInstance();
        if (clanId <= 0 || pc.getClan().getLeaderId() != pc.getId()
                || pc.getClan().getHouseId() != houseId
                || houses.getHouseTable(houseId) != house
                || house.isOnSale() || house.isPurchaseBasement())
            return false;
        try (L1InventoryTransaction tx = L1InventoryTransaction.begin(pc, ORDER_KEY)) {
            if (!currentHouse(house) || !tx.debit(40308, 5000000)) return false;
            tx.requireTables("house", "clan_data");
            tx.sql(con -> {
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT leader_id,hashouse FROM clan_data WHERE clan_id=? FOR UPDATE")) {
                    ps.setInt(1, clanId);
                    try (ResultSet rows = ps.executeQuery()) {
                        if (!rows.next() || rows.getInt(1) != pc.getId()
                                || rows.getInt(2) != houseId)
                            throw new SQLException("Basement owner/leader changed");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE house SET is_purchase_basement=1 WHERE house_id=? "
                        + "AND is_purchase_basement=0 AND is_on_sale=0")) {
                    ps.setInt(1, houseId);
                    if (ps.executeUpdate() != 1)
                        throw new SQLException("Basement state changed");
                }
            });
            tx.commit(() -> {
                if (HouseTable.getInstance() != houses || houses.getHouseTable(houseId) != house
                        || pc.getClan() == null || pc.getClanid() != clanId
                        || pc.getClan().getLeaderId() != pc.getId()
                        || pc.getClan().getHouseId() != houseId
                        || house.isOnSale() || house.isPurchaseBasement())
                    throw new IllegalStateException("Basement memory preimage changed after commit");
                house.setPurchaseBasement(true);
            });
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Basement purchase not admitted houseId=" + houseId, failure);
            return false;
        }
    }

    /** Tax payment and adena debit share one CacheD receipt. No live state
     * changes before the SQL commit; failed/ambiguous commits retain the gate.
     */
    public static void payTax(L1PcInstance pc,L1House house) {
        if(pc==null || house==null || pc.getClan()==null)return;
        final int houseId=house.getHouseId(),clanId=pc.getClanid();
        final HouseTable houses=HouseTable.getInstance();
        if(clanId<=0 || pc.getClan().getHouseId()!=houseId
                || houses.getHouseTable(houseId)!=house || house.isOnSale()
                || house.getTaxDeadline()==null)return;
        final Calendar check=Calendar.getInstance(java.util.TimeZone.getTimeZone(Config.TIME_ZONE));
        check.add(Calendar.DATE,3);
        check.set(Calendar.MINUTE,0);check.set(Calendar.SECOND,0);check.set(Calendar.MILLISECOND,0);
        if(house.getTaxDeadline().after(check))return;
        final long previous=house.getTaxDeadline().getTimeInMillis();
        final Calendar next=Calendar.getInstance(java.util.TimeZone.getTimeZone(Config.TIME_ZONE));
        next.add(Calendar.DATE,Config.HOUSE_TAX_INTERVAL);
        next.set(Calendar.MINUTE,0);next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0);
        try(L1InventoryTransaction tx=L1InventoryTransaction.begin(pc,ORDER_KEY)) {
            if (!currentHouse(house)) return;
            if(!tx.debit(40308,2000)) {SC_SystemMessage.send(pc,"아데나가 부족합니다.");return;}
            tx.requireTables("house","clan_data");
            tx.sql(con->{
                try(PreparedStatement ps=con.prepareStatement("SELECT hashouse FROM clan_data WHERE clan_id=? FOR UPDATE")) {
                    ps.setInt(1,clanId);
                    try(ResultSet rows=ps.executeQuery()) {
                        if(!rows.next() || rows.getInt(1)!=houseId)
                            throw new SQLException("Tax payer no longer owns house");
                    }
                }
                try(PreparedStatement ps=con.prepareStatement("UPDATE house SET tax_deadline=? "
                        +"WHERE house_id=? AND tax_deadline=? AND is_on_sale=0")) {
                    ps.setTimestamp(1,new Timestamp(next.getTimeInMillis()));
                    ps.setInt(2,houseId);ps.setTimestamp(3,new Timestamp(previous));
                    if(ps.executeUpdate()!=1)throw new SQLException("House tax deadline changed");
                }
            });
            tx.commit(()->{
                if(HouseTable.getInstance()!=houses || houses.getHouseTable(houseId)!=house
                        || pc.getClan()==null || pc.getClanid()!=clanId
                        || pc.getClan().getHouseId()!=houseId || house.isOnSale()
                        || house.getTaxDeadline()==null
                        || house.getTaxDeadline().getTimeInMillis()!=previous)
                    throw new IllegalStateException("House tax memory preimage changed after commit");
                house.setTaxDeadline(next);
                CWorldAgitTimer.houseChanged(houseId);
            });
        } catch(RuntimeException failure) {
            LOG.log(Level.WARNING,"House tax payment not admitted houseId="+houseId,failure);
            SC_SystemMessage.send(pc,"아지트 세금 납부를 완료하지 못했습니다.");
        }
    }
    /** Called on the existing house timer. Receipt contains foreclosure and listing. */
    static void foreclose(L1House house, long expectedDeadline) {
        final Calendar taxDeadline = house.getTaxDeadline();
        if(house.isOnSale() || taxDeadline==null || taxDeadline.getTimeInMillis()!=expectedDeadline
                || System.currentTimeMillis()<CWorldAgitTimer.nextMinuteAfter(expectedDeadline))return;
        final CWorld world=CWorld.getInstance();
        final HouseTable houses=HouseTable.getInstance();
        final AuctionBoardTable boards=AuctionBoardTable.getInstance();
        if(houses.getHouseTable(house.getHouseId())!=house
                || boards.getAuctionBoardTable(house.getHouseId())!=null)return;
        final boolean previousBasement=house.isPurchaseBasement();
        final List<ClanHouseImage> clans=clanImages(world,house.getHouseId(),0);
        final L1AuctionBoard board=boardFor(house,100000);
        final Timestamp previous=new Timestamp(expectedDeadline);
        final Calendar next=(Calendar)board.getDeadline().clone();next.add(Calendar.DATE,Config.HOUSE_TAX_INTERVAL);
        runTimer(world, houses, boards, house, null, con->{
            CTransaction.requireTransactionalTables(con,"house","board_auction","clan_data");
            try(PreparedStatement ps=con.prepareStatement("UPDATE house SET is_on_sale=1,is_purchase_basement=1,tax_deadline=? "
                    +"WHERE house_id=? AND is_on_sale=0 AND tax_deadline=? AND tax_deadline<NOW()")) {
                ps.setTimestamp(1,new Timestamp(next.getTimeInMillis()));ps.setInt(2,house.getHouseId());ps.setTimestamp(3,previous);
                if(ps.executeUpdate()!=1)throw new SQLException("Foreclosure preimage changed");
            }
            insert(con,board);
            try(PreparedStatement ps=con.prepareStatement("UPDATE clan_data SET hashouse=0 WHERE hashouse=?")){ps.setInt(1,house.getHouseId());ps.executeUpdate();}
        },()->{
            verifyTimerImage(houses,boards,house,null);
            if(house.isOnSale() || house.isPurchaseBasement()!=previousBasement
                    || house.getTaxDeadline()==null
                    || house.getTaxDeadline().getTimeInMillis()!=previous.getTime())
                throw new IllegalStateException("Foreclosure memory preimage changed");
            verifyClanImages(world,clans,house.getHouseId(),0);
            house.setOnSale(true);house.setPurchaseBasement(true);house.setTaxDeadline(next);
            for(ClanHouseImage image:clans)image.clan.setHouseId(0);
            boards.putCommitted(board);
            CWorldAgitTimer.houseChanged(house.getHouseId());
        });
    }
    record Settlement(boolean sold, boolean relist, long auctionId, int creditRecipient, long nextDeadline) {}

    static Settlement settle(Connection con, L1AuctionBoard board, long expectedDeadline) throws SQLException {
        return settle(con, Round.capture(board), expectedDeadline);
    }

    private static Settlement settle(Connection con, Round round, long expectedDeadline) throws SQLException {
        CTransaction.requireTransactionalTables(con, "house", "board_auction", "clan_data", "characters");
        round.lock(con);
        if (round.deadline != expectedDeadline || round.deadline > System.currentTimeMillis())
            throw new CTransaction.ReceiptRejectedException("Auction deadline changed");
        final HouseOwner owner = currentOwner(con, round.houseId);
        final int ownerClan = owner.clanId;
        final boolean sold = round.payerId > 0 && owner.matches(round)
                && eligibleClan(con, round.bidderClan, round.payerId);
        final boolean relist = !sold && ownerClan == 0;
        final Calendar next = Calendar.getInstance(java.util.TimeZone.getTimeZone(Config.TIME_ZONE));
        next.add(Calendar.DATE, relist ? 1 : Config.HOUSE_TAX_INTERVAL);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        final long nextRound = relist ? newRoundId(round.id) : 0;
        int recipient = 0;

        if (sold) {
            // Never award a property against a dangling payer ID. The credit
            // path independently requires that the recipient still exists.
            requirePayer(con, round.payerId);
            if (ownerClan != 0) {
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE clan_data SET hashouse=0 WHERE clan_id=? AND hashouse=?")) {
                    ps.setInt(1, ownerClan); ps.setInt(2, round.houseId);
                    if (ps.executeUpdate() != 1) throw new SQLException("Auction seller changed");
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE clan_data SET hashouse=? WHERE clan_id=? AND leader_id=? AND hashouse=0")) {
                ps.setInt(1, round.houseId); ps.setInt(2, round.bidderClan); ps.setInt(3, round.payerId);
                if (ps.executeUpdate() != 1) throw new SQLException("Auction winner changed");
            }
            int proceeds = (int) ((long) round.price * 9 / 10);
            if (round.sellerId > 0 && proceeds > 0) {
                recipient = round.sellerId;
                L1PendingCredit.prepare(recipient, proceeds, "AUCTION_PROCEEDS").apply(con);
            }
        } else if (round.payerId > 0) {
            // Credit the payer even if that character now leads a different clan.
            recipient = round.payerId;
            L1PendingCredit.prepare(recipient, round.price, "AUCTION_REFUND").apply(con);
        }

        // The credit and the retirement of the locked round are inseparable.
        if (relist) {
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE board_auction SET auction_id=?,deadline=?,price=opening_price,old_owner='',old_owner_id=0,"
                    + "seller_clan_id=0,bidder='',bidder_id=0,bidder_clan_id=0 WHERE house_id=? AND auction_id=?")) {
                ps.setLong(1, nextRound); ps.setTimestamp(2, new Timestamp(next.getTimeInMillis()));
                ps.setInt(3, round.houseId); ps.setLong(4, round.id);
                if (ps.executeUpdate() != 1) throw new SQLException("Auction relist changed");
            }
        } else {
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE house SET is_on_sale=0,tax_deadline=? WHERE house_id=? AND is_on_sale=1")) {
                ps.setTimestamp(1, new Timestamp(next.getTimeInMillis())); ps.setInt(2, round.houseId);
                if (ps.executeUpdate() != 1) throw new SQLException("House settlement changed");
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM board_auction WHERE house_id=? AND auction_id=?")) {
                ps.setInt(1, round.houseId); ps.setLong(2, round.id);
                if (ps.executeUpdate() != 1) throw new SQLException("Auction retirement changed");
            }
        }
        return new Settlement(sold, relist, nextRound, recipient, next.getTimeInMillis());
    }

    static void expire(L1AuctionBoard board, long expectedDeadline) {
        final Round round = Round.capture(board);
        if (round.deadline != expectedDeadline
                || System.currentTimeMillis() < CWorldAgitTimer.nextMinuteAfter(expectedDeadline)) return;
        final CWorld world = CWorld.getInstance();
        final HouseTable houses = HouseTable.getInstance();
        final AuctionBoardTable boards = AuctionBoardTable.getInstance();
        final int houseId = round.houseId;
        final L1House house = houses.getHouseTable(houseId);
        if (house == null || !house.isOnSale() || boards.getAuctionBoardTable(houseId) != board) return;
        final boolean previousBasement = house.isPurchaseBasement();
        final Long previousTax = house.getTaxDeadline() == null ? null : house.getTaxDeadline().getTimeInMillis();
        final List<ClanHouseImage> clans = clanImages(world, houseId, round.payerId);
        final Settlement[] receipt = new Settlement[1];
        runTimer(world, houses, boards, house, board, con -> receipt[0] = settle(con, round, expectedDeadline), () -> {
            verifyTimerImage(houses, boards, house, board);
            if (!round.equals(Round.capture(board)) || !house.isOnSale()
                    || house.isPurchaseBasement() != previousBasement
                    || !java.util.Objects.equals(previousTax,
                        house.getTaxDeadline() == null ? null : house.getTaxDeadline().getTimeInMillis()))
                throw new IllegalStateException("Auction settlement memory preimage changed");
            Settlement result = receipt[0];
            Calendar next = Calendar.getInstance(java.util.TimeZone.getTimeZone(Config.TIME_ZONE));
            next.setTimeInMillis(result.nextDeadline);
            if (result.relist) {
                // Replace the object, so a queued callback for the previous sale cannot target this one.
                L1AuctionBoard fresh = new L1AuctionBoard();
                fresh.setHouseId(houseId);
                fresh.setHouseName(board.getHouseName());
                fresh.setHouseArea(board.getHouseArea());
                fresh.setLocation(board.getLocation());
                fresh.setAuctionId(result.auctionId);
                fresh.setDeadline(next);
                fresh.setOpeningPrice(round.opening);
                fresh.setPrice(round.opening);
                fresh.setOldOwner("");
                fresh.setBidder("");
                boards.putCommitted(fresh);
            } else {
                if (result.sold) {
                    verifyClanImages(world, clans, houseId, round.payerId);
                    L1Clan buyer = world.getClan(round.bidderClan);
                    L1Clan seller = round.sellerClan == 0 ? null : world.getClan(round.sellerClan);
                    if (buyer == null || buyer.getLeaderId() != round.payerId || buyer.getHouseId() != 0
                            || (round.sellerClan != 0 && (seller == null || seller.getHouseId() != houseId
                                    || seller.getLeaderId() != round.sellerId)))
                        throw new IllegalStateException("Winning clan memory unavailable");
                    if (seller != null) seller.setHouseId(0);
                    buyer.setHouseId(houseId);
                }
                house.setOnSale(false);
                house.setTaxDeadline(next);
                boards.removeCommitted(houseId);
                CWorldAgitTimer.houseChanged(houseId);
            }
            if (result.creditRecipient > 0) L1PendingCredit.notifyOnline(result.creditRecipient);
        }, round.payerId, round.sellerId);
    }

    private static final class ClanHouseImage {
        final L1Clan clan;
        final int houseId,leaderId;
        ClanHouseImage(L1Clan clan){this.clan=clan;houseId=clan.getHouseId();leaderId=clan.getLeaderId();}
    }
    private static List<ClanHouseImage> clanImages(CWorld world,int houseId,int bidder) {
        List<ClanHouseImage> images=new ArrayList<>();
        for(L1Clan clan:world.getAuctionClans(houseId,bidder))images.add(new ClanHouseImage(clan));
        return images;
    }
    private static void verifyClanImages(CWorld world,List<ClanHouseImage> images,int houseId,int bidder) {
        if(world.getAuctionClans(houseId,bidder).size()!=images.size())
            throw new IllegalStateException("Auction clan membership changed");
        for(ClanHouseImage image:images)
            if(world.getClan(image.clan.getClanId())!=image.clan || image.clan.getHouseId()!=image.houseId
                    || image.clan.getLeaderId()!=image.leaderId)
                throw new IllegalStateException("Auction clan memory preimage changed");
    }
    private static void verifyTimerImage(HouseTable houses,AuctionBoardTable boards,
            L1House house,L1AuctionBoard board) {
        if(HouseTable.getInstance()!=houses || AuctionBoardTable.getInstance()!=boards
                || houses.getHouseTable(house.getHouseId())!=house
                || boards.getAuctionBoardTable(house.getHouseId())!=board)
            throw new IllegalStateException("Auction world/table identity changed");
    }
    private static void runTimer(CWorld world, HouseTable houses, AuctionBoardTable boards, L1House row,
            L1AuctionBoard board, CTransaction.Mutation operation, Runnable apply, int... participants) {
        final int house = row.getHouseId();
        // A bid leader cannot complete a clan dismissal between COMMIT and world publication.
        int[] owners = java.util.Arrays.stream(participants)
                .filter(id -> id > 0 && id != ORDER_KEY && id != house).distinct().toArray();
        try(CacheD.WarehouseMove move=CacheD.beginEconomyMove(ORDER_KEY,house,owners)) {
            if (RELOADING.get()) return;
            verifyTimerImage(houses, boards, row, board);
            move.stageWarehouseSql(operation);
            // The timer remains an existing trigger only. Post-COMMIT game
            // metadata runs on the existing global CIO owner (shard 0), while
            // both CacheD resource lanes remain reserved until that owner ACK.
            move.commit(()->CIOThreadCallback.getInstance().completeWorldMutation(world,apply,failure->{
                move.finishOwnerApply(failure);
                if(failure!=null)LOG.log(Level.SEVERE,"Auction memory reconciliation required",failure);
            }));
        } catch(RuntimeException busy){LOG.log(Level.FINE,"Auction timer deferred",busy);}
    }
}
