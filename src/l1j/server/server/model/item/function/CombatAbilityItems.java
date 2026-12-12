package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

/** Compatibility API; implementations live in focused combat modules. */
public final class CombatAbilityItems {
    private CombatAbilityItems() {}

    public static void 블레이즈스턴(User pc, int targetId, CItem item) { BlazeStunItemEffect.블레이즈스턴(pc, targetId, item); }
    public static void 엘븐스트라이크(User pc, int targetId, CItem item) { ElvenStrikeItemEffect.엘븐스트라이크(pc, targetId, item); }
    public static void 쉐도우(User pc, int targetId, CItem item) { ShadowBindingItemEffect.쉐도우(pc, targetId, item); }
    public static void 데몰리션(User pc, int targetId, CItem item) { DemolitionItemEffect.데몰리션(pc, targetId, item); }
    public static void 어벤저(User pc, int targetId, CItem item) { AvengerItemEffect.어벤저(pc, targetId, item); }
    public static void 콜어드밴스(User pc, int targetId, CItem item) { CallAdvanceItemEffect.콜어드밴스(pc, targetId, item); }
    public static void 전투지휘봉(User pc, int targetId, CItem item) { BattleCommandWandEffect.전투지휘봉(pc, targetId, item); }
    public static int targetDirection(User pc, int tx, int ty) { return CombatSupportItems.targetDirection(pc, tx, ty); }
}
