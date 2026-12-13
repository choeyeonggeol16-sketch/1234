// 반복되는 로그인 시도를 제한한다.
package l1j.server.server.authd;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

public final class CLoginAttemptGuard {

    private static final int MAX_FAILS = 5;

    private static final Cache<String, AtomicInteger> FAILS = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(1))
            .maximumSize(100_000)
            .build();

    private CLoginAttemptGuard() {}

    public static void onFail(String ip) {
        if (ip == null || ip.isEmpty()) return;
        FAILS.asMap().compute(ip, (k, v) -> {
            if (v == null) v = new AtomicInteger();
            if (v.get() < MAX_FAILS) v.incrementAndGet();
            return v;
        });
    }

    public static boolean isBlocked(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        AtomicInteger n = FAILS.getIfPresent(ip);
        return n != null && n.get() >= MAX_FAILS;
    }

    public static void clear(String ip) {
        if (ip == null) return;
        FAILS.invalidate(ip);
    }
}
