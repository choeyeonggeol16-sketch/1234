package l1j.server.server.model.item.enchant;

public record ItemEnchantee(int enchanterId, int itemId, int itemAmount, int rewardItemId,
        int rewardItemAmount, int successEffectId, int failureEffectId,
        int enchantProbabilityByMillions, boolean broadcast) {
}
