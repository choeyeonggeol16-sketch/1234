package l1j.server.server.model.item.function;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;

/** Area-damage consumables. Inventory debit is durable before damage or packets. */
public final class AreaDamageItems {
    private AreaDamageItems() { }

    public static void use(User pc, CItem input, int targetId, int itemId) {
        if (pc == null || input == null || input.getItemId() != itemId) return;
        final int map = pc.getMapId();
        switch (itemId) {
            case 30055:
                if (!((map >= 2101 && map <= 2201)
                        || (map >= 12152 && map <= 12200))) {
                    SC_SystemMessage.send(pc, "특정지역에서만 사용이 가능합니다.");
                    return;
                }
                break;
            case 3000425:
                if (!((map >= 1911 && map <= 1912) || map == 623 || map == 1 || map == 2)) {
                    SC_SystemMessage.send(pc, "해당맵에서만 사용가능 합니다.");
                    return;
                }
                if (pc.getLevel() <= 70) {
                    SC_SystemMessage.send(pc, "레벨 69까지만 사용가능 합니다.");
                    return;
                }
                break;
            case 711:
                if (!((map >= 1911 && map <= 1912) || map == 623)) {
                    SC_SystemMessage.send(pc, "해당맵에서만 사용가능 합니다.");
                    return;
                }
                if (pc.getLevel() > 75) {
                    SC_SystemMessage.send(pc, "레벨 74까지만 사용가능 합니다.");
                    return;
                }
                break;
            default:
                return;
        }
        if (pc.isInvisble()) return;
        // Capture the original target identity, not merely a potentially reused object ID.
        // The original code consumed even when the target ID could not be resolved.
        final CWorldObject target = CWorld.getInstance().findObject(targetId);
        ItemReceiptOperations.UseDurableConsume(pc, input, () -> {
            try {
                CreatureItemActions.cancelAbsoluteBarrier(pc);
                if (target == null || CWorld.getInstance().findObject(targetId) != target) return;
                final int damage = itemId == 30055 ? 250 : itemId == 3000425 ? 50 : 100;
                final int effect = itemId == 30055 ? 762 : itemId == 3000425 ? 5789 : 16060;
                for (CWorldObject object : CWorld.getInstance().getVisiblePoint(target, 4)) {
                    if (object instanceof CMonster monster) {
                        monster.receiveDamageWithMotion(pc, damage);
                    } else if (itemId == 30055
                            && (object instanceof CDoor || object instanceof CControlTower)) {
                        ((CNPC) object).receiveDamage(pc, damage);
                    }
                }
                try {
                    SC_UseAttackSkill.send(pc.getNetConnection(), pc, target.getId(), effect,
                            target.getX(), target.getY(), ActionCodes.ACTION_SkillAttack, 0);
                } catch (RuntimeException notificationFailure) {
                    CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                            "Area item attack notification failed after commit", notificationFailure);
                }
                try {
                    SC_UseAttackSkill.broadcast(pc, target.getId(), effect,
                            target.getX(), target.getY(), ActionCodes.ACTION_SkillAttack, 0);
                } catch (RuntimeException notificationFailure) {
                    CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                            "Area item attack broadcast failed after commit", notificationFailure);
                }
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, input);
            }
        });
    }
}
