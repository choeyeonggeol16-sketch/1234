package l1j.server.server.model.Instance;

import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import l1j.server.server.model.item.doll.CDoll;

/** One activation's state; the shared template has no owner-specific data. */
final class DollActivationInfo {
    private static final AtomicIntegerFieldUpdater<DollActivationInfo> RETIRED =
            AtomicIntegerFieldUpdater.newUpdater(DollActivationInfo.class, "retired");

    final CDoll template;
    final int itemObjectId;
    final int itemLevel;
    final long expiresAtNanos;
    int appliedPotential;
    int[] appliedOptions;
    private volatile int retired;

    DollActivationInfo(CDoll template, int itemObjectId, int itemLevel, long durationMillis) {
        this.template = java.util.Objects.requireNonNull(template);
        this.itemObjectId = itemObjectId;
        this.itemLevel = itemLevel;
        this.expiresAtNanos = System.nanoTime() + durationMillis * 1_000_000L;
    }

    long remainingMillis() {
        long nanos = expiresAtNanos - System.nanoTime();
        return nanos <= 0 ? 1 : 1 + (nanos - 1) / 1_000_000L;
    }

    boolean isRetired() { return retired != 0; }
    boolean retire() { return RETIRED.compareAndSet(this, 0, 1); }
}
