import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import l1j.server.Config;
import l1j.server.Server;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.PacketTask;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;

/** Test real ingress admission, Selector wakeups, bounded FIFO and shutdown cancellation. */
public final class PacketIngressRegression {
    public static void main(String[] args) throws Exception {
        Files.createDirectory(Path.of("config"));
        Files.writeString(Path.of("config/Network.ini"), "DisruptorShardCount=2\nNetworkClientPermission=2\n");
        Config.MAX_ONLINE_USERS = 16;
        try (var port = new ServerSocket(0); var companion = new ServerSocket(0)) {
            Config.GAME_SERVER_PORT = port.getLocalPort();
            System.setProperty("pss.uiBridge.port", Integer.toString(companion.getLocalPort()));
        }
        CPacketFilter.getInstance().load();
        var scheduler = CIOThreadCallback.getInstance();
        try {
            check(Server.startLoginServer(), "test listener");
            for (int i = 0; i < 256; i++) {
                // Publish around and during the owner's Selector wait.
                Thread.sleep(1);
                var ran = new CountDownLatch(1);
                check(scheduler.enqueuePacketImmediate(i % 2, task(ran::countDown)), "idle post");
                check(ran.await(3, TimeUnit.SECONDS), "idle post ran");
            }
            testProducers(scheduler);
            int canceled = testShutdown(scheduler);
            var stats = CIOThreadCallback.packetIngressSnapshot();
            boolean enabled = Boolean.getBoolean("rkern.bench.emptyPacketIngress");
            check((stats[1] > 0 && stats[2] > 0) == enabled, "ingress fast path selected");
            System.out.printf("PASS packet-ingress %s idle=256 fifo=2048 canceled_on_shutdown=%d skips=%d/%d%n",
                    args[0], canceled, stats[1], stats[2]);
        } finally {
            scheduler.shutdown();
            try { check(scheduler.awaitTermination(5, TimeUnit.SECONDS), "shards terminated"); }
            finally {
                Server.stopLoginServer();
                PlaySupportWindow.stopIndependent();
                CSessionLifecycle.stopAccepting();
                check(CSessionLifecycle.awaitDrained(5, TimeUnit.SECONDS), "session shutdown");
            }
        }
    }

    private static void testProducers(CIOThreadCallback scheduler) throws Exception {
        int producers = 4, perProducer = 512;
        var done = new CountDownLatch(producers * perProducer);
        var failure = new AtomicReference<String>();
        var seen = new int[producers];
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = new ArrayList<Future<?>>();
            for (int i = 0; i < producers; i++) {
                int producer = i;
                jobs.add(pool.submit(() -> {
                    for (int j = 0; j < perProducer; j++) {
                        int sequence = j;
                        var work = task(() -> {
                            if (seen[producer]++ != sequence) failure.set("out-of-order ingress");
                            done.countDown();
                        });
                        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                        while (!scheduler.enqueuePacketImmediate(producer % 2, work)) {
                            check(System.nanoTime() < deadline, "bounded queue made progress");
                            Thread.yield();
                        }
                    }
                }));
            }
            for (var job : jobs) job.get(8, TimeUnit.SECONDS);
        }
        check(done.await(5, TimeUnit.SECONDS) && failure.get() == null, "all admitted tasks ran once in FIFO order");
    }

    private static int testShutdown(CIOThreadCallback scheduler) throws Exception {
        var entered = new CountDownLatch(1);
        var release = new Semaphore(0);
        var ran = new AtomicInteger();
        var canceled = new AtomicInteger();
        check(scheduler.enqueuePacketImmediate(0, task(() -> {
            entered.countDown();
            release.acquireUninterruptibly();
        })), "owner blocker accepted");
        try {
            check(entered.await(5, TimeUnit.SECONDS), "owner blocked");
            int accepted = 0;
            var filler = new PacketTask() {
                public void run() { ran.incrementAndGet(); }
                public void cancel() { canceled.incrementAndGet(); }
            };
            while (scheduler.enqueuePacketImmediate(0, filler)) {
                check(++accepted <= 65536, "queue capacity finite");
            }
            check(accepted > 0 && !scheduler.enqueuePacketImmediate(0, filler), "full queue rejects");
            scheduler.shutdown();
            check(!scheduler.enqueuePacketImmediate(0, filler), "shutdown seals admission");
            release.release();
            check(scheduler.awaitTermination(5, TimeUnit.SECONDS), "stop completed");
            check(ran.get() == 0 && canceled.get() == accepted, "accepted tasks canceled exactly once");
            return accepted;
        } finally {
            release.release();
        }
    }

    private static PacketTask task(Runnable run) {
        return new PacketTask() {
            public void run() { run.run(); }
            public void cancel() { throw new AssertionError("unexpected ingress cancellation"); }
        };
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }
}
