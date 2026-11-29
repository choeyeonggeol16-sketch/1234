package l1j.server.server.model.world.community;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Exercises board storage with independent JDBC connections and no CacheD serialization. */
public final class CommunityStorageConcurrencyRegression {
    private static final int WRITERS = 8;
    private static final int BOARDS = 4;
    private static final int WRITES = 16;
    private static final int ROUNDS = 4;
    private static final int IMPORTED_ID = 100;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected disposable Net.sql JDBC URL");
        try (var clients = Executors.newVirtualThreadPerTaskExecutor();
             var inspector = connect(args[0])) {
            for (int round = 0; round < ROUNDS; round++) {
                try (var sql = inspector.createStatement()) {
                    sql.executeUpdate("DELETE FROM board_posts");
                    sql.executeUpdate("DELETE FROM board_post_sequence");
                    sql.executeUpdate("INSERT INTO board_posts (board_id,id,title) VALUES (1,100,'imported')");
                }
                var start = new CyclicBarrier(WRITERS);
                List<Future<Void>> jobs = new ArrayList<>();
                for (int w = 0; w < WRITERS; w++) {
                    final int writer = w;
                    jobs.add(clients.submit(() -> {
                        try (var con = connect(args[0])) {
                            con.setAutoCommit(false);
                            start.await(5, TimeUnit.SECONDS);
                            for (int post = 0; post < WRITES; post++) {
                                BoardStorage.Insert(con, 1 + writer % BOARDS, "writer" + writer,
                                        "26/11/29", "topic" + post, "body");
                                con.commit();
                            }
                        }
                        return null;
                    }));
                }
                for (var job : jobs) job.get(30, TimeUnit.SECONDS);
                try (var sql = inspector.createStatement();
                     var rows = sql.executeQuery("SELECT p.board_id,COUNT(*),MIN(p.id),MAX(p.id),s.last_id "
                             + "FROM board_posts p JOIN board_post_sequence s USING(board_id) "
                             + "GROUP BY p.board_id,s.last_id ORDER BY p.board_id")) {
                    for (int board = 1; board <= BOARDS; board++) {
                        int count = WRITERS / BOARDS * WRITES;
                        int high = (board == 1 ? IMPORTED_ID : 0) + count;
                        check(rows.next() && rows.getInt(1) == board && rows.getInt(2) == count + (board == 1 ? 1 : 0)
                                && rows.getInt(3) == (board == 1 ? IMPORTED_ID : 1)
                                && rows.getInt(4) == high && rows.getInt(5) == high,
                                "each board has its own monotonic number stream");
                    }
                    check(!rows.next(), "every board counted");
                }
            }
            deleteWhileWriting(args[0], clients, inspector);
            exhaustedNumbers(args[0], inspector);
        }
        System.out.println("PASS " + (ROUNDS * WRITERS * WRITES)
                + " concurrent transactions on four boards, overlap with deletion, and number exhaustion");
    }

    private static void deleteWhileWriting(String url, ExecutorService clients, Connection inspector) throws Exception {
        final int previous = IMPORTED_ID + WRITERS / BOARDS * WRITES;
        final String author;
        try (var stmt = inspector.prepareStatement("SELECT name FROM board_posts WHERE board_id=1 AND id=?")) {
            stmt.setInt(1, previous);
            try (var rows = stmt.executeQuery()) {
                check(rows.next(), "latest article exists before delete");
                author = rows.getString(1);
            }
        }
        try (var deleting = connect(url)) {
            deleting.setAutoCommit(false);
            try {
                check(BoardStorage.Delete(deleting, 1, previous, author), "old article marked for deletion");
                var writing = clients.submit(() -> {
                    try (var con = connect(url)) {
                        con.setAutoCommit(false);
                        BoardStorage.Insert(con, 1, author, "26/11/29", "alongside deletion", "body");
                        con.commit();
                    }
                    return null;
                });
                writing.get(8, TimeUnit.SECONDS);
                deleting.commit();
            } finally {
                deleting.rollback();
            }
        }
        try (var stmt = inspector.prepareStatement(
                "SELECT id FROM board_posts WHERE board_id=1 AND id>=? ORDER BY id")) {
            stmt.setInt(1, previous);
            try (var rows = stmt.executeQuery()) {
                check(rows.next() && rows.getInt(1) == previous + 1 && !rows.next(),
                        "deleting the previous maximum cannot recycle an article number");
            }
        }
    }

    private static void exhaustedNumbers(String url, Connection inspector) throws Exception {
        try (var sql = inspector.createStatement()) {
            sql.executeUpdate("INSERT INTO board_posts (board_id,id,title) VALUES (7,2147483647,'last')");
        }
        try (var con = connect(url)) {
            con.setAutoCommit(false);
            try {
                BoardStorage.Insert(con, 7, "writer", "26/11/29", "no number", "body");
                throw new AssertionError("posting must fail when no integer number remains");
            } catch (SQLException expected) {
                check(expected.getMessage().contains("No post number available"), "reported exhausted board sequence");
            } finally {
                con.rollback();
            }
        }
        try (var sql = inspector.createStatement();
             var rows = sql.executeQuery("SELECT COUNT(*) FROM board_post_sequence WHERE board_id=7")) {
            check(rows.next() && rows.getInt(1) == 0, "rejected posting leaves no sequence row");
        }
    }

    private static Connection connect(String url) throws Exception {
        return DriverManager.getConnection(url, "root", "");
    }

    private static void check(boolean value, String explanation) {
        if (!value) throw new AssertionError(explanation);
    }
}
