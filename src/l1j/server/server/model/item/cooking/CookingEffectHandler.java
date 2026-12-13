// 요리 효과가 시작되거나 끝날 때 캐릭터 상태를 갱신한다.
package l1j.server.server.model.item.cooking;

import l1j.server.server.model.Instance.User;

public final class CookingEffectHandler {

    private CookingEffectHandler() {}

    public static boolean isCookingSkill(int skillId) {
        return CookingRegistry.containsSkill(skillId);
    }

    public static void onStart(User pc, int skillId) {
        CookingRegistry.ensureStarted(pc, skillId);
    }

    public static void onEnd(User pc, int skillId) {
        CookingRegistry.end(pc, skillId);
    }

    public static void clearRuntimeState(User pc) {
        CookingRegistry.clearRuntimeState(pc);
    }
}
