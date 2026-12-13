// 객체를 고르게 분산하기 위해 정수 키의 비트를 섞어 해시값을 계산한다.
package l1j.server.server.shared;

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
