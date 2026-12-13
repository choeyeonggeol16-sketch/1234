package l1j.server.server.storage;
import l1j.server.server.templates.CCharName;

/** Only a character record exists, no live user session. */
public final class CUserDb {
    private static final CUserDb INSTANCE = new CUserDb();
    public static CUserDb getInstance() { return INSTANCE; }
    public CCharName GetCharNameById(int id) {
        if (id != 740100) throw new AssertionError("unexpected lookup " + id);
        return new CCharName(id, "OfflineOwner");
    }
}
