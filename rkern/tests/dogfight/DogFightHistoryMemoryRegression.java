package l1j.server.server.model.character.combat.arena.dogfight.history;

import java.util.HashMap;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class DogFightHistoryMemoryRegression {
    private record Expected(int price, double dividend) {}
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static int oldPayout(int price, double dividend, int count) {
        if (count <= 0 || dividend <= 0D) return 0;
        long unit = (long)Math.floor((double)Math.max(0, price) * dividend);
        long total = unit * (long)count;
        if (total > Integer.MAX_VALUE) total = Integer.MAX_VALUE;
        return (int)total;
    }
    private static void verify(DogFightOldTicketInfo.Index index, int id, Expected expected, int count) {
        DogFightOldTicketInfo actual = index.get(id);
        if (expected == null) {
            check(actual == null && index.payout(id, count) == 0, "missing ticket");
            return;
        }
        check(actual != null && actual.get_item_id() == id && actual.get_price() == Math.max(0, expected.price)
                && Double.doubleToRawLongBits(actual.get_dividend()) == Double.doubleToRawLongBits(expected.dividend), "exact record");
        int payout = oldPayout(expected.price, expected.dividend, count);
        check(actual.get_price_by_ticket(count) == payout && index.payout(id, count) == payout, "exact payout");
    }
    public static void main(String[] args) throws Exception {
        DogFightOldTicketInfo.Index index = new DogFightOldTicketInfo.Index();
        for (int i = 0; i < 57577; i++) index.put(12000000 + i * 2 + (i & 1), 1.25 + i % 19, 1000 + i);
        for (int i = 0; i < 57577; i++) verify(index, 12000000 + i * 2 + (i & 1), new Expected(1000 + i, 1.25 + i % 19), i % 1000);
        var field = DogFightOldTicketInfo.Index.class.getDeclaredField("ids");
        field.setAccessible(true);
        int capacity = ((int[])field.get(index)).length;
        check(capacity == 131072, "capacity at screenshot population");
        System.out.println("57577 retained records: primitive payload bytes=" + (16L * capacity));

        index = new DogFightOldTicketInfo.Index();
        var model = new HashMap<Integer, Expected>();
        var random = new Random(20261202);
        int[] ids = {0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 12000000, 65536};
        double[] rates = {0.0, -1.0, -0.0, 1.23456789, Double.NaN, Double.POSITIVE_INFINITY, Double.MIN_VALUE, 10000000.0};
        for (int id : ids) for (double rate : rates) {
            int price = random.nextBoolean() ? Integer.MAX_VALUE : -5;
            index.put(id, rate, price);
            for (int count : new int[]{-1, 0, 1, 2, 100, Integer.MAX_VALUE}) verify(index, id, new Expected(price, rate), count);
        }
        index = new DogFightOldTicketInfo.Index();
        for (int i = 0; i < 200000; i++) {
            int id = random.nextInt(120000) - 60000;
            int price = random.nextInt(1000000);
            double rate = random.nextDouble() * 20;
            if ((i & 1) == 0) { index.put(id, rate, price); model.put(id, new Expected(price, rate)); }
            verify(index, id, model.get(id), random.nextInt(100000));
        }
        for (var row : model.entrySet()) verify(index, row.getKey(), row.getValue(), 9);
        final var shared = new DogFightOldTicketInfo.Index();
        shared.put(0, 2D, 100);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(5)) {
            var writer = workers.submit(() -> {
                start.await();
                for (int i = 0; i < 50000; i++) {
                    shared.put(0, (i & 1) == 0 ? 2D : 3D, (i & 1) == 0 ? 100 : 1000);
                    shared.put(i + 1, 1D, i);
                }
                return null;
            });
            var reads = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int t = 0; t < 4; t++) reads.add(workers.submit(() -> {
                start.await();
                for (int i = 0; i < 100000; i++) {
                    var quote = shared.get(0);
                    check((quote.get_price() == 100 && quote.get_dividend() == 2D)
                            || (quote.get_price() == 1000 && quote.get_dividend() == 3D), "torn snapshot");
                    int payout = shared.payout(0, 1);
                    check(payout == 200 || payout == 3000, "torn payout");
                }
                return null;
            }));
            start.countDown();
            writer.get(30, TimeUnit.SECONDS);
            for (var read : reads) read.get(30, TimeUnit.SECONDS);
        }
        for (int i = 0; i < 50000; i++) verify(shared, i + 1, new Expected(i, 1D), 3);
        var detached = shared.get(0);
        shared.put(0, 4D, 10000);
        check(detached.get_price() == 1000 && detached.get_dividend() == 3D, "sale snapshot detached from updates");
        System.out.println("PASS 57577 rows, 200000 randomized operations, 100000 writes, 400000 concurrent read pairs, exact legacy payouts and detached sale snapshots");
    }
}
