// 몬스터의 외형과 속성에 맞는 공격 동작을 선택한다.
package l1j.server.server.model.npc.ai;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.animation.EActionCodes;

public final class ActionSpriteMapper {

    private ActionSpriteMapper() {
    }

    public static EActionCodes forAttack(final CNPC npc) {
        if (npc == null || npc.getNpcTemplate() == null) {
            return EActionCodes.attack;
        }

        return npc.getAttackRange() > 5
                ? EActionCodes.attack_bow
                : EActionCodes.attack;
    }
}
