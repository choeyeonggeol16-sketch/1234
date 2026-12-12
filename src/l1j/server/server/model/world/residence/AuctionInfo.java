package l1j.server.server.model.world.residence;

/** One published bid. Until the first bid, price is the opening amount. */
record AuctionInfo(int price, String bidder, int bidderId, int bidderClanId) {
    static final AuctionInfo EMPTY = new AuctionInfo(0, null, 0, 0);

    boolean matches(int payerId, int clanId) {
        return bidderId == payerId || bidderClanId == clanId;
    }
}
