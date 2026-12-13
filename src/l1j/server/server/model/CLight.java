// 캐릭터가 주변을 밝히는 반경을 계산하고 변경된 값을 알린다.
package l1j.server.server.model;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.network.core.sc.packet.SC_Light;

final class CLight {
    private static final int LIGHT_SPELL_RADIUS = 14;

    private CLight() {
    }

    static int calculate(CCreature character) {
        final int npcRadius = character instanceof CNPC npc ? npc.getLightSize() : 0;
        final int radius = character.hasSkillEffect(CSkillId.LIGHT) ? LIGHT_SPELL_RADIUS : npcRadius;
        final CInventory inventory = character instanceof CNPC npc
                ? npc.getInventoryIfPresent() : character.getInventory();
        return inventory == null ? radius : inventory.getLightRadius(radius);
    }

    static void send(CCreature character, int radius) {
        if (character instanceof User pc) {
            SC_Light.send(pc.getNetConnection(), pc.getId(), radius);
        }
        if (!character.isInvisble()) {
            SC_Light.broadcast(character, radius);
        }
    }
}
