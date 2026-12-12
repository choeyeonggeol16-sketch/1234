package l1j.server.server.shared;

/** Keep the same 32-bit distribution for object indices and staggered timer phases. */
public final class CObjectHash {
    private CObjectHash() {}

    public static int mix32(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        return x ^ (x >>> 16);
    }
}
