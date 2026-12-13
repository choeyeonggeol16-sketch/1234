// 소환 아이템과 해당 NPC의 식별 번호를 연결한다.
package l1j.server.server.model.item.doll;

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
