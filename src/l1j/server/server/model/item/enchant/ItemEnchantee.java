// 강화 대상별 재료와 보상 수량, 성공 확률을 보관한다.
package l1j.server.server.model.item.enchant;

public record ItemEnchantee(int enchanterId, int itemId, int itemAmount, int rewardItemId,
        int rewardItemAmount, int successEffectId, int failureEffectId,
        int enchantProbabilityByMillions, boolean broadcast) {
}
