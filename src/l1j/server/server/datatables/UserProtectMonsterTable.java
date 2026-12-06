package l1j.server.server.datatables;

import java.sql.SQLException;
import java.util.Arrays;

import gnu.trove.list.array.TIntArrayList;
import l1j.server.DatabaseFactory;

public final class UserProtectMonsterTable {
    private static final class Holder {
        private static final UserProtectMonsterTable INSTANCE = new UserProtectMonsterTable();
    }

    private volatile int[] monsterIds = new int[0];

    public static UserProtectMonsterTable getInstance() {
        return Holder.INSTANCE;
    }

    private UserProtectMonsterTable() {
        reload();
    }

    public synchronized void reload() {
        final TIntArrayList loaded = new TIntArrayList();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var statement = connection.prepareStatement("SELECT monster_id FROM userprotectmonster");
                var rows = statement.executeQuery()) {
            while (rows.next()) loaded.add(rows.getInt(1));
        } catch (SQLException failure) {
            DatabaseFactory.logOperationFailure(UserProtectMonsterTable.class, "reload", failure);
            return;
        }
        loaded.sort();
        monsterIds = loaded.toArray();
    }

    public int getUserProtectMonsterId(int id) {
        return Arrays.binarySearch(monsterIds, id) >= 0 ? id : 0;
    }
}
