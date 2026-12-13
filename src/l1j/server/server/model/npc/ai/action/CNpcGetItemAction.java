// 주울 수 있는 바닥 아이템을 찾고 NPC의 소지품에 추가한다.
package l1j.server.server.model.npc.ai.action;

import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.LocalWorldMap;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.npc.ai.CDesireFactory;
import l1j.server.server.model.npc.ai.CDesirePQ;

public final class CNpcGetItemAction {

    private static final int SEARCH_COOLDOWN_TICKS = 20;
    private static final float GET_ITEM_VALUE = 6.0f;
    private static final int MAX_TARGET_DISTANCE = 15;
    private static final int AIR_FOOD_RADIUS = 4;
    private static final int SOFT_BLOCK_GIVEUP = 6;

    private static final long RETRY_SLEEP_MS = 120L;
    private static final long INVALID_TARGET_SLEEP_MS = 500L;
    private static final long PICKUP_SLEEP_MS = 1000L;

    private CNpcGetItemAction() {
    }

    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_GET_ITEM);

        onStart(creature);
        if (creature instanceof CMonster monster) {
            final CItem item = targetItem(monster);
            if (item != null) {
                CDesireFactory.MakeGetItem(monster, item, GET_ITEM_VALUE,
                        System.currentTimeMillis());
            }
            CDesirePQ.SetAsGetItem(monster, CDesirePQ.getItemDesire(monster));
        }
    }

    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }

        clearMoveState(creature);
    }

    public static byte onTick(final CNPC creature) {
        if (creature instanceof CMonster monster) {
            final CItem captured = CDesirePQ.getItemAction(monster);
            if (captured == null) return CNpcController.RESULT_DONE;
            if (CDesirePQ.topState(monster, System.currentTimeMillis())
                    != CDesirePQ.PS_GET_ITEM) return CNpcController.RESULT_DONE;
            return dGetItem.dGetItem(monster, captured);
        }
        return dGetItem.dGetItem(creature, creature != null ? targetItem(creature) : null);
    }

    public static void onEnd(
            final CNPC creature,
            final byte result) {
        CNpcActionEnd.resumePending(creature, result);
    }

    public static boolean canSearchFromAir(final CNPC npc) {
        return npc != null && !npc.isDestroyed() && !npc.isDead()
                && npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_FLY
                && npc.getCurrentHp() > 0 && npc.getCurrentHp() < npc.getMaxHp();
    }

    private static boolean isAirFood(final CItem item) {
        if (item == null || item.getItem() == null) return false;
        final int type = item.getItem().getType();
        return type == 6 || type == 7;
    }

    private static int checkAddable(CInventory inventory, CItem item) {
        return inventory == null ? CInventory.CheckAddableToEmptyNpcInventory(item, item.getCount())
                : inventory.CheckAddable(item, item.getCount());
    }

    static void searchItemFromAir(final CNPC npc) {
        if (!canSearchFromAir(npc)) return;
        if (npc.isInventoryRetired()) return;
        final CInventory inventory = npc.getInventoryIfPresent();
        CItem found = null;
        int nearest = AIR_FOOD_RADIUS + 1;
        final LocalWorldMap grid = CWorld.getInstance().getClusterGrid();
        final List<CWorldObject> nearby = grid.borrowNearby(npc, AIR_FOOD_RADIUS);
        try {
            for (CWorldObject obj : nearby) {
                if (!(obj instanceof CGroundInventory)) continue;
                final CGroundInventory ground = (CGroundInventory) obj;
                for (CItem item : ground.getItems()) {
                    if (!isAirFood(item) || !isAllowedItem(npc, item)
                            || item.getMapId() != npc.getMapId() || item.getCount() <= 0) continue;
                    final int distance = chebyshev(npc.getX(), npc.getY(), item.getX(), item.getY());
                    if (distance >= nearest || distance > AIR_FOOD_RADIUS
                            || checkAddable(inventory, item) != CInventory.OK
                            || ground.GetByServerID(item.getId()) != item) continue;
                    found = item;
                    nearest = distance;
                }
                if (nearest == 0) break;
            }
        } finally {
            grid.releaseNearby(nearby);
        }
        if (found == null || !canSearchFromAir(npc) || !isValidTargetItem(npc, found)
                || !npc.tryLandFromAir()) return;
        selectItem(npc, found, System.currentTimeMillis());
        CNpcAI.broadcastAirLanding(npc);
    }

    static boolean prepareMonsterItem(final CMonster npc, final long nowMs) {
        if (npc.isDead() || npc.isDestroyed() || npc.getCurrentHp() <= 0
                || npc.getTarget() != null || npc._desireBlockedAttackTargetId != 0) return false;
        CItem item = targetItem(npc);
        if (!npc.isPickupItem() && !isAirFood(item)) {
            if (item != null) retireItem(npc, item);
            return false;
        }
        tickSearchCooldown(npc);
        checkTarget(npc);
        if (targetItem(npc) == null && npc.isPickupItem()) {
            npc.searchTargetItem();
        }
        item = targetItem(npc);
        return item != null && CDesireFactory.MakeGetItem(npc, item, GET_ITEM_VALUE, nowMs)
                && CDesirePQ.topState(npc, nowMs) == CDesirePQ.PS_GET_ITEM;
    }

    private static void selectItem(final CNPC npc,
            final CItem item, final long nowMs) {
        if (npc instanceof CMonster monster) {
            CDesireFactory.MakeGetItem(monster, item, GET_ITEM_VALUE, nowMs);
        } else {
            targetItem(npc, item);
        }
    }

    static void retireItem(final CNPC npc, final CItem item) {
        if (npc instanceof CMonster monster) CDesirePQ.RemoveGetItem(monster, item);
        if (targetItem(npc) == item) targetItem(npc, null);
    }

    static void onInterrupted(final CNPC npc) {
        if (npc instanceof CMonster monster) CDesirePQ.SetAsGetItem(monster, null);
        clearMoveState(npc);
    }

    public static void tickSearchCooldown(final CNPC creature) {
        final int cooldown = CNpcGetItemAction.itemSearchCooldown(creature);
        if (cooldown > 0) {
            CNpcGetItemAction.itemSearchCooldown(creature, cooldown - 1);
        }
    }

    public static void checkTarget(final CNPC creature) {
        final CItem targetItem = CNpcGetItemAction.targetItem(creature);
        if (targetItem == null) {
            return;
        }

        if (!isValidTargetItem(creature, targetItem)
                && CNpcGetItemAction.targetItem(creature) == targetItem) {
            retireItem(creature, targetItem);
            if (CNpcController.currentAction(creature)
                    == CNpcController.ACTION_GET_ITEM) {
                clearMoveState(creature);
            }
        }
    }

    public static void searchTarget(final CNPC creature) {
        searchTarget(creature, MAX_TARGET_DISTANCE);
    }

    public static void searchTarget(
            final CNPC creature, final int maxDistance) {
        if (creature == null || maxDistance <= 0
                || CNpcGetItemAction.itemSearchCooldown(creature) > 0) {
            return;
        }

        CNpcGetItemAction.itemSearchCooldown(creature, SEARCH_COOLDOWN_TICKS);

        if (creature.isInventoryRetired()) return;
        final CInventory inventory = creature.getInventoryIfPresent();

        CItem nearest = null;
        int nearestDistance = maxDistance + 1;

        final LocalWorldMap grid = CWorld.getInstance().getClusterGrid();
        final List<CWorldObject> nearby = grid.borrowNearby(creature, maxDistance);
        try {
            for (CWorldObject obj : nearby) {
                if (!(obj instanceof CGroundInventory)) {
                    continue;
                }

                final CGroundInventory ground = (CGroundInventory) obj;
                if (ground.getSize() <= 0) {
                    continue;
                }

                for (CItem item : ground.getItems()) {
                    if (item == null
                            || item.getMapId() != creature.getMapId()
                            || item.getCount() <= 0
                            || ground.GetByServerID(item.getId()) != item
                            || !isAllowedItem(creature, item)) {
                        continue;
                    }

                    final int distance = chebyshev(
                            creature.getX(),
                            creature.getY(),
                            item.getX(),
                            item.getY());

                    if (distance > maxDistance
                            || distance >= nearestDistance) {
                        continue;
                    }

                    if (checkAddable(inventory, item) != CInventory.OK) {
                        continue;
                    }

                    nearest = item;
                    nearestDistance = distance;

                    if (distance == 0) {
                        selectItem(creature, nearest, System.currentTimeMillis());
                        return;
                    }
                }
            }
        } finally {
            grid.releaseNearby(nearby);
        }

        if (nearest != null) {
            selectItem(creature, nearest, System.currentTimeMillis());
        }
    }

    public static void onTargetItem(final CNPC creature) {
        final CItem targetItem =
                CNpcGetItemAction.targetItem(creature);

        if (targetItem == null
                || !isAllowedItem(creature, targetItem)) {
            return;
        }

        final int dx =
                Math.abs(creature.getX() - targetItem.getX());

        final int dy =
                Math.abs(creature.getY() - targetItem.getY());

        if (dx <= 1 && dy <= 1) {
            if (CNpcGetItemAction.targetItem(creature) == targetItem) {
                creature.pickupTargetItem(targetItem);
            }
            return;
        }

        if (!creature.isMovable()) {
            abandonTarget(
                    creature,
                    INVALID_TARGET_SLEEP_MS);
            return;
        }

        if (creature instanceof CMonster) {
            final int oldX = creature.getX(), oldY = creature.getY();
            final byte move = SetMoving.tickToPoint(creature,
                    targetItem.getX(), targetItem.getY());
            if (targetItem(creature) != targetItem) return;
            switch (move) {
            case SetMoving.RUNNING:
                if (creature.getX() != oldX || creature.getY() != oldY)
                    CNpcMoveAction.moveStuck(creature, 0);
                return;
            case SetMoving.AT_DISTANCE:
                creature.pickupTargetItem(targetItem);
                return;
            case SetMoving.DYNAMIC_BLOCKED:
                softBlocked(creature);
                return;
            default:
                abandonTarget(creature, INVALID_TARGET_SLEEP_MS);
                return;
            }
        }

        final int dir =
                CNpcMoveAction.direction(
                        creature,
                        targetItem.getX(),
                        targetItem.getY());

        if (dir >= 0 && dir < 8) {
            if (CNpcGetItemAction.targetItem(creature) != targetItem) {
                return;
            }
            if (CNpcMoveAction.moveOneStep(
                    creature,
                    dir)) {

                CNpcMoveAction.moveStuck(
                        creature,
                        0);

                return;
            }

            softBlocked(creature);
            return;
        }

        switch (dir) {
        case CNpcMoveAction.DIR_RETRY:
            CNpcController.sleep(
                    creature,
                    RETRY_SLEEP_MS);
            return;

        case CNpcMoveAction.DIR_SOFT_BLOCK:
            softBlocked(creature);
            return;

        case CNpcMoveAction.DIR_HARD_BLOCK:
        case CNpcMoveAction.DIR_INVALID:
        default:
            abandonTarget(
                    creature,
                    INVALID_TARGET_SLEEP_MS);
            return;
        }
    }

    public static void pickup(
            final CNPC creature,
            final CItem targetItem) {

        if (creature == null || targetItem == null
                || CNpcGetItemAction.targetItem(creature) != targetItem) {
            return;
        }

        if (!isAllowedItem(creature, targetItem)) {
            dGetItem.GetItemFinished(creature, targetItem, null);
            return;
        }

        final CInventory groundInventory =
                CWorld.getInstance().findGroundInventory(
                        targetItem.getX(),
                        targetItem.getY(),
                        targetItem.getMapId());

        if (groundInventory == null
                || groundInventory.GetByServerID(targetItem.getId()) != targetItem) {
            dGetItem.GetItemFinished(creature, targetItem, null);
            return;
        }

        final CInventory destination = creature.getInventory();
        if (destination == null) {
            dGetItem.GetItemFinished(creature, targetItem, null);
            return;
        }

        final int acquiredCount;
        final CItem transferred;
        synchronized (groundInventory) {
            if (groundInventory.GetByServerID(targetItem.getId()) != targetItem
                    || !isAllowedItem(creature, targetItem)) {
                acquiredCount = 0;
                transferred = null;
            } else {
                acquiredCount = targetItem.getCount();
                final boolean oldGiveItem = targetItem.isGiveItem();
                try {
                    targetItem.setGiveItem(true);
                    transferred = groundInventory.tradeItem(targetItem, acquiredCount, destination);
                } catch (IllegalStateException pendingTransfer) {
                    if (groundInventory.GetByServerID(targetItem.getId()) == targetItem)
                        targetItem.setGiveItem(oldGiveItem);
                    if (!"Item mutation refused while CacheD transfer pending".equals(pendingTransfer.getMessage()))
                        throw pendingTransfer;
                    CNpcController.sleep(creature, INVALID_TARGET_SLEEP_MS);
                    return;
                } catch (RuntimeException | Error failure) {
                    if (groundInventory.GetByServerID(targetItem.getId()) == targetItem)
                        targetItem.setGiveItem(oldGiveItem);
                    throw failure;
                }
                if (transferred == null && groundInventory.GetByServerID(targetItem.getId()) == targetItem)
                    targetItem.setGiveItem(oldGiveItem);
            }
        }

        dGetItem.GetItemFinished(creature, targetItem, transferred, acquiredCount);
    }

    private static void softBlocked(final CNPC creature) {
        final int stuck = CNpcMoveAction.incrementMoveStuck(creature);

        if (stuck >= SOFT_BLOCK_GIVEUP) {
            abandonTarget(creature, INVALID_TARGET_SLEEP_MS);
            return;
        }

        CNpcController.sleep(
                creature,
                RETRY_SLEEP_MS
                        + (stuck * 20L)
                        + (creature.getId() & 0x1f));
    }

    private static void abandonTarget(
            final CNPC creature,
            final long sleepMs) {

        retireItem(creature, targetItem(creature));
        clearMoveState(creature);
        CNpcController.sleep(creature, sleepMs);
    }

    private static void clearMoveState(final CNPC creature) {
        if (creature instanceof CMonster) SetMoving.clear(creature);
        CNpcMoveAction.resetMoveBlockedState(creature);
        CNpcMoveAction.invalidatePath(creature);
    }

    static boolean isValidTargetItem(
            final CNPC creature,
            final CItem item) {

        if (creature == null
                || item == null || item.getCount() <= 0
                || !isAllowedItem(creature, item)
                || item.getMapId() != creature.getMapId()
                || chebyshev(
                        creature.getX(),
                        creature.getY(),
                        item.getX(),
                        item.getY()) > MAX_TARGET_DISTANCE) {
            return false;
        }

        final CInventory groundInventory =
                CWorld.getInstance().findGroundInventory(
                        item.getX(),
                        item.getY(),
                        item.getMapId());

        return groundInventory != null && groundInventory.GetByServerID(item.getId()) == item;
    }

    static boolean isAllowedItem(
            final CNPC creature, final CItem item) {
        if (creature == null || item == null || item.getItem() == null) {
            return false;
        }
        if (!item.TryPickContributedItem(creature)) return false;
        if (creature instanceof CPet) {
            final User master =
                    ((CPet) creature).get_master();
            return master != null && item.canPickByItemOwner(master, false);
        }
        return true;
    }

    private static int chebyshev(
            final int x0,
            final int y0,
            final int x1,
            final int y1) {
        return Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
    }

    public static CItem targetItem(final CNPC npc) {
        return npc._targetItem;
    }

    public static void targetItem(
            final CNPC npc,
            final CItem item) {
        npc._targetItem = item;
    }

    public static int itemSearchCooldown(final CNPC npc) {
        return npc._itemSearchCooldown;
    }

    public static void itemSearchCooldown(
            final CNPC npc,
            final int cooldown) {
        npc._itemSearchCooldown = cooldown;
    }
}
