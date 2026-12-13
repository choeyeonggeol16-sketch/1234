package l1j.server.server.model.Instance;

import l1j.server.server.model.CWorldObject;

/** No registry, doll activation or timers. Supports interrupted field capture. */
public final class CMagicDoll extends CWorldObject {
    public User master;
    public boolean fail;
    public User getMaster() { return master; }
    public int getCurrentSpriteId() { return 936; }
    public int getStatus() { return 4; }
    public int getHeading() { return 5; }
    public int getMoveSpeed() {
        if (fail) throw new IllegalStateException("fixture");
        return 2;
    }
    public int getLevel() { return 7; }
    public String getNameId() { return "인형"; }
    public String getTitle() { return "매지컬"; }
    public int getLongLocationReverse() { return (getY() << 16) | (getX() & 0xffff); }
}
