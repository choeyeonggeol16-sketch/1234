package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.Arrays;

import gnu.trove.list.array.TIntArrayList;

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
        try (var rows = CDefinitionScript.open("userprotectmonster")) {
            while (rows.next()) loaded.add(rows.getInt(1));
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot load userprotectmonster definition", failure);
        }
        loaded.sort();
        monsterIds = loaded.toArray();
    }

    public int getUserProtectMonsterId(int id) {
        return Arrays.binarySearch(monsterIds, id) >= 0 ? id : 0;
    }
}
