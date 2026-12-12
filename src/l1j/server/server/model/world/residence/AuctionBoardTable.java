package l1j.server.server.model.world.residence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.Collection;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;

public class AuctionBoardTable {

	private static final Logger _log = Logger.getLogger(AuctionBoardTable.class.getName());

	private static volatile AuctionBoardTable _instance;

	public static AuctionBoardTable getInstance() {
		if (_instance == null) {
			synchronized (AuctionBoardTable.class) {
				if (_instance == null) {
					_instance = new AuctionBoardTable();
				}
			}
		}
		return _instance;
	}

    public static void reload() {
        CAuctionTransaction.reloadTables(() -> {
            final AuctionBoardTable loaded;
            synchronized (AuctionBoardTable.class) {
                _instance = loaded = new AuctionBoardTable();
            }
            CWorldAgitTimer.auctionsReloaded(loaded);
        });
    }

	private final java.util.concurrent.ConcurrentHashMap<Integer,CAuctionBoardData> _boards = new java.util.concurrent.ConcurrentHashMap<>();

	private Calendar timestampToCalendar(Timestamp ts) {
		if (ts == null) {
			return null;
		}
		Calendar cal = Calendar.getInstance();
		cal.setTimeInMillis(ts.getTime());
		return cal;
	}

	private AuctionBoardTable() {
		load();
	}

	private void load() {
		// This is a constructor-only load. Never publish a partial DB image.
		final java.util.HashMap<Integer, CAuctionBoardData> loaded = new java.util.HashMap<>();
		String sql = "SELECT house_id,house_name,house_area,deadline,price,location,old_owner,old_owner_id,bidder,bidder_id,"
                + "auction_id,opening_price,seller_clan_id,bidder_clan_id FROM board_auction ORDER BY house_id";
		try (Connection con = DatabaseFactory.getInstance().getConnection();
			 PreparedStatement pstm = con.prepareStatement(sql);
			 ResultSet rs = pstm.executeQuery()) {
			
			while (rs.next()) {
				CAuctionBoardData board = new CAuctionBoardData();
				board.setHouseId(rs.getInt(1));
				board.setHouseName(rs.getString(2));
				board.setHouseArea(rs.getInt(3));
				board.setDeadline(timestampToCalendar(rs.getTimestamp(4)));
				final int price = rs.getInt(5);
				board.setLocation(rs.getString(6));
				board.setOldOwner(rs.getString(7));
				board.setOldOwnerId(rs.getInt(8));
				final String bidder = rs.getString(9);
				final int bidderId = rs.getInt(10);
				board.setAuctionId(rs.getLong("auction_id"));
                board.setOpeningPrice(rs.getInt("opening_price"));
                board.setSellerClanId(rs.getInt("seller_clan_id"));
                board.publishBid(new AuctionInfo(price, bidder, bidderId, rs.getInt("bidder_clan_id")));
                if (!CAuctionTransaction.validRound(board) || loaded.put(board.getHouseId(), board) != null)
                    throw new SQLException("Invalid auction round for house " + board.getHouseId());
			}
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "AuctionBoardTable load error", e);
			throw new IllegalStateException("Auction board DB load failed. Check migrate_auction_identity.sql", e);
		}
		_boards.putAll(loaded);
	}

	public Collection<CAuctionBoardData> getAuctionBoardTableList() {
		return new java.util.ArrayList<>(_boards.values());
	}

	public CAuctionBoardData getAuctionBoardTable(int houseId) {
		return _boards.get(houseId);
	}

    // Advisory check only. The transaction repeats it under the database locks.
    boolean isInAuction(int payerId, int clanId) {
        for (CAuctionBoardData board : _boards.values()) {
            if (board.currentBid().matches(payerId, clanId)) return true;
        }
        return false;
    }

    void putCommitted(CAuctionBoardData board) {
        _boards.put(board.getHouseId(), board);
        CWorldAgitTimer.auctionChanged(board.getHouseId());
    }

    void removeCommitted(int id) {
        _boards.remove(id);
        CWorldAgitTimer.auctionChanged(id);
    }
}
