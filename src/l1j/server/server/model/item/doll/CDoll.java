package l1j.server.server.model.item.doll;

import l1j.server.server.model.Instance.L1PcInstance;

/** Immutable shared definition; activation state is never stored here. */
public final class CDoll extends CSprite implements DollRegistry.Def {
    private final int crystalCost;
    private final int maxLevelExclusive;
    private final DollRegistry.Profile profile;

    CDoll(int itemId, int npcId, int crystalCost, int maxLevelExclusive, DollRegistry.Profile profile) {
        super(itemId, npcId);
        this.crystalCost = crystalCost;
        this.maxLevelExclusive = maxLevelExclusive;
        this.profile = java.util.Objects.requireNonNull(profile);
    }

    public int getCrystalCost() { return crystalCost; }
    public int getMaxLevelExclusive() { return maxLevelExclusive; }
    public int getDollType() { return profile.getDollType(); }
    public String getName() { return profile.getName(); }
    public DollRegistry.Profile getProfile() { return profile; }
    public DollRegistry.CombatProc getCombatProc() { return profile.combatProc(); }
    public int[] applyDirect(L1PcInstance pc, int sign, int[] snapshot) {
        return profile.applyDirect(pc, sign, snapshot);
    }
}
