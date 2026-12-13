package l1j.server.server.model.character.fishing;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Fishing;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_FISHING_NOT;
import l1j.server.server.storage.CacheD;

import static l1j.server.server.model.character.fishing.CFishingDB.*;

/**
 * 낚시 컨트롤러
 */
public final class CFishingController {

    private static final Logger _log =
            Logger.getLogger(CFishingController.class.getName());

    private static final long TICK_MS = 1000L;
    private static final long FISHING_GRACE_MS = 1000L;

    private static final class Holder {
        private static final CFishingController INSTANCE =
                new CFishingController();
    }

    public static CFishingController getInstance() {
        return Holder.INSTANCE;
    }

    private CFishingController() {
    }


    // ---------------------------------------------------------------------
    // membership -> CIO owner timer
    // ---------------------------------------------------------------------

    public void StartFishing(User pc, int fishX, int fishY, int itemObjectId) {
        if (!CheckFishingCondition(pc) || !fishingMap(pc)) return;
        final CItem rod = pc.getInventory().GetByServerID(itemObjectId);
        final CFishingRodInfo spec = rod == null ? null : FindFishingRod(rod.getItemId());
        final int seconds = spec == null ? 0 : spec.seconds();
        if (spec == null || seconds <= 0 || rod.getCount() <= 0 || !spec.hasCharge(rod)
                || (!spec.baitless() && pc.getInventory().GetUnequippedItemAmount(BAIT_ITEM_ID) <= 0)) {
            SC_ServerMessage.send(pc, 1137);
            return;
        }

        pc._fishingRod = rod;
        pc._fishingX = fishX;
        pc._fishingY = fishY;
        pc.setFishing(true);
        pc.setFishingReady(true);
        pc.setFishingTime(nowMillis() + (long) seconds * 1000L);
        boolean started = false;
        try {
            started = CIOThreadCallback.getInstance().startFishing(pc) != null;
            if (!started) return;
            SC_Fishing.send(pc, pc.getId(), ActionCodes.ACTION_Fishing, fishX, fishY);
            SC_Fishing.broadcast(pc, pc.getId(), ActionCodes.ACTION_Fishing, fishX, fishY);
            SC_FISHING_NOT.sendCreate(pc, seconds);
            if (spec.showIcon()) SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.Fishing_etc, 4497, true);
        } catch (RuntimeException failure) {
            started = false;
            _log.log(Level.WARNING, "Fishing cast failed for " + pc.getId(), failure);
        } finally {
            if (!started) EndFishing(pc);
        }
    }

    public static boolean CheckFishingCondition(User pc) {
        return pc != null && !pc.isFishing() && !pc.isDead() && pc.getCurrentHp() > 0
                && !pc.get_teleport() && !pc.isLogoutStarted()
                && !pc.isItemTransferBusy() && !pc.isTradeResolving() && pc.getTradeID() == 0;
    }

    private static boolean fishingMap(User pc) {
        return pc.getMapId() == 5490 || pc.getMapId() == 4;
    }

    public static long nowMillis() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    /**
     * CIOThread의 FishingTask에서 호출한다.
     *
     * @return 다음 실행까지 delay(ms), 종료면 -1
     */
    public long TimerExpired(final User pc, final long nowMs) {
        if (pc == null) {
            return -1L;
        }

        try {
            return AsyncTimerExpired(pc, nowMs);
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Fishing timer failed for " + pc.getId(), failure);
            EndFishing(pc);
            return -1L;
        }
    }

    public static long nextDelayMs(final User pc, final long nowMs) {
        if (pc == null || !pc.isFishing()) {
            return -1L;
        }

        final long fishingTime = pc.getFishingTime();

        final long dueMs = fishingTime + FISHING_GRACE_MS + 1L;
        final long delay = dueMs - nowMs;
        return delay > 0L ? delay : 1L;
    }

    // ---------------------------------------------------------------------
    // player processing
    // ---------------------------------------------------------------------

    private long AsyncTimerExpired(final User pc, final long nowMs) {
        if (!pc.isFishing()) {
            return -1L;
        }

        if (!fishingMap(pc) || pc.isLogoutStarted()
                || pc.isDead()
                || pc.getCurrentHp() == 0) {
            EndFishing(pc);
            return -1L;
        }

        final CItem rod = pc._fishingRod;
        if (rod == null || pc.getInventory().GetByServerID(rod.getId()) != rod
                || rod.getCount() <= 0) {
            EndFishing(pc);
            return -1L;
        }
        // Never mutate charge, bait or rewards while an economy receipt owns
        // the character inventory. Retry on the existing fishing timer.
        if (pc.isItemTransferBusy() || pc.isTradeResolving() || pc.getTradeID() != 0) {
            return TICK_MS;
        }

        final long fishingTime = pc.getFishingTime();
        if (nowMs <= fishingTime + FISHING_GRACE_MS) {
            return nextDelayMs(pc, nowMs);
        }

        final CFishingRodInfo spec = FindFishingRod(rod.getItemId());
        if (spec == null || spec.seconds() <= 0) {
            EndFishing(pc);
            return -1L;
        }
        PrepareRodCycle(pc, rod, spec);

        if (!pc.isFishing()) return -1L;
        return pc.isItemTransferBusy() ? TICK_MS : nextDelayMs(pc, nowMillis());
    }

    private void PrepareRodCycle(final User pc, final CItem rod, CFishingRodInfo spec) {
        final long generation = pc.getFishingGeneration();
        final long cycleTime = pc.getFishingTime();
        final int nextSeconds = spec.seconds();
        final int charge = rod.getChargeCount();
        final boolean exchange = spec.requiresCharge() && charge <= 0;
        final CItem bait = spec.baitless() ? null
                : pc.getInventory().GetFirstUnequippedItemByClassID(BAIT_ITEM_ID);
        if (!spec.baitless() && bait == null) {
            EndFishing(pc);
            return;
        }
        final int slots = pc.getInventory().getSize() - (bait != null && bait.getCount() == 1 ? 1 : 0);
        final int rolled = exchange ? 0 : spec.rollFishingDrop();
        final int drop = rolled != 0 && slots > FISHING_MAX_SLOTS ? DROP_FULL : rolled;

        final var experience = exchange ? CFishingExpReward.NONE : CFishingExpReward.Prepare(pc, spec, drop);
        if (spec.unlimited() && drop <= 0 && experience.credit() == 0) {
            FinishRodCycle(pc, rod, generation, cycleTime, nextSeconds, spec, false, drop, null, experience);
            return;
        }

        try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (bait != null && !tx.debit(bait, 1)) {
                EndFishing(pc);
                return;
            }
            final String specialName;
            if (exchange) {
                if (!tx.debit(rod, 1) || tx.grant(spec.replacement(), 1) == null) {
                    EndFishing(pc);
                    return;
                }
                specialName = null;
            } else {
                if (spec.requiresCharge()) tx.changeChargeCount(rod, charge - 1);
                if (drop > 0) {
                    final CItem granted = tx.grant(drop >>> 4, 1);
                    if (granted == null) {
                        EndFishing(pc);
                        return;
                    }
                    specialName = (drop & 15) == DROP_SPECIAL ? granted.getItem().getName() : null;
                } else specialName = null;
            }

            experience.Stage(tx, pc.getId());
            tx.onFailure(() -> {
                if (sameCycle(pc, rod, generation, cycleTime)) {
                    EndFishing(pc);
                    SC_SystemMessage.send(pc, "낚시 보상을 저장하지 못했습니다.");
                }
            });
            final Runnable finish = () -> FinishRodCycle(pc, rod, generation, cycleTime, nextSeconds, spec,
                    exchange, drop, specialName, experience);
            if (experience.credit() > 0) {
                tx.commitAfterInventoryRelease(() -> pc.publishCommittedExperience(experience.credit()), finish);
            } else {
                tx.commitAfterInventoryRelease(finish);
            }
        } catch (RuntimeException failure) {
            if (sameCycle(pc, rod, generation, cycleTime)) EndFishing(pc);
            _log.log(Level.WARNING, "Fishing rod receipt prepare failed", failure);
        }
    }

    private void FinishRodCycle(User pc, CItem rod, long generation, long cycleTime,
            int nextSeconds, CFishingRodInfo spec, boolean exchange, int drop, String specialName, CFishingExpReward experience) {
        final boolean active = sameCycle(pc, rod, generation, cycleTime);
        if (exchange) {
            if (active) EndFishing(pc);
            return;
        }

        if (active) setNextFishing(pc, nowMillis(), nextSeconds);
        experience.Finish(pc);

        if (active) {
            if (drop == DROP_FULL) SC_ServerMessage.send(pc, 263);
            else if (drop == 0) SC_ServerMessage.send(pc, 1136);
        }
        if (drop > 0) notifyFishingReward(pc, drop, specialName);
        if (active && spec.normal()) SC_ServerMessage.send(pc, 1147);
    }

    private static boolean sameCycle(User pc, CItem rod, long generation, long cycleTime) {
        return pc.isFishing() && pc.getFishingGeneration() == generation
                && pc._fishingRod == rod && pc.getFishingTime() == cycleTime;
    }

    private static void setNextFishing(
            final User pc,
            final long nowMs,
            final int seconds) {

        pc.setFishingTime(nowMs + ((long) seconds * 1000L));
        try {
            SC_FISHING_NOT.sendCreate(pc, seconds);
        } catch (RuntimeException noticeFailure) {
            _log.log(Level.WARNING, "Fishing timer notification failed", noticeFailure);
        }
    }

    // ---------------------------------------------------------------------
    // stop
    // ---------------------------------------------------------------------

    public void EndFishing(User pc) {
        CancelFishing(pc, 1163, false);
    }

    public void CancelFishing(User pc, int message, boolean forceIcon) {
        if (pc == null || (!pc.isFishing() && pc._fishingRod == null)) return;
        final CItem rod = pc._fishingRod;
        final CFishingRodInfo spec = rod == null ? null : FindFishingRod(rod.getItemId());
        pc.setFishing(false);
        CIOThreadCallback.getInstance().stopFishing(pc);

        try {
            final long visual = SC_CharVisualUpdate.pack(pc);
            SC_CharVisualUpdate.sendPacked(pc, visual);
            SC_CharVisualUpdate.broadcastPacked(pc, visual);
            if (forceIcon || (spec != null && spec.showIcon()))
                SC_InventoryIcon.icoEnd(pc, CSkillId.Fishing_etc);
            if (message != 0) SC_ServerMessage.send(pc, message);
        } catch (RuntimeException failure) {
            _log.log(Level.FINE, "Fishing stop notification failed for " + pc.getId(), failure);
        }
    }

    // reward helpers
    // ---------------------------------------------------------------------

    private void distribute_message(
            int owner_object_id,String message,int effect_id){
        final CMap terrain = CWorldMap.getInstance().findMap(5490);
        CSharedBroadcast.sendWrittenMapBestEffort(terrain, SC_PacketBox.nativeGreenWriter(message));
        CSharedBroadcast.sendWrittenMapBestEffort(terrain, SC_SkillSound.nativeWriter(owner_object_id, effect_id));
    }

    private void distribute_message(int owner_object_id, int itemid) {
        switch (itemid) {
        case 41303:
            distribute_message(
                    owner_object_id,
                    "누군가가 큰 은빛 베리아나를 낚아 올렸습니다!",
                    13641);
            break;
        case 41304:
            distribute_message(
                    owner_object_id,
                    "누군가가 큰 금빛 베리아나를 낚아 올렸습니다!",
                    13639);
            break;
        case 49094:
            distribute_message(
                    owner_object_id,
                    "누군가가 고대의 은빛 베리아나를 낚아 올렸습니다!",
                    13641);
            break;
        case 49095:
            distribute_message(
                    owner_object_id,
                    "누군가가 고대의 금빛 베리아나를 낚아 올렸습니다!",
                    13639);
            break;
        default:
            break;
        }
    }

    private void notifyFishingReward(User pc, int drop, String specialName) {
        final int itemid = drop >>> 4;
        final int messageIndex = drop & 15;
        if (messageIndex == DROP_SPECIAL) {
            SC_SystemMessage.send(pc, "낚시: " + specialName + "를 획득하였습니다.");
        } else {
            SC_ServerMessage.send(pc, 1185, DROP_MESSAGES[messageIndex]);
        }
        if (Config.낚시이펙트) {
            SC_SkillSound.send(pc, pc.getId(), 763);
            SC_SkillSound.broadcast(pc, pc.getId(), 763);
        }

        distribute_message(pc.getId(), itemid);
    }

}
