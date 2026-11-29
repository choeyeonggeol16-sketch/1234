/** Benchmark entry point with batched Windows completion dequeue. */
public final class WinIocpEx32Core {
    public static void main(String[] args) throws Throwable {
        WinIocpCore.run(args, true);
    }
}
