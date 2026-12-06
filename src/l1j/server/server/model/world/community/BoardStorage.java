package l1j.server.server.model.world.community;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.world.community.CCommunity.Article;
import l1j.server.server.model.world.community.CCommunity.ArticleHeader;

/** SQL used by the existing CacheD workers and receipt transactions. */
final class BoardStorage {
    private static final int PAGE_SIZE = 8;
    static final String POSTS = "board_posts";
    static final String SEQUENCE = "board_post_sequence";

    private BoardStorage() { }

    static List<ArticleHeader> GetArticleList(int board, int before) throws SQLException {
        final String sql = "SELECT id,name,date,title FROM board_posts WHERE board_id=? "
                + (before == 0 ? "" : "AND id<? ") + "ORDER BY id DESC LIMIT " + PAGE_SIZE;
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement query = con.prepareStatement(sql)) {
            query.setInt(1, board);
            if (before != 0) query.setInt(2, before);
            try (ResultSet rows = query.executeQuery()) {
                final List<ArticleHeader> result = new ArrayList<>(PAGE_SIZE);
                while (rows.next()) result.add(Header(rows));
                return result;
            }
        }
    }

    static Article ReadArticle(int board, int id) throws SQLException {
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement query = con.prepareStatement(
                     "SELECT id,name,date,title,content FROM board_posts WHERE board_id=? AND id=?")) {
            query.setInt(1, board);
            query.setInt(2, id);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() ? new Article(Header(rows), rows.getString(5)) : null;
            }
        }
    }

    private static ArticleHeader Header(ResultSet row) throws SQLException {
        return new ArticleHeader(row.getInt(1), row.getString(2), row.getString(3), row.getString(4));
    }

    static void Insert(Connection con, int board, String author, String date, String title, String body)
            throws SQLException {
        final int id = ReserveArticleId(con, board);
        try (PreparedStatement insert = con.prepareStatement(
                "INSERT INTO board_posts (board_id,id,name,date,title,content) VALUES (?,?,?,?,?,?)")) {
            insert.setInt(1, board);
            insert.setInt(2, id);
            insert.setString(3, author);
            insert.setString(4, date);
            insert.setString(5, title);
            insert.setString(6, body);
            if (insert.executeUpdate() != 1) throw new SQLException("Board post was not saved");
        }
    }

    private static int ReserveArticleId(Connection con, int board) throws SQLException {
        try (PreparedStatement reserve = con.prepareStatement(
                "INSERT INTO board_post_sequence (board_id,last_id) VALUES (?,0) "
                        + "ON DUPLICATE KEY UPDATE board_id=VALUES(board_id)")) {
            reserve.setInt(1, board);
            reserve.executeUpdate();
        }
        final int last;
        try (PreparedStatement sequence = con.prepareStatement(
                "SELECT last_id FROM board_post_sequence WHERE board_id=? FOR UPDATE")) {
            sequence.setInt(1, board);
            try (ResultSet rows = sequence.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing board post sequence for " + board);
                last = rows.getInt(1);
            }
        }
        final int imported;
        // Keep this a standalone consistent read. A locking subquery in an UPDATE
        // can lock adjacent board ranges and deadlock their INSERTs on empty boards.
        try (PreparedStatement highest = con.prepareStatement(
                "SELECT COALESCE(MAX(id),0) FROM board_posts WHERE board_id=?")) {
            highest.setInt(1, board);
            try (ResultSet rows = highest.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing board post number for " + board);
                imported = rows.getInt(1);
            }
        }
        final int previous = Math.max(last, imported);
        if (previous == Integer.MAX_VALUE) throw new SQLException("No post number available for board " + board);
        final int id = previous + 1;
        try (PreparedStatement advance = con.prepareStatement(
                "UPDATE board_post_sequence SET last_id=? WHERE board_id=?")) {
            advance.setInt(1, id);
            advance.setInt(2, board);
            if (advance.executeUpdate() != 1) throw new SQLException("Board post sequence was not advanced");
        }
        return id;
    }

    static boolean Delete(Connection con, int board, int id, String author) throws SQLException {
        try (PreparedStatement delete = con.prepareStatement("DELETE FROM board_posts "
                + "WHERE board_id=? AND id=? AND CAST(name AS BINARY)=CAST(? AS BINARY)")) {
            delete.setInt(1, board);
            delete.setInt(2, id);
            delete.setString(3, author);
            return delete.executeUpdate() == 1;
        }
    }
}
