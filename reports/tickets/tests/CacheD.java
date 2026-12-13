package l1j.server.server.storage;

/** Purchase test only. Run the production history write immediately against H2.
 * CacheD normally starts a MySQL-specific schema probe and asynchronous workers. */
public final class CacheD {
    public static final boolean H2_TEST_ONLY=true;
    private static final CacheD INSTANCE=new CacheD();
    public static CacheD getInstance() { return INSTANCE; }
    public static boolean isItemTransferReplaying() { return false; }
    public void submitDbJob(Runnable job) { job.run(); }
}
