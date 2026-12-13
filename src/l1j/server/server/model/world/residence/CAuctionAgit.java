// 아지트 경매를 새로 열거나 다시 등록할 때 회차와 마감 시각을 정한다.
package l1j.server.server.model.world.residence;

import java.util.Calendar;
import java.util.TimeZone;

import l1j.server.Config;
import l1j.server.server.shared.GameRandom;

final class CAuctionAgit {
    private CAuctionAgit() {}

    static CAuctionBoardData open(CHouse house, int price) {
        final var board = new CAuctionBoardData();
        board.setHouseId(house.getHouseId());
        board.setHouseName(house.getHouseName());
        board.setHouseArea(house.getHouseArea());
        board.setLocation(house.getLocation());
        final Calendar end = nextDeadline(1);
        startRound(board, newRoundId(0L), price, end);
        return board;
    }

    static CAuctionBoardData relist(CAuctionBoardData previous, long id, int opening, Calendar end) {
        final var board = new CAuctionBoardData();
        board.setHouseId(previous.getHouseId());
        board.setHouseName(previous.getHouseName());
        board.setHouseArea(previous.getHouseArea());
        board.setLocation(previous.getLocation());
        startRound(board, id, opening, end);
        return board;
    }

    private static void startRound(CAuctionBoardData board, long id, int opening, Calendar end) {
        board.setAuctionId(id);
        board.setOpeningPrice(opening);
        board.setDeadline(end);
        board.setOldOwner("");
        board.publishBid(new AuctionInfo(opening, "", 0, 0));
    }

    static long newRoundId(long previous) {
        long id;
        do { id = GameRandom.secureToken() | (1L << 32); } while (id == previous);
        return id;
    }

    static Calendar nextDeadline(int days) {
        final Calendar next = Calendar.getInstance(TimeZone.getTimeZone(Config.TIME_ZONE));
        next.add(Calendar.DATE, days);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        return next;
    }
}
