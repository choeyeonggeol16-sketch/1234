package l1j.server.server.model.character.itemreuse;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class SharedReuseDelaysRegression {
    private static final long MS = 1_000_000;

    public static void main(String[] args) throws Exception {
        deadlines();
        sparseGroups();
        concurrentUse();
        System.out.println("PASS shared item reuse: deadlines, wraparound, sparse storage and concurrent use");
    }

    private static void deadlines() {
        var reuse = new SharedReuseDelaysOfItems();
        check(!reuse.useAt(0, 100, 0) && !reuse.useAt(-1, 100, 0)
                && !reuse.useAt(1, 0, 0) && !reuse.useAt(1, -1, 0), "invalid inputs");

        final long start = Long.MAX_VALUE - MS;
        check(reuse.useAt(3, 2, start), "wraparound insertion");
        check(!reuse.useAt(3, 10, start + MS), "live group does not extend");
        check(reuse.remainingAt(3, start + 2 * MS - 1) == 1, "one nanosecond remaining");
        check(reuse.remainingAt(3, start + 2 * MS) == 0, "usable at deadline");
        check(reuse.remainingAt(3, start + 2 * MS + 1) == 0, "usable after deadline");
        check(reuse.useAt(3, Integer.MAX_VALUE, start + 2 * MS), "reuse and largest configured duration");
        check(reuse.remainingAt(3, start + 2 * MS) == Integer.MAX_VALUE, "duration conversion");

        var zeroDeadline = new SharedReuseDelaysOfItems();
        check(zeroDeadline.useAt(2, 1, -MS) && zeroDeadline.remainingAt(2, -1) == 1
                && zeroDeadline.remainingAt(2, 0) == 0, "zero is a valid deadline");
        check(reuse.remainingAt(5, start + 2 * MS) == 0, "unrelated group");
        reuse.RemoveReuseDelayAll();
        check(reuse.remainingAt(3, start + 2 * MS) == 0, "clear all");
    }

    private static void sparseGroups() throws Exception {
        var reuse = new SharedReuseDelaysOfItems();
        var groupsField = SharedReuseDelaysOfItems.class.getDeclaredField("groups");
        groupsField.setAccessible(true);
        check(groupsField.get(reuse) == null, "idle PC owns no item reuse arrays");
        for (int group = 1; group <= 7; group++) {
            check(reuse.useAt(group * 100_000, group, 0), "admit all active groups");
        }
        int[] groups = (int[]) groupsField.get(reuse);
        check(groups.length == 8, "seven active groups fit in eight slots");
        for (int id = 1_000_000; id < 1_100_000; id++) {
            check(reuse.useAt(id, 1, id * MS), "expired sparse groups release slots");
        }
        check(groupsField.get(reuse) == groups, "expired group churn never expands storage");
        for (int group = 1; group <= 20; group++) {
            check(reuse.useAt(group, 100, 2_000_000 * MS), "future configured groups");
        }
        reuse.RemoveReuseDelayAll();
        check(groupsField.get(reuse) == null, "reset releases expanded storage");
        check(new SharedReuseDelaysOfItems().GetReuseRemainTime(1) == 0, "PCs have independent groups");
    }

    private static void concurrentUse() throws InterruptedException {
        var reuse = new SharedReuseDelaysOfItems();
        var start = new CountDownLatch(1);
        var accepted = new AtomicInteger();
        var threads = new Thread[8];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = Thread.ofPlatform().start(() -> {
                try {
                    start.await();
                    if (reuse.UseDelayShareItem(4, 10_000)) accepted.incrementAndGet();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        check(accepted.get() == 1 && reuse.GetReuseRemainTime(4) > 0, "one winner for the same group");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
