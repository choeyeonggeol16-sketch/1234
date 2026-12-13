package l1j.server.server.storage.cached;
import java.util.function.BiConsumer;
import l1j.server.server.model.Instance.CItem;

/** Replaces the command boundary only. No SQL or CacheD worker is started. */
public final class CCachedItem extends CPendingState {
    public static BiConsumer<Integer, CItem> submit;
    public static void Store(int ownerId, CItem item) throws Exception {
        submit.accept(ownerId, item);
    }
}
