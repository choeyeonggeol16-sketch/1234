// 아지트 입찰 금액과 입찰자의 이름, 소속 혈맹을 기록한다.
package l1j.server.server.model.world.residence;

record AuctionInfo(int price, String bidder, int bidderId, int bidderClanId) {
    static final AuctionInfo EMPTY = new AuctionInfo(0, null, 0, 0);

    boolean matches(int payerId, int clanId) {
        return bidderId == payerId || bidderClanId == clanId;
    }
}
