package l1j.server.server.model.Instance;

import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import l1j.server.server.model.item.doll.CDoll;

/** One activation's state; the shared template has no owner-specific data. */
final class DollActivationInfo {
    private static final int ACTIVATING = 0;
    private static final int ACTIVE = 1;
    private static final int RETIRE_REQUESTED = 2;
    private static final int RETIRED = 3;
    private static final int PUBLISHING = 4;
    private static final int RETIRED_PUBLISHING = 5;
    private static final int REMOVAL_PENDING = 6;
    private static final int REMOVAL_CLAIMED = 7;
    private static final AtomicIntegerFieldUpdater<DollActivationInfo> STATE =
            AtomicIntegerFieldUpdater.newUpdater(DollActivationInfo.class, "state");

    final CDoll template;
    final int itemObjectId;
    final int itemLevel;
    final long expiresAtNanos;
    int appliedPotential;
    int[] appliedOptions;
    boolean directOptionsApplied;
    private volatile int state;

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

    boolean isActive() {
        final int observed = state;
        return observed == ACTIVE || observed == PUBLISHING;
    }

    boolean isRetired() {
        final int observed = state;
        return observed != ACTIVATING && observed != ACTIVE && observed != PUBLISHING;
    }

    /** Only the activation owner calls this, after completing all publication. */
    boolean finishActivation() {
        if (STATE.compareAndSet(this, ACTIVATING, ACTIVE)) return true;
        if (STATE.compareAndSet(this, RETIRE_REQUESTED, RETIRED)) return false;
        throw new IllegalStateException("Doll activation already completed");
    }

    /** True grants logical cleanup; during activation defer to its owner. */
    boolean retire() {
        for (;;) {
            final int observed = state;
            final int next;
            switch (observed) {
                case ACTIVATING: next = RETIRE_REQUESTED; break;
                case ACTIVE: next = RETIRED; break;
                case PUBLISHING: next = RETIRED_PUBLISHING; break;
                default: return false;
            }
            if (STATE.compareAndSet(this, observed, next)) return observed != ACTIVATING;
        }
    }

    /** Called only for actual projection movement, not idle/frozen timer ticks. */
    boolean beginProjectionUpdate() {
        return STATE.compareAndSet(this, ACTIVE, PUBLISHING);
    }

    /** Release the publication lease; true transfers physical removal to this caller. */
    boolean finishProjectionUpdate() {
        for (;;) {
            final int observed = state;
            final int next;
            switch (observed) {
                case PUBLISHING: next = ACTIVE; break;
                case RETIRED_PUBLISHING: next = RETIRED; break;
                case REMOVAL_PENDING: next = REMOVAL_CLAIMED; break;
                default: throw new IllegalStateException("No doll projection update in flight");
            }
            if (STATE.compareAndSet(this, observed, next)) return next == REMOVAL_CLAIMED;
        }
    }

    /** Logical cleanup has completed. Defer only physical removal until publication ends. */
    boolean claimProjectionRemoval() {
        for (;;) {
            final int observed = state;
            final int next;
            switch (observed) {
                case RETIRED: next = REMOVAL_CLAIMED; break;
                case RETIRED_PUBLISHING: next = REMOVAL_PENDING; break;
                case REMOVAL_PENDING:
                case REMOVAL_CLAIMED: return false;
                default: throw new IllegalStateException("Doll projection removal before retirement");
            }
            if (STATE.compareAndSet(this, observed, next)) return next == REMOVAL_CLAIMED;
        }
    }
}
