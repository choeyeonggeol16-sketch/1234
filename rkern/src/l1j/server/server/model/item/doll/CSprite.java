package l1j.server.server.model.item.doll;

/** Shared sprite identity; not a live world object. */
public abstract class CSprite {
    private final int itemId;
    private final int npcId;

    protected CSprite(int itemId, int npcId) {
        this.itemId = itemId;
        this.npcId = npcId;
    }

    public final int getItemId() { return itemId; }
    public final int getNpcId() { return npcId; }
}
