package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

/** Compatibility API; implementations live in focused combat modules. */
public final class CombatAbilityItems {
    private CombatAbilityItems() {}

    public static void 블레이즈스턴(L1PcInstance pc, int targetId, L1ItemInstance item) { BlazeStunItemEffect.블레이즈스턴(pc, targetId, item); }
    public static void 엘븐스트라이크(L1PcInstance pc, int targetId, L1ItemInstance item) { ElvenStrikeItemEffect.엘븐스트라이크(pc, targetId, item); }
    public static void 쉐도우(L1PcInstance pc, int targetId, L1ItemInstance item) { ShadowBindingItemEffect.쉐도우(pc, targetId, item); }
    public static void 데몰리션(L1PcInstance pc, int targetId, L1ItemInstance item) { DemolitionItemEffect.데몰리션(pc, targetId, item); }
    public static void 어벤저(L1PcInstance pc, int targetId, L1ItemInstance item) { AvengerItemEffect.어벤저(pc, targetId, item); }
    public static void 콜어드밴스(L1PcInstance pc, int targetId, L1ItemInstance item) { CallAdvanceItemEffect.콜어드밴스(pc, targetId, item); }
    public static void 전투지휘봉(L1PcInstance pc, int targetId, L1ItemInstance item) { BattleCommandWandEffect.전투지휘봉(pc, targetId, item); }
    public static int targetDirection(L1PcInstance pc, int tx, int ty) { return CombatSupportItems.targetDirection(pc, tx, ty); }
}
