package l1j.server.server.model.character.post;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Header-only state for one session. The mailbox DB lane stages pages for the CIO owner. */
public final class CPostInfoForUser {
    private static final long MAX_AGE_NS = TimeUnit.SECONDS.toNanos(30L);
    private final AtomicLong revision = new AtomicLong();
    private volatile Page personal;
    private volatile Page clan;
    private volatile Page saved;
    private long sendDelay;
    private final int sessionStamp;

    public CPostInfoForUser(int sessionStamp) { this.sessionStamp = sessionStamp; }

    public int GetSessionStamp() { return sessionStamp; }

    public long GetSendDelay() { return sendDelay; }

    void SetSendDelay(long deadline) { sendDelay = deadline; }

    long Revision() { return revision.get(); }

    /** The database lane invalidates after confirmed writes without installing any rows. */
    public void Invalidate() { revision.incrementAndGet(); }

    record Page(long revision, long loadedAt, List<CPost.Header> headers) {
        List<CPost.Header> First(int count) { return count < headers.size() ? headers.subList(0, count) : headers; }
    }

    Page Find(int type, long expected, long now) {
        final Page page = page(type);
        return page != null && page.revision() == expected && now - page.loadedAt() < MAX_AGE_NS ? page : null;
    }

    /** Ordered on the recipient lane so requests share a load before the owner sends its first reply. */
    void Stage(int type, Page page) {
        if (Revision() != page.revision()) return;
        switch (type) {
            case 0 -> personal = page;
            case 1 -> clan = page;
            case 2 -> saved = page;
            default -> throw new IllegalArgumentException("Invalid mail folder");
        }
    }

    boolean CanReply(int type, Page page) {
        return Revision() == page.revision() && page(type) == page;
    }

    private Page page(int type) {
        return switch (type) {
            case 0 -> personal;
            case 1 -> clan;
            case 2 -> saved;
            default -> throw new IllegalArgumentException("Invalid mail folder");
        };
    }
}
