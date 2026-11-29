import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import l1j.server.server.Opcodes;

/** Transport-only wire and lifetime regression, using the reference cipher on the client. */
public final class LibmanRegression {
    private static final int PAYLOAD = 4096;

    public static void main(String[] args) throws Exception {
        String[] variants = args.length == 0 ? new String[] {"fixed", "leader-follower"} : args;
        for (String variant : variants) {
            long polled = 0;
            for (int restart = 0; restart < 3; restart++) polled += verify(variant, restart == 0);
            if (variant.equals("leader-follower-dispatch") || variant.startsWith("leader-follower-batch-"))
                check(polled > 0, "follower did not run posted work during a leader poll");
            System.out.println("PASS " + variant + " encrypted FIFO, fragments, pipelined slow reader, "
                    + "half-close, 128 resets and 3 listener starts, shutdown leases=0");
        }
    }

    private static long verify(String variant, boolean churn) throws Exception {
        var fixture = new LibmanBenchmark.Fixture(32, PAYLOAD, 8);
        var server = LibmanBenchmark.open(variant, 2, 2048, fixture);
        try (server) {
            int port = server.port();
            var start = new CountDownLatch(1);
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var jobs = new ArrayList<Future<Void>>();
                jobs.add(executor.submit(() -> {
                    try (var client = new Client(port, true)) {
                        start.countDown();
                        client.send(192, true);
                        client.peer.shutdownOutput();
                        Thread.sleep(80);
                        client.receive(192);
                        check(client.input.read() == -1, "half-close did not finish");
                    }
                    return null;
                }));
                for (int i = 0; i < 12; i++) {
                    jobs.add(executor.submit(() -> {
                        check(start.await(5, TimeUnit.SECONDS), "slow peer did not start");
                        try (var client = new Client(port, false)) {
                            for (int batch = 0; batch < 24; batch++) {
                                client.send(8, batch == 0);
                                client.receive(8);
                            }
                        }
                        return null;
                    }));
                }
                for (var job : jobs) job.get(25, TimeUnit.SECONDS);
            }
            if (churn) {
                for (int i = 0; i < 128; i++) {
                    try (var client = new Client(port, false)) {
                        client.peer.setSoLinger(true, 0);
                        client.send(8, i % 2 == 0);
                    }
                }
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (server.sockets() != 0 || fixture.leases() != 0) {
                check(System.nanoTime() - deadline < 0, "socket or lease retained after resets");
                Thread.sleep(10);
            }

            // Stop with an admitted peer and queued output still present.
            try (var live = new Client(port, true)) {
                live.send(32, true);
                server.close();
                try {
                    while (live.input.read() != -1) { /* bytes already accepted by TCP */ }
                } catch (SocketException closed) {
                    // Reset is a valid outcome when shutdown aborts pending output.
                }
            }
        }
        check(fixture.leases() == 0, "retained buffer after shutdown");
        server.stats();
        return server.postedSnapshot()[1];
    }

    private static final class Client implements AutoCloseable {
        final Socket peer = new Socket();
        final DataInputStream input;
        final SelectorTransportTest.ScalarClient cipher = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
        private int sent, received;

        Client(int port, boolean slow) throws IOException {
            try {
                if (slow) peer.setReceiveBufferSize(8192);
                peer.setTcpNoDelay(true);
                peer.setSoTimeout(10_000);
                peer.connect(new InetSocketAddress("127.0.0.1", port), 5000);
                input = new DataInputStream(peer.getInputStream());
                check(Arrays.equals(frame(), Opcodes.S_KEYBYTES), "invalid handshake");
            } catch (IOException | RuntimeException | Error error) {
                try { peer.close(); } catch (IOException close) { error.addSuppressed(close); }
                throw error;
            }
        }

        private byte[] frame() throws IOException {
            int size = input.readUnsignedByte() | (input.readUnsignedByte() << 8);
            check(size >= 3, "invalid reply size");
            byte[] content = new byte[size - 2];
            input.readFully(content);
            return content;
        }

        void send(int count, boolean fragment) throws IOException {
            var batch = new ByteArrayOutputStream(count * LibmanBenchmark.REQUEST_BYTES);
            byte[] body = new byte[5];
            for (int i = 0; i < count; i++) {
                LibmanBenchmark.body(body, LibmanBenchmark.REQUEST, sent++);
                batch.write(LibmanBenchmark.REQUEST_BYTES);
                batch.write(0);
                batch.write(cipher.toServer(body));
            }
            byte[] bytes = batch.toByteArray();
            var out = peer.getOutputStream();
            int prefix = fragment ? 1 : 0;
            if (fragment) out.write(bytes, 0, prefix);
            out.write(bytes, prefix, bytes.length - prefix);
        }

        void receive(int count) throws IOException {
            byte[] expected = new byte[PAYLOAD];
            for (int i = 0; i < count; i++) {
                LibmanBenchmark.body(expected, LibmanBenchmark.RESPONSE, received++);
                check(Arrays.equals(frame(), cipher.fromServer(expected)), "reply changed, duplicated or reordered");
            }
        }

        @Override public void close() throws IOException { peer.close(); }
    }

    private static void check(boolean condition, String error) {
        if (!condition) throw new AssertionError(error);
    }
}
