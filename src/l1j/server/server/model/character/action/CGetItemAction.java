package l1j.server.server.model.character.action;

import java.util.logging.Level;
import java.util.logging.Logger;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.GameServer;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CTrade;
import l1j.server.server.model.inventory.warehouse.Warehouse;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.L1GroundInventory;
import l1j.server.server.model.CParty;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidSpace;
import l1j.server.server.logd.CLogD.ItemActionType;
import l1j.server.server.logd.CLogD;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.MessageUtil;

public final class CGetItemAction extends CNewAction {

    private static final long MAX_STACKABLE = 2_000_000_000L;
    private static final Logger LOG = Logger.getLogger(CGetItemAction.class.getName());
    private record Announcements(String configuredIds, int[] ids) {}
    private static volatile Announcements announcements = new Announcements("", new int[0]);

    private L1ItemInstance pickupItem;
    private CUserInventory pickupInven;
    private CInventory pickupGInven;
    private long effectiveAmount;
    private boolean disconnectAfterPickup;

    CGetItemAction(CCreatureController controller) {
        super(controller);
    }

    @Override
    public boolean OnStart() {
        final L1PcInstance owner = controller.actor();
        if (owner == null
                || owner.isDead()
                || owner.isGhost()
                || owner.get_teleport()
                || owner.isInvisble()
                || owner.isInvisDelay()
                || owner.getOnlineStatus() != 1
                || owner.getNetConnection() == null
                || !owner.getNetConnection().isConnected()) {
            return false;
        }

        final int x = controller.i0();
        final int y = controller.i1();
        final int tId = controller.i2();
        final long requestedAmount = controller.l0();

        clearTemp();
        CTrade blockedTrade = null;

        try {
            /*
             * 클라이언트 amount는 신뢰하지 않는다.
             * 잘못된 amount 때문에 정상 ground item을 삭제하면 안 된다.
             */
            if (requestedAmount <= 0L) {
                GameServer.disconnectChar(owner);
                return true;
            }

            // OFF User::GetItem: abort the pickup as well as the trade.
            // Close outside the ground monitor; close may resync inventory.
            blockedTrade = owner.GetTrade();
            if (blockedTrade != null) return true;

            pickupGInven =
                    CWorld.getInstance().findGroundInventory(x, y, owner.getMapId());

            if (pickupGInven == null) {
                return true;
            }

            final boolean picked;

            synchronized (pickupGInven) {
                final CParty party = owner.getParty();
                final boolean partyAuto = party != null && party.GetRoutingType() == 1
                        && party.getNumOfMembers() > 1;
                if (!validatePickupLocked(owner, x, y, tId, requestedAmount, partyAuto)) {
                    return true;
                }

                final int itemId = pickupItem.getItemId();
                final int dropMobId = pickupItem.isDropMobId();

                if (!partyAuto && pickupGInven instanceof L1GroundInventory ground
                        && L1GroundInventory.supportsReceiptPickup(pickupItem)) {
                    final L1ItemInstance pickedItem = pickupItem;
                    final int count = (int) effectiveAmount;
                    if (!ground.RequestPickItem(owner, pickedItem, count, () -> {
                        try {
                            notifySinglePickup(owner, party, pickedItem, count);
                            finalizePickup(owner, tId, count, pickedItem, false);
                        } catch (RuntimeException notificationFailure) {
                            LOG.log(Level.WARNING, "Committed pickup notification failed: " + tId,
                                    notificationFailure);
                        }
                    })) blockedTrade = owner.GetTrade();
                    return true;
                }
                // Prevent remote trade attachment during legacy/party pickup.
                // Receipt pickup reserves its own gate.
                if (!pickupInven.tryBeginEquipmentChange()) {
                    blockedTrade = owner.GetTrade();
                    return true;
                }
                try {
                    blockedTrade = owner.GetTrade();
                    if (blockedTrade != null) return true;
                    if (partyAuto) {
                        picked = handlePartyDistribution(
                                owner, party, itemId, dropMobId, effectiveAmount);
                    } else {
                        picked = handleSinglePickup(
                                owner, party, effectiveAmount);
                    }
                } finally {
                    pickupInven.endEquipmentChange();
                }
            }

            /*
             * source transfer가 실제 성공한 경우에만 애니메이션/레이드 통지/
             * 전역 알림/로그를 발생시킨다.
             */
            if (!picked) {
                return true;
            }

            finalizePickup(owner, tId, effectiveAmount, pickupItem, true);
            return true;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        } finally {
            final boolean disconnectOwner = disconnectAfterPickup;
            disconnectAfterPickup = false;
            clearTemp();
            // Claim the socket close only after releasing the ground inventory.
            if (disconnectOwner) {
                try { GameServer.disconnectChar(owner); }
                catch (RuntimeException failure) { LOG.log(Level.WARNING, "Pickup disconnect failed", failure); }
            }
            if (blockedTrade != null) blockedTrade.RejectPickup(owner);
        }
    }

    @Override
    public boolean OnTick(long nowMs) {
        return true;
    }

    /**
     * 반드시 pickupGInven monitor를 잡은 상태에서 호출한다.
     */
    private boolean validatePickupLocked(
            L1PcInstance owner,
            int x,
            int y,
            int tId,
            long requestedAmount, boolean partyAuto) {

        if (owner == null
                || owner.isDead()
                || owner.isGhost()
                || owner.get_teleport()
                || owner.isInvisble()
                || owner.isInvisDelay()
                || owner.getOnlineStatus() != 1
                || owner.getNetConnection() == null
                || !owner.getNetConnection().isConnected()) {
            return false;
        }

        if (requestedAmount <= 0L) {
            return false;
        }

        /*
         * stale L1ItemInstance 참조를 사용하지 않는다.
         * 현재 ground inventory가 소유한 objectId를 lock 안에서 다시 조회한다.
         */
        final CWorldObject obj = pickupGInven.GetByServerID(tId);
        if (!(obj instanceof L1ItemInstance) || obj.getId() != tId) {
            return false;
        }

        pickupItem = (L1ItemInstance) obj;
        pickupInven = owner.getInventory();

        if (pickupInven == null) {
            return false;
        }

        /* 서버에서 pickup 금지로 표시한 item은 direct packet으로도 획득 불가. */
        if (pickupItem.is_Not_PickUp_Item() || pickupItem.isGroundPickupPending()
                || pickupItem.isGroundDropUnsettled()) {
            return false;
        }

        /*
         * 패킷 좌표가 아니라 실제 ground object 좌표/맵을 진실값으로 사용한다.
         */
        if (pickupItem.getMapId() != owner.getMapId()
                || pickupItem.getX() != x
                || pickupItem.getY() != y) {
            return false;
        }

        final int itemX = pickupItem.getX();
        final int itemY = pickupItem.getY();

        if (Math.abs(itemX - owner.getX()) >= 2
                || Math.abs(itemY - owner.getY()) >= 2) {
            return false;
        }

        if (!(pickupInven.getWeight100() > 90 && owner.is_ranking_buff())) {
            if (pickupInven.getWeight100() > 90
                    || owner.getMaxWeight() <= pickupInven.GetCarryingWeight()) {
                owner.sendPackets("소지품이 너무 무겁습니다.");
                return false;
            }
        }

        if (!pickupItem.TryPickContributedItem(owner)) {
            SC_ServerMessage.send(owner, 623);
            return false;
        }

        if (!pickupItem.canPickByItemOwner(owner, true)) {
            SC_ServerMessage.send(owner, 623);
            return false;
        }

        final long itemCount = pickupItem.getCount();

        /*
         * requestedAmount 오류와 서버 내부 itemCount 오류를 분리한다.
         * 클라이언트가 0/음수를 보냈다는 이유로 정상 ground item을 지우지 않는다.
         */
        if (itemCount <= 0L || itemCount > MAX_STACKABLE) {
            disconnectAfterPickup = true;

            pickupGInven.Pop(pickupItem);
            CWorld.getInstance().removeObject(pickupItem);
            return false;
        }

        effectiveAmount = Math.min(requestedAmount, itemCount);
        if (effectiveAmount <= 0L) {
            return false;
        }

        if (pickupItem.isStackable()) {
            if (pickupItem.getItemId() != L1ItemId.ADENA
                    && effectiveAmount > 1_000_000L) {
                owner.sendPackets("너무 많은 수량은 한 번에 획득할 수 없습니다.");
                return false;
            }

            // Admission applies to each actual share, not the entire ground stack.
            if (partyAuto && pickupItem.getItemId() == L1ItemId.ADENA) return true;

            final L1ItemInstance invItem =
                    pickupInven.GetFirstItemByClassID(pickupItem.getItemId());

            final long sum = invItem == null ? 0L : invItem.getCount();

            if (effectiveAmount + sum > MAX_STACKABLE) {
                owner.sendPackets("아이템 소지 한도를 초과합니다.");
                return false;
            }
        } else if (effectiveAmount != 1L) {
            return false;
        }

        return pickupInven.CheckAddable(
                pickupItem,
                (int) effectiveAmount) == CInventory.OK;
    }

    private boolean handlePartyDistribution(
            L1PcInstance owner,
            CParty party,
            int itemId,
            int dropMobId,
            long amount) {

        final boolean adena = itemId == L1ItemId.ADENA;
        if (!adena && dropMobId == 0 && itemId != 4100119)
            return handleSinglePickup(owner, party, amount);

        final CParty.Roster snapshot = party.GetAllMember();
        if (!snapshot.IsMember(owner) || !CheckRouteCond(owner, owner, party)) return false;
        final L1PcInstance[] members = party.getMembers();
        int reserved = 0;
        try {
            // A temporary reservation conflict must not divert a member's share.
            // These existing gates are non-blocking and reentrant in tradeItem.
            for (L1PcInstance member : members) {
                if (!CheckRouteCond(member, owner, party)) continue;
                if (member != owner && !member.getInventory().tryBeginEquipmentChange()) return false;
                members[reserved++] = member;
            }

            final int total = (int) amount;
            final int size = adena ? CheckRouteAdenaCond(members, reserved, owner, total)
                    : CheckRouteItemCond(members, reserved, total);
            if (size == 0) {
                pickupInven.CheckAddableTransfer(pickupItem, total);
                return false;
            }
            if (snapshot != party.GetAllMember() || party.GetRoutingType() != 1
                    || !CheckRouteCond(owner, owner, party)) return false;
            for (int i = 0; i < size; i++)
                if (!CheckRouteCond(members[i], owner, party)) return false;

            if (adena) return RouteAdena(members, size, owner, total);
            final int index = Config.PARTY_LOOT_MODE == 2
                    ? party.NextLootIndex(size) : GameRandom.nextInt(size);
            final L1PcInstance winner = members[index];
            if (pickupGInven.tradeItem(pickupItem, total, winner.getInventory()) == null) return false;
            party.broadcastRootMent(pickupItem.getNumberedName(total)
                    + " 획득 : " + winner.getName() + "(자동 분배)");
            return true;
        } finally {
            for (int i = reserved - 1; i >= 0; i--)
                if (members[i] != owner) members[i].getInventory().endEquipmentChange();
        }
    }

    private static boolean CheckRouteCond(L1PcInstance member, L1PcInstance owner, CParty party) {
        return member.getParty() == party && !member.isDead() && !member.isGhost()
                && !member.get_teleport() && member.getOnlineStatus() == 1
                && member.isItemTransferSession(member.getNetConnection(), member.getSessionStamp())
                && member.GetTrade() == null && member.getMapId() == owner.getMapId()
                && member.getTileLineDistance(owner) <= Config.PARTY_LOOT_RANGE;
    }

    private boolean CheckRouteItemCond(L1PcInstance member, int count) {
        final CUserInventory inventory = member.getInventory();
        final int id = pickupItem.getItemId();
        synchronized (inventory) {
            final boolean mergeCharge = !pickupItem.isStackable() && Warehouse.chargeMergeItem(id)
                    && inventory.GetFirstItemByClassID(id) != null;
            return (long) inventory.GetItemAmount(id) + (mergeCharge ? 0 : count) <= CInventory.MAX_AMOUNT
                    && inventory.CheckAddableTransfer(pickupItem, count, false) == CInventory.OK;
        }
    }

    // Stable partition: keep rejected entries at the end for gate release in finally.
    private int CheckRouteItemCond(L1PcInstance[] members, int size, int count) {
        int admitted = 0;
        for (int i = 0; i < size; i++) {
            final L1PcInstance member = members[i];
            if (!CheckRouteItemCond(member, count)) continue;
            members[i] = members[admitted];
            members[admitted++] = member;
        }
        return admitted;
    }

    private int CheckRouteAdenaCond(L1PcInstance[] members, int size, L1PcInstance owner, int total) {
        // Removing a full recipient changes every remaining share. Recalculate
        // before the first transfer, including the picker's indivisible remainder.
        while (size > 0) {
            final int each = total / size;
            final int remainder = total % size;
            int admitted = 0;
            boolean picker = false;
            for (int i = 0; i < size; i++) {
                final L1PcInstance member = members[i];
                final int share = each + (member == owner ? remainder : 0);
                if (share > 0 && !CheckRouteItemCond(member, share)) continue;
                picker |= member == owner;
                members[i] = members[admitted];
                members[admitted++] = member;
            }
            // Keep the original picker admission rule. A rejected pickup must
            // not silently award the entire ground stack to somebody else.
            if (!picker) return 0;
            if (admitted == size) return size;
            size = admitted;
        }
        return 0;
    }

    private boolean RouteAdena(L1PcInstance[] members, int size, L1PcInstance owner, int total) {
        final int each = total / size;
        final int remainder = total % size;
        for (int i = 0; i < size; i++) {
            final L1PcInstance member = members[i];
            final int share = each + (member == owner ? remainder : 0);
            if (share == 0) continue;
            if (pickupGInven.tradeItem(pickupItem, share, member.getInventory()) == null) return false;
            if (member.RootMent1) {
                try {
                    SC_SystemMessage.send(member, pickupItem.getNumberedName(share)
                            + " 획득 : " + member.getName() + "(자동 분배)");
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Party adena notification failed", failure);
                }
            }
        }
        return true;
    }

    private static boolean isPartyAuto(L1PcInstance pc) {
        final CParty party = pc != null ? pc.getParty() : null;
        return party != null && party.GetRoutingType() == 1;
    }

    private boolean handleSinglePickup(
            L1PcInstance owner,
            CParty party,
            long amount) {

        final L1ItemInstance moved =
                pickupGInven.tradeItem(
                        pickupItem,
                        (int) amount,
                        pickupInven);

        if (moved == null) {
            return false;
        }

        notifySinglePickup(owner, party, pickupItem, (int) amount);
        return true;
    }

    private static void notifySinglePickup(L1PcInstance owner, CParty party, L1ItemInstance item, int count) {
        if (party == null || party != owner.getParty()) return;
        final String distTag = isPartyAuto(owner) ? "자동 분배" : "일반 분배";
        final String msg = item.getNumberedName(count) + " 획득 : " + owner.getName() + "(" + distTag + ")";
        try (var shared = new CAsyncSendConstBuffer(
                SC_SystemMessage.nativeWriter(msg), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance member : party.getList()) {
                if (member != owner && member.getParty() == party && member.RootMent1)
                    CSharedBroadcast.sendRecipientBestEffort(shared, member);
            }
        }
    }

    private static void finalizePickup(
            L1PcInstance owner,
            int tId,
            long amount, L1ItemInstance item, boolean clearGiveItem) {

        final int attackId = owner.getId();
        final int attackHeading = owner.getHeading();
        SC_AttackStatus.send(owner, attackId, attackHeading, tId, ActionCodes.ACTION_Pickup);

        if (!owner.isGmInvis()
                && !owner.isGhost()
                && !owner.isInvisble()) {
            SC_AttackStatus.broadcast(owner, attackId, attackHeading, tId, ActionCodes.ACTION_Pickup);
        }

        if (RaidSpace.getInstance().isInInstance(owner)) {
            final RaidObject obj =
                    RaidSpace.getInstance()
                            .getOpenObject(owner.getMapId());

            if (obj != null) {
                obj.notifyRaidPickupItem(
                        owner,
                        item,
                        (int) amount);
            }
        }

        checkGlobalAnnouncement(owner, item);

        owner.refreshLight();
        if (clearGiveItem) item.setGiveItem(false);

        CLogD.getInstance().addItemAction(
                ItemActionType.Pickup,
                owner,
                item,
                (int) amount);
    }

    private static void checkGlobalAnnouncement(L1PcInstance owner, L1ItemInstance item) {
        final String configured = Config.ItemListId;
        if (configured == null || configured.isBlank()) return;
        Announcements current = announcements;
        if (!configured.equals(current.configuredIds())) current = loadAnnouncements(configured);

        for (int id : current.ids()) {
            if (item.getItemId() != id) {
                continue;
            }

            final String locName =
                    MapsTable.getInstance().getMapName(owner.getMapId());

            final String message =
                    (Config.SysMsg1 ? owner.getName() : "어느 아덴 용사")
                            + " 님께서 " + item.getName()
                            + "를(을) 획득하였습니다. [장소: "
                            + locName + "]";

            MessageUtil.toAllPlayers(message);
            MessageUtil.greenMessageToAllPlayers(message);
            break;
        }
    }

    private static synchronized Announcements loadAnnouncements(String configured) {
        if (configured.equals(announcements.configuredIds())) return announcements;
        final var ids = new IntArrayList();
        for (String value : configured.replace(" ", "").split(",")) {
            if (value.isEmpty()) continue;
            try {
                ids.add(Integer.parseInt(value));
            } catch (NumberFormatException invalid) {
                LOG.warning("Invalid Item_Listid entry: " + value);
            }
        }
        final Announcements loaded = new Announcements(configured, ids.toIntArray());
        announcements = loaded;
        return loaded;
    }

    private void clearTemp() {
        pickupItem = null;
        pickupInven = null;
        pickupGInven = null;
        effectiveAmount = 0L;
    }
}
