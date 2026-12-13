// 장비 교체와 인형 소환에 따른 회복 및 경험치 보너스를 갱신한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.User;

public final class ItemBonusHooks {
    private ItemBonusHooks() {}
    public static int calcMpTick(CMagicDoll doll) { return DollTickBonuses.calcMpTick(doll); }
    public static int calcHpTick(CMagicDoll doll) { return DollTickBonuses.calcHpTick(doll); }
    public static void onDollSpawned(User pc, CMagicDoll doll) { DollExperienceBonuses.onDollSpawned(pc, doll); }
    public static void onDollRemoved(User pc, CMagicDoll doll) { DollExperienceBonuses.onDollRemoved(pc, doll); }
    public static void onEquipChanged(User pc, CItem item, boolean equipped) { EquipmentExperienceBonuses.onEquipChanged(pc, item, equipped); }
    public static int equipmentExperiencePercent(CItem item) {
        return EquipmentExperienceBonuses.tooltipPercent(item);
    }
    public static void onEnchantChanged(User pc, CItem item) { EquipmentExperienceBonuses.onEnchantChanged(pc, item); }
}
