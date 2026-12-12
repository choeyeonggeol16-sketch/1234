package l1j.server.server.model.character.companion.instance;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.cached.CTransaction;

/** The daily calendar and durable manual reset used by every pet training claim. */
public final class CompanionTraining {
    private static final long DAY_MS = TimeUnit.DAYS.toMillis(1);
    private static final String RESET_ROW = "SELECT reset_at, bootstrap_at FROM companion_training_reset WHERE id=1";

    private CompanionTraining() {}

    public static long cycleStartMillis(long now, int resetHour) {
        if (resetHour < 0 || resetHour > 23) {
            throw new IllegalArgumentException("Invalid pet training reset hour: " + resetHour);
        }
        long offset = TimeUnit.HOURS.toMillis(resetHour - 9L);
        return now - Math.floorMod(now - offset, DAY_MS);
    }

    public static long lockManualReset(Connection con) throws SQLException {
        return readReset(con, " LOCK IN SHARE MODE");
    }

    private static long readReset(Connection con, String lock) throws SQLException {
        try (var statement = con.prepareStatement(RESET_ROW + lock);
             var result = statement.executeQuery()) {
            if (!result.next() || result.getLong(2) <= 0L) {
                throw new SQLException("Pet training migration has not been applied");
            }
            return result.getLong(1);
        }
    }

    static void resetAll() throws SQLException {
        CTransaction.persistEconomy(GameRandom.receiptId(), 0, 0, new CTransaction.Mutation[]{con -> {
            CTransaction.requireTransactionalTables(con, "companion_training_reset");
            long reset = Math.max(readReset(con, " FOR UPDATE"), System.currentTimeMillis()) + 1L;
            try (var statement = con.prepareStatement(
                    "UPDATE companion_training_reset SET reset_at=? WHERE id=1")) {
                statement.setLong(1, reset);
                if (statement.executeUpdate() != 1) throw new SQLException("Pet reset row disappeared");
            }
        }});
    }
}
