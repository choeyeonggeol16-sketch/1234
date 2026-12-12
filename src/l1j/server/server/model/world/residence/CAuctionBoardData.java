/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */

package l1j.server.server.model.world.residence;

import java.util.Calendar;

public class CAuctionBoardData {
	public CAuctionBoardData() {
	}

	// A resale or a vacant relist is a new round even if house and price match.
    private long auctionId;
    private int openingPrice;
    private int sellerClanId;
    private volatile AuctionInfo currentBid = AuctionInfo.EMPTY;

    public long getAuctionId() { return auctionId; }
    public void setAuctionId(long id) { auctionId = id; }
    public int getOpeningPrice() { return openingPrice; }
    public void setOpeningPrice(int amount) { openingPrice = amount; }
    public int getSellerClanId() { return sellerClanId; }
    public void setSellerClanId(int id) { sellerClanId = id; }
    AuctionInfo currentBid() { return currentBid; }

    // SQL loads and successful receipts publish all bidder fields in one write.
    synchronized void publishBid(AuctionInfo bid) {
        currentBid = java.util.Objects.requireNonNull(bid);
    }

    public int getBidderClanId() { return currentBid.bidderClanId(); }
    public void setBidderClanId(int id) {
        synchronized (this) {
            currentBid = new AuctionInfo(currentBid.price(), currentBid.bidder(), currentBid.bidderId(), id);
        }
    }

    private int _houseId;

	public int getHouseId() {
		return _houseId;
	}

	public void setHouseId(int i) {
		_houseId = i;
	}

	private String _houseName;

	public String getHouseName() {
		return _houseName;
	}

	public void setHouseName(String s) {
		_houseName = s;
	}

	private int _houseArea;

	public int getHouseArea() {
		return _houseArea;
	}

	public void setHouseArea(int i) {
		_houseArea = i;
	}

	private volatile Calendar _deadline;

	public Calendar getDeadline() {
		return _deadline;
	}

	public void setDeadline(Calendar i) {
		_deadline = i;
	}

    public int getPrice() { return currentBid.price(); }
    public void setPrice(int amount) {
        synchronized (this) {
            currentBid = new AuctionInfo(amount, currentBid.bidder(), currentBid.bidderId(), currentBid.bidderClanId());
        }
    }

	private String _location;

	public String getLocation() {
		return _location;
	}

	public void setLocation(String s) {
		_location = s;
	}

	private String _oldOwner;

	public String getOldOwner() {
		return _oldOwner;
	}

	public void setOldOwner(String s) {
		_oldOwner = s;
	}

	private int _oldOwnerId;

	public int getOldOwnerId() {
		return _oldOwnerId;
	}

	public void setOldOwnerId(int i) {
		_oldOwnerId = i;
	}

    public String getBidder() { return currentBid.bidder(); }
    public void setBidder(String name) {
        synchronized (this) {
            currentBid = new AuctionInfo(currentBid.price(), name, currentBid.bidderId(), currentBid.bidderClanId());
        }
    }

    public int getBidderId() { return currentBid.bidderId(); }
    public void setBidderId(int id) {
        synchronized (this) {
            currentBid = new AuctionInfo(currentBid.price(), currentBid.bidder(), id, currentBid.bidderClanId());
        }
    }
}
