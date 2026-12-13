// 서버 실행에 필요한 구성 요소를 초기화한다.
package l1j.server;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;
import java.util.logging.LogManager;

import l1j.server.diagnostics.CCrashReport;
import l1j.server.server.GameServer;
import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.logd.CLogD;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CIOServer;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;

public class Server {

    private static final String LOG_PROP =
            "./config/log.properties";

    private static final int MAX_ACCEPT_BACKLOG = 512;
    private static final int SEND_LEASES_PER_CONNECTION = 4;

    private static volatile Server uniqueInstance;

    public static Server createServer() {
        if (uniqueInstance == null) {
            synchronized (Server.class) {
                if (uniqueInstance == null) {
                    uniqueInstance =
                            new Server();
                }
            }
        }

        return uniqueInstance;
    }

    private static volatile CIOServer gameListener;

    public static boolean isJavaNetworkTransport() {
        final var listener = gameListener;
        return listener != null && listener.isJavaTransport();
    }

    public static long[] networkAccountRegistryDiagnostics(){
        final var listener=gameListener;return listener==null?new long[4]:listener.accountRegistryDiagnostics();
    }
    public static long[][] networkSocketDiagnostics(){final var listener=gameListener;return listener==null?new long[0][]:listener.ReportSocket();}
    public static long[][] ReportSocket(int maxRows) {
        final var listener = gameListener;
        return listener == null ? new long[0][] : listener.ReportSocket(maxRows);
    }

    public static String ReportBufferPool() {
        final var listener = gameListener;
        return listener == null ? "게임 네트워크 시작 전입니다." : listener.ReportBufferPool();
    }

    public static long GetSleepCount() {
        return gameListener == null ? 0 : CIOThreadCallback.getInstance().GetSleepCount();
    }

    public static String ReportPacketBufferUsage() {
        final var listener = gameListener;
        return listener == null ? "네트워크 시작 전" : listener.ReportPacketBufferUsage();
    }

    public static String networkPoolReport(){final var listener=gameListener;return listener==null?"게임 네트워크 시작 전입니다.":listener.poolReport();}
    public static long[][] networkPoolSnapshot() {
        final var listener = gameListener;
        return listener == null ? new long[0][] : listener.poolSnapshot();
    }
    public static long findEnteringAccount(int accountId){
        final var listener=gameListener;return listener==null?0:listener.findEnteringAccount(accountId);
    }

    public static synchronized boolean startLoginServer() {
        if (gameListener != null) {
            return false;
        }

        final InetSocketAddress address =
                new InetSocketAddress(Config.GAME_SERVER_PORT);
        try {
            final int maxOnline = Config.MAX_ONLINE_USERS;
            if (maxOnline < 1) {
                throw new IllegalStateException("MaximumOnlineUsers must be positive");
            }
            final int connectionCapacity = Math.min(65535,
                    maxOnline + Math.max(256, maxOnline >>> 3));
            final int sendSlots = (int) Math.min(65535L,
                    (long) connectionCapacity * SEND_LEASES_PER_CONNECTION);
            final int largeSlots = Math.min(connectionCapacity, 256);
            final int largeRecvSlots = Math.min(connectionCapacity, 512);
            final int backlog = Math.max(64, Math.min(connectionCapacity, MAX_ACCEPT_BACKLOG));
            final CIOConfig config = new CIOConfig(address);
            final CIOThreadCallback scheduler = CIOThreadCallback.getInstance();
            final int owners = scheduler.bindNetworkIngress(config);
            final CIOBufferPool pool = new CIOBufferPool(connectionCapacity,
                    sendSlots, largeRecvSlots, largeSlots, owners);
            gameListener = new CIOServer(address, connectionCapacity,
                    owners, backlog, pool, scheduler, config);
            PlaySupportWindow.startIndependent();
            System.out.println("네트워크 서버 연결이 완료되었습니다.");
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private static long networkShutdownDeadlineNs;

    public static void stopNewConnections() {
        final CIOServer listener;
        final long deadline;
        synchronized (Server.class) {
            listener = gameListener;
            if (listener == null) return;
            if (listener.isAdmissionThread())
                throw new IllegalStateException("shutdown from admission owner");
            deadline = System.nanoTime() + 30_000_000_000L;
            networkShutdownDeadlineNs = deadline;
        }
        listener.stopAccepting();
        try {
            final long remaining = Math.max(0L, deadline - System.nanoTime());
            if (!listener.awaitAcceptStopped(remaining, TimeUnit.NANOSECONDS))
                throw new IllegalStateException("CIO accept shutdown exceeded 30 seconds");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("CIO accept shutdown interrupted", e);
        }
    }

    public static void stopLoginServer() {
        final CIOServer listener;
        final long recordedDeadline;
        synchronized (Server.class) {
            listener = gameListener;
            if (listener == null) return;
            recordedDeadline = networkShutdownDeadlineNs;
        }
        final long deadline = recordedDeadline != 0L ? recordedDeadline : System.nanoTime() + 30_000_000_000L;
        try {
            listener.close(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (!listener.awaitTermination(Math.max(0L, deadline - System.nanoTime()),
                    TimeUnit.NANOSECONDS))
                throw new IllegalStateException("CIO shutdown: transport owners still active");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("CIO shutdown interrupted", e);
        } finally {
            synchronized (Server.class) {
                if (gameListener == listener) {
                    if (listener.isTransportTerminated()) {
                        gameListener = null;
                        networkShutdownDeadlineNs = 0L;
                    } else if (networkShutdownDeadlineNs == recordedDeadline) {
                        networkShutdownDeadlineNs = 0L;
                    }
                }
            }
        }
    }

    public void changePort(int port) {
    }

    public void shutdown() {
        GameServer.getInstance().shutdown();
    }

    public static volatile PrintStream _dout;

    public class ConsoleScanner
            implements Runnable {

        @Override
        public void run() {
            try {
                ByteArrayOutputStream baos =
                        new ByteArrayOutputStream(
                                1024);

                _dout =
                        System.out;

                PrintStream ps =
                        new PrintStream(
                                baos);

                System.setOut(ps);
                System.setErr(ps);

                while (true) {
                    Thread.sleep(
                            1000L);

                    String s = null;

                    synchronized (baos) {
                        s =
                                baos.toString();

                        baos.reset();
                    }

                    if (s == null) {
                        continue;
                    }

                    s =
                            s.trim();

                    if (s.length() > 0) {
                        String msg =
                                String.format(
                                        "%s\r\n",
                                        s);

                        CLogD
                                .getInstance()
                                .addCmd(
                                        msg);

                        _dout.print(
                                msg);
                    }
                }

            } catch (InterruptedException e) {
            } finally {
            }
        }
    }

    public Server() {
        initLogManager();
        initDBFactory();
        new Thread(new ConsoleScanner()).start();
    }

    public static boolean startGameServer() {
        CCrashReport.Init();
        try {
            GameServer
                    .getInstance()
                    .initialize();
            if (!startLoginServer()) return false;
            AppCenterService.start();
            System.out.println("게임서버 연결이 완료되었습니다.");
            return true;

        } catch (Exception e) {
            CCrashReport.OnException(Thread.currentThread(), e);
            e.printStackTrace();
            return false;
        }
    }

    private void initLogManager() {

        File logFolder =
                new File(
                        "log");

        logFolder.mkdir();

        try {
            InputStream is =
                    new BufferedInputStream(
                            new FileInputStream(
                                    LOG_PROP));

            LogManager
                    .getLogManager()
                    .readConfiguration(
                            is);

            is.close();

        } catch (IOException e) {
            System.exit(0);
        }

        try {
        } catch (Exception e) {
            System.exit(0);
        }
    }

    public static void printShutdownStatus(String message) {
        final PrintStream console = _dout;
        if (console != null) {
            console.println(message);
            console.flush();
        } else {
            System.out.println(message);
        }
    }

    public static void ClosingMent() {
        try {
            final String serverIp = InetAddress.getLocalHost().getHostAddress();
            System.out.println("────────────────────────────────────────────────────");
            System.out.println("  서버 주소 : " + serverIp);
            System.out.println("  서버 포트 : " + Config.GAME_SERVER_PORT);
            System.out.println("────────────────────────────────────────────────────");
            System.out.println("  >> LINEAGE SERVER INITIALIZATION COMPLETED. READY FOR CONNECTIONS.");
        } catch (Exception e) {
            System.out.println("  서버 포트 : " + Config.GAME_SERVER_PORT);
            System.out.println("  >> LINEAGE SERVER INITIALIZATION COMPLETED. READY FOR CONNECTIONS.");
        }
    }

    @SuppressWarnings("static-access")
    private void initDBFactory() {
        DatabaseFactory
                .getInstance()
                .init();
    }
}
