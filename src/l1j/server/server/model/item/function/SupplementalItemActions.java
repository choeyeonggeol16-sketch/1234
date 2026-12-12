package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.rank.business.RankBusiness;
import l1j.server.server.model.world.instance.inn.InnHelper;

final class SupplementalItemActions {
    private SupplementalItemActions() {}

    static void use(CUserSocket client, L1PcInstance pc, L1ItemInstance item, int requestedTargetId) {
        // Only dispatch the inventory instance validated at the packet entry point.
        if (pc == null || client == null || client.getActiveChar() != pc
                || item == null || item.getItem() == null
                || pc.getInventory().GetByServerID(item.getId()) != item) {
            return;
        }
        final int itemId = item.getItem().getItemId();
        final int targetId = SupplementalTargetId.select(itemId, requestedTargetId);
        if (!SupplementalElixirEligibility.allow(pc, itemId)) return;
        final L1ItemInstance target = targetId == 0 ? null : pc.getInventory().GetByServerID(targetId);
        if (!SupplementalEarringTargetRules.allow(pc, item, target, itemId)) return;

        switch (itemId) {
            // Crafting and account items
            case 5200101, 5200102, 5200103 -> CardFusionChanceItems.use(client, pc, item, itemId, target);
            case 5990 -> RankBusiness.getInstance().onExpendiantItem(pc, item);
            case 820018, 30106, 3000356, 3000363, 3000364, 3000365, 410094, 210082 ->
                    CraftingSupportAndTravelItems.use(client, pc, item, itemId, target);
            case 753 -> HeroPackageReceipt.useHeroPackageAtomic(pc, item);
            case 40097, 40119, 140119, 140329 -> UncurseScrollActions.use(client, pc, item, itemId, target);
            case 31118, 31119, 31120 -> DessertBuffConsumables.use(client, pc, item, itemId, target);
            case 210083 -> CharacterSlotReceipt.useCharacterSlotExpansionAtomic(client, pc, item);
            case 60035, 40925, 40926, 40927, 40928, 40929 ->
                    TargetedCraftingAndPurificationItems.use(client, pc, item, itemId, target);

            // World and event items
            case 3000106, 3000354, 3000394, 3000396, 3000395, 40824, 40825, 43201, 40826, 40616, 40782,
                    40783, 40692, 41208, 3000193 ->
                    WorldTravelScrollItems.use(client, pc, item, itemId, target);
            case 777000, 777001, 777002, 777003, 5100135, 875640382, 875640407, 414100, 414101, 414102,
                    40964, 41036, 3000194, 41299, 41300, 41303, 41304, 887799, 887700 ->
                    WorldRewardAndCraftItems.use(client, pc, item, itemId, target);
            case 70703, 4100653, 4100654, 43321, 32090, 32005, 32067, 32063, 32062, 32087, 32001, 32002,
                    32075, 32058, 32039, 32038, 32089, 32064, 32065, 32029, 32047, 32060, 32011, 32061,
                    32048, 32066, 32104, 875640396, 875640398, 32105, 32106, 32107 ->
                    WorldRevivalItems.use(client, pc, item, itemId, target);
            case 40003, 40566, 40700, 41121, 41130 ->
                    WorldQuestAndEventItems.use(client, pc, item, itemId, target);
            case 40017, 40507, 510012, 510013, 510014, 30084, 3000209, 3000213, 3000214 ->
                    WorldBuffAndCureItems.use(client, pc, item, itemId, target);
            case 3000432, 3000433, 3000434, 3000435, 3000436, 3000437, 3000438, 3000439, 3000440,
                    3000441, 3000442 -> WorldPetVoucherItems.use(client, pc, item, itemId, target);
            case 300001, 700001, 900001, 400001, 500001, 600001 ->
                    WorldDollPotentialItems.use(client, pc, item, itemId, target);

            case 70705 -> SC_ServerMessage.send(pc, 79);

            // Rewards and consumables
            case 3000195, 474750, 474751 -> TradingBoardAccessItems.use(pc, item, itemId, target);
            case 810011, 3000048, 40328, 45450, 45451, 45452, 45453, 12301, 41354 ->
                    EventUtilityConsumables.use(pc, item, itemId, target);
            case 145001, 145002, 145003, 145004, 145005, 145006, 145007, 145008, 145009, 145010 ->
                    ClanRewardScrollItems.use(pc, item, itemId, target);
            case 4100203, 4100140, 4100141, 4100142, 4100143, 4100144 ->
                    EquipmentSlotUnlockReceipt.useSlotUnlockAtomic(pc, item);
            case 40067, 41414, 40066, 41413, 500220, 410002, 40735, 40042, 41404, 41412 ->
                    ManaConsumables.use(pc, item, itemId, target);
            case 111556, 490028, 490029 -> ExperienceAndAlignmentItems.use(pc, item, itemId, target);
            case 1000010, 1000110, 1000120, 40493, 41019, 41027 ->
                    TemporaryEffectConsumables.use(pc, item, itemId, target);
            case 3000150, 5922794, 3000175, 4100120, 4100119, 3000039, 3000169, 718, 698, 776 ->
                    RewardReceiptConsumables.use(pc, item, itemId, target);

            // Travel and recovery
            case 3000147, 202099, 3000229, 875640424, 875640415, 3000413, 240100 ->
                    IslandReturnScrollUse.use(client, pc, item, itemId);
            case 748, 749 -> ShopTeleportAmuletUse.use(client, pc, item, itemId);
            case 40124, 30086, InnHelper.INN_KEYID, 700023 ->
                    ClanInnReturnScrollUse.use(client, pc, item, itemId);
            case 41260 -> DeployableEffectItems.use(client, pc, item, itemId);
            case 731, 3000397, 3000398, 650009, 3000128, 4100040, 60208, 60209, 60210 ->
                    TravelBuffUseItems.use(client, pc, item, itemId);
            case 700021, 60256 -> TravelUtilityExchangeItems.use(client, pc, item, itemId);
            case 700000, 4100074, 4100075, 40033, 40034, 40035, 40036, 40037, 40038 ->
                    ExperienceAndElixirUseItems.use(client, pc, item, itemId);
            case 3000126, 3000127, 89136, 875640417, 875640450, 123124, 12302 ->
                    CharacterPackageUseItems.use(client, pc, item, itemId);
            case 3000123 -> BossInvocationScrollItems.use(client, pc, item, itemId);
            case 210104 -> AccountPositionRecoveryItems.use(client, pc, item, itemId);

            // Ability items share their spell-book mapping. Unmapped IDs have no effect.
            default -> AdvancedAbilityItems.use(pc, item, itemId);
        }
    }
}
