// 요리 섭취 조건을 확인하고 해당 요리의 스킬 효과를 시작한다.
package l1j.server.server.model.item.cooking;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.cooking.CookingRegistry.Def;
import l1j.server.server.model.item.cooking.CookingRegistry.Group;
import l1j.server.server.model.item.function.ItemTransactionActions;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class CookingUseService {

    private CookingUseService() {}

    private static final int COOKING_EFFECT_GFX = 6392;
    private static final Logger LOG = Logger.getLogger(CookingUseService.class.getName());

    public static void useCookingItem(User pc, CItem item) {
        if (pc == null || item == null || item.getItem() == null) return;

        final int itemId = item.getItem().getItemId();
        final Def def = CookingRegistry.byItemId(itemId);
        if (def == null) return;

        if (def.isRequireFood225() && pc.get_food() != 225) {
            SC_ServerMessage.send(pc, 74, item.getNumberedName(1));
            return;
        }

        final String itemName = item.getNumberedName(1);
        final Group group = def.getGroup();
        final int newSkillId = def.getSkillId();

        ItemTransactionActions.consume(pc, item, () -> {
            final int previousSkillId = CookingRegistry.currentSkill(pc, group);
            if (group != Group.NONE && previousSkillId != 0 && previousSkillId != newSkillId) {
                CookingRegistry.end(pc, previousSkillId);
                pc.removeSkillEffect(previousSkillId);
            }

            if (!CookingRegistry.ensureStarted(pc, newSkillId)) {
                LOG.severe("Committed cooking use could not start effect: pc="
                        + pc.getId() + " skill=" + newSkillId);
                return;
            }
            try {
                pc.setSkillEffect(newSkillId, def.getDurationSec() * 1000);
            } catch (RuntimeException | Error failure) {
                CookingRegistry.end(pc, newSkillId);
                throw failure;
            }

            try {
                SC_EffectLocation.send(pc, pc.getX(), pc.getY(), COOKING_EFFECT_GFX);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed cooking effect packet failed", failure);
            }
            try {
                SC_PacketBox.send(pc, 53, def.getIconType(), def.getDurationSec());
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed cooking icon packet failed", failure);
            }
            try {
                SC_ServerMessage.send(pc, 76, itemName);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed cooking notice failed", failure);
            }
        });
    }

    public static boolean startCookingSkill(User pc, int skillId, int timeSec) {
        if (pc == null) return false;

        final Def def = CookingRegistry.bySkillId(skillId);
        if (def == null) return false;

        final int previousSkillId = CookingRegistry.currentSkill(pc, def.getGroup());
        if (def.getGroup() != Group.NONE && previousSkillId != 0 && previousSkillId != skillId) {
            CookingRegistry.end(pc, previousSkillId);
            pc.removeSkillEffect(previousSkillId);
        }

        if (!CookingRegistry.ensureStarted(pc, skillId)) return false;

        final int duration = timeSec > 0 ? timeSec : def.getDurationSec();

        try {
            pc.setSkillEffect(skillId, duration * 1000);
        } catch (RuntimeException e) {
            CookingRegistry.end(pc, skillId);
            throw e;
        } catch (Error e) {
            CookingRegistry.end(pc, skillId);
            throw e;
        }

        SC_PacketBox.send(pc, 53, def.getIconType(), duration);
        return true;
    }

    public static final class UseSpec {
        public final int skillId;
        public final int timeSec;
        public final int cookingType;
        public final Group group;
        public final boolean requireFood225;

        public UseSpec(int skillId, int timeSec, int cookingType,
                       Group group, boolean requireFood225) {
            this.skillId = skillId;
            this.timeSec = timeSec;
            this.cookingType = cookingType;
            this.group = group;
            this.requireFood225 = requireFood225;
        }

        static UseSpec from(Def def) {
            return def == null ? null : new UseSpec(
                    def.getSkillId(),
                    def.getDurationSec(),
                    def.getIconType(),
                    def.getGroup(),
                    def.isRequireFood225());
        }
    }
}
