package l1j.server.server.model.character.combat.arena.dogfight.history;

import java.sql.ResultSet;
import java.sql.SQLException;

public class DogFightOldTicketInfo {
    public static DogFightOldTicketInfo newInstance(DogFightHistoryInfo hInfo){
        return newInstance()
                .set_item_id(hInfo.get_winner_item_id())
                .set_dividend(hInfo.get_winner_dividend())
                .set_price(hInfo.get_ticket_price());
    }

    public static DogFightOldTicketInfo newInstance(ResultSet rs) throws SQLException{
        return newInstance()
                .set_item_id(rs.getInt("winner_item_id"))
                .set_dividend(rs.getDouble("winner_dividend"))
                .set_price(rs.getInt("ticket_price"));
    }

    private static DogFightOldTicketInfo newInstance(){
        return new DogFightOldTicketInfo();
    }

    private int m_item_id;
    private double m_dividend;
    private int m_price;
    private DogFightOldTicketInfo(){}

    public DogFightOldTicketInfo set_item_id(int item_id){
        m_item_id = item_id;
        return this;
    }
    public DogFightOldTicketInfo set_dividend(double dividend){
        m_dividend = dividend;
        return this;
    }
    public DogFightOldTicketInfo set_price(int price){
        m_price = Math.max(0, price);
        return this;
    }
    public int get_item_id(){
        return m_item_id;
    }
    public double get_dividend(){
        return m_dividend;
    }
    public int get_price(){
        return m_price;
    }

    /**
     * 당첨 티켓 1장 단가 × 장수.
     * 버림을 장수 곱셈 전에 적용 — 항상 집이 유리한 방향 (Σ지급 ≤ 정산액 증명됨).
     * long 연산으로 오버플로 방지.
     */
    public int get_price_by_ticket(int count){
        return priceByTicket(m_price, m_dividend, count);
    }

    private static int priceByTicket(int price, double dividend, int count){
        if(count <= 0){
            return 0;
        }
        if(dividend <= 0D){
            return 0;
        }
        long per_ticket = (long)Math.floor((double)price * dividend);
        long total = per_ticket * (long)count;
        if(total > Integer.MAX_VALUE){
            total = Integer.MAX_VALUE;
        }
        return (int)total;
    }

    /** One primitive table for all historical winners, not one object per row.
     * Preserve exact dividend bits and ticket price for the legacy sale snapshot.
     * The monitor protects only table access; no DB, inventory or packet calls.
     */
    static final class Index {
        private int[] ids = new int[16];
        // Zero denotes an unused slot; price + 1 also represents MAX_VALUE by wrapping.
        private int[] prices = new int[16];
        private double[] dividends = new double[16];
        private int size;

        private static int find(int[] keys, int[] encodedPrices, int id) {
            int h = id * 0x9e3779b9;
            int mask = keys.length - 1;
            int slot = (h ^ (h >>> 16)) & mask;
            while (encodedPrices[slot] != 0 && keys[slot] != id) slot = (slot + 1) & mask;
            return slot;
        }

        synchronized void put(int id, double dividend, int price) {
            int slot = find(ids, prices, id);
            if (prices[slot] == 0) {
                if (size >= ids.length - (ids.length >>> 2)) {
                    grow();
                    slot = find(ids, prices, id);
                }
                ids[slot] = id;
                size++;
            }
            dividends[slot] = dividend;
            prices[slot] = Math.max(0, price) + 1;
        }

        private void grow() {
            if (ids.length >= (1 << 30)) throw new OutOfMemoryError("DogFight ticket history capacity");
            int capacity = ids.length << 1;
            int[] newIds = new int[capacity], newPrices = new int[capacity];
            double[] newDividends = new double[capacity];
            for (int i = 0; i < ids.length; i++) {
                if (prices[i] == 0) continue;
                int slot = find(newIds, newPrices, ids[i]);
                newIds[slot] = ids[i];
                newPrices[slot] = prices[i];
                newDividends[slot] = dividends[i];
            }
            ids = newIds;
            prices = newPrices;
            dividends = newDividends;
        }

        synchronized DogFightOldTicketInfo get(int id) {
            int slot = find(ids, prices, id);
            int encodedPrice = prices[slot];
            if (encodedPrice == 0) return null;
            // Cold sale path: a detached snapshot preserves the old lookup contract.
            return newInstance().set_item_id(id).set_dividend(dividends[slot]).set_price(encodedPrice - 1);
        }

        synchronized int payout(int id, int count) {
            int slot = find(ids, prices, id);
            int encodedPrice = prices[slot];
            return encodedPrice == 0 ? 0 : priceByTicket(encodedPrice - 1, dividends[slot], count);
        }
    }
}
