import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class CoreFrameCheck {
    private static final int BYTES = CoreProtocol.FRAME_BYTES;

    private static Socket connect(int port) throws Exception {
        var socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(5000);
        socket.setTcpNoDelay(true);
        return socket;
    }

    private static void expectPartial(Socket s) throws Exception {
        s.setSoTimeout(80);
        try {
            int b = s.getInputStream().read();
            throw new AssertionError("reply on partial frame: " + b);
        } catch (SocketTimeoutException expected) {
            s.setSoTimeout(5000);
        }
    }

    private static void exercise(int port, int actor, int count) throws Exception {
        try (var s = connect(port)) {
            var in = exchange(s, actor, count, true);
            s.shutdownOutput();
            if (in.read() != -1) throw new AssertionError("trailing bytes");
        }
    }

    private static DataInputStream exchange(Socket s, int actor, int count, boolean fragmentFirst) throws Exception {
        byte[][] requests = new byte[count][BYTES];
        int[] bodyHashes = new int[count];
        OutputStream send = s.getOutputStream();
        for (int i = 0; i < count; i++) {
            bodyHashes[i] = CoreProtocol.initializeClientFrame(requests[i], actor, i);
            CoreProtocol.writeRequest(requests[i], actor, i, bodyHashes[i]);
            if (fragmentFirst && i == 0) {
                send.write(requests[i], 0, 1);
                expectPartial(s);
                send.write(requests[i], 1, 40);
                expectPartial(s);
                send.write(requests[i], 41, BYTES - 41);
            } else {
                send.write(requests[i]);
            }
        }
        byte[] reply = new byte[BYTES];
        var in = new DataInputStream(s.getInputStream());
        for (int i = 0; i < count; i++) {
            in.readFully(reply);
            if (!CoreProtocol.validReply(requests[i], reply, actor, i, bodyHashes[i]))
                throw new AssertionError("response order/content at frame " + i);
        }
        return in;
    }

    private static void exerciseConcurrent(int port) throws Exception {
        int clients = 64;
        int rounds = 8;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int round = 0; round < rounds; round++) {
                var barrier = new CyclicBarrier(clients);
                var results = new ArrayList<Future<Void>>();
                for (int index = 0; index < clients; index++) {
                    int actor = round * clients + index + 1;
                    results.add(executor.submit(() -> {
                        try (var s = connect(port)) {
                            barrier.await(15, TimeUnit.SECONDS);
                            var in = exchange(s, actor, 16, false);
                            if ((actor & 1) == 0) {
                                s.setSoLinger(true, 0);
                            } else {
                                s.shutdownOutput();
                                if (in.read() != -1) throw new AssertionError("trailing bytes on half-close");
                            }
                        }
                        return null;
                    }));
                }
                for (var result : results) result.get(20, TimeUnit.SECONDS);
            }
        }
        var live = new ArrayList<Socket>();
        try {
            for (int index = 0; index < clients; index++) {
                var s = connect(port);
                live.add(s);
                exchange(s, rounds * clients + index + 1, 1, false);
            }
            System.out.println("LIVE " + clients);
            if (System.in.read() < 0) throw new AssertionError("driver ended before server shutdown");
            int forcedResets = 0;
            for (var s : live) {
                try {
                    if (s.getInputStream().read() != -1) throw new AssertionError("trailing bytes on server shutdown");
                } catch (SocketException e) {
                    // Closing a Windows socket with a pending receive can reset its peer.
                    if (!"Connection reset".equals(e.getMessage())) throw e;
                    forcedResets++;
                }
            }
            System.out.printf("PASS cohorts=%d reconnects=%d reset=%d halfClose=%d "
                            + "shutdownWithLiveSockets=%d shutdownEof=%d shutdownResets=%d frames=%d%n",
                    rounds, rounds * clients, rounds * clients / 2, rounds * clients / 2,
                    clients, clients - forcedResets, forcedResets, rounds * clients * 16 + clients);
        } finally {
            for (var socket : live) socket.close();
        }
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args[0]);
        if (args.length == 2 && args[1].equals("--concurrent")) {
            exerciseConcurrent(port);
            return;
        }
        exercise(port, 17, 32);
        try (var s = connect(port)) {
            s.getOutputStream().write(new byte[] {2, 1, 49});
            expectPartial(s);
        }
        exercise(port, 23, 12);
        System.out.println("PASS partial header/body, 32-frame ordered pipeline, close, new session sequence");
    }
}
