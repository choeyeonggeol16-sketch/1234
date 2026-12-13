package l1j.server.server.model.Instance;

/** Real NPC fields without starting an AI, an expiry timer or a world registration. */
public final class CSummon extends CNPC {
    public CSummon() { super(null); }
    public boolean isExsistMaster() { return getMaster() != null; }
}
