package l1j.server.server.model.character.fishing;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.cs.packet.User;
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

    public void StartFishing(L1PcInstance pc, int fishX, int fishY, int itemObjectId) {
        if (!CheckFishingCondition(pc) || !fishingMap(pc)) return;
        final L1ItemInstance rod = pc.getInventory().GetByServerID(itemObjectId);
        final RodSpec spec = rod == null ? null : getRod(rod.getItemId());
        final int seconds = spec == null ? 0 : spec.seconds();
        if (spec == null || seconds <= 0 || rod.getCount() <= 0 || !hasCharge(rod)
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
            if (spec.showIcon()) SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.Fishing_etc, 4497, true);
        } catch (RuntimeException failure) {
            started = false;
            _log.log(Level.WARNING, "Fishing cast failed for " + pc.getId(), failure);
        } finally {
            if (!started) EndFishing(pc);
        }
    }

    public static boolean CheckFishingCondition(L1PcInstance pc) {
        return pc != null && !pc.isFishing() && !pc.isDead() && pc.getCurrentHp() > 0
                && !pc.get_teleport() && !pc.isLogoutStarted()
                && !pc.isItemTransferBusy() && !pc.isTradeResolving() && pc.getTradeID() == 0;
    }

    private static boolean fishingMap(L1PcInstance pc) {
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
    public long TimerExpired(final L1PcInstance pc, final long nowMs) {
        if (pc == null) {
            return -1L;
        }

        try {
            return processPlayer(pc, nowMs);
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Fishing timer failed for " + pc.getId(), failure);
            EndFishing(pc);
            return -1L;
        }
    }

    public static long nextDelayMs(final L1PcInstance pc, final long nowMs) {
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

    private long processPlayer(final L1PcInstance pc, final long nowMs) {
        if (!pc.isFishing()) {
            return -1L;
        }

        if (!fishingMap(pc) || pc.isLogoutStarted()
                || pc.isDead()
                || pc.getCurrentHp() == 0) {
            EndFishing(pc);
            return -1L;
        }

        final L1ItemInstance rod = pc._fishingRod;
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

        final RodSpec spec = getRod(rod.getItemId());
        if (spec == null || spec.seconds() <= 0) {
            EndFishing(pc);
            return -1L;
        }
        prepareRodCycle(pc, rod, spec);

        if (!pc.isFishing()) return -1L;
        return pc.isItemTransferBusy() ? TICK_MS : nextDelayMs(pc, nowMillis());
    }

    private void prepareRodCycle(final L1PcInstance pc, final L1ItemInstance rod, RodSpec spec) {
        final long generation = pc.getFishingGeneration();
        final long cycleTime = pc.getFishingTime();
        final int nextSeconds = spec.seconds();
        final int mode = spec.mode();
        final int charge = rod.getChargeCount();
        final boolean exchange = spec.requiresCharge() && charge <= 0;
        final L1ItemInstance bait = spec.baitless() ? null
                : pc.getInventory().GetFirstUnequippedItemByClassID(BAIT_ITEM_ID);
        if (!spec.baitless() && bait == null) {
            EndFishing(pc);
            return;
        }
        final int slots = pc.getInventory().getSize() - (bait != null && bait.getCount() == 1 ? 1 : 0);
        final int rolled = exchange ? 0 : rollFishingDrop(mode, spec.expType());
        final int drop = rolled != 0 && slots > FISHING_MAX_SLOTS ? DROP_FULL : rolled;

        final var experience = exchange ? FishingExperienceReward.NONE : FishingExperienceReward.prepare(pc, spec, drop);
        if (spec.unlimited() && drop <= 0 && experience.credit() == 0) {
            finishRodCycle(pc, rod, generation, cycleTime, nextSeconds, mode, false, drop, null, experience);
            return;
        }

        try (L1InventoryTransaction tx = User.CheckAndSetPendingUseETCItem(pc,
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
                    final L1ItemInstance granted = tx.grant(drop >>> 4, 1);
                    if (granted == null) {
                        EndFishing(pc);
                        return;
                    }
                    specialName = (drop & 15) == DROP_SPECIAL ? granted.getItem().getName() : null;
                } else specialName = null;
            }

            experience.stage(tx, pc.getId());
            tx.onFailure(() -> {
                if (sameCycle(pc, rod, generation, cycleTime)) {
                    EndFishing(pc);
                    SC_SystemMessage.send(pc, "낚시 보상을 저장하지 못했습니다.");
                }
            });
            final Runnable finish = () -> finishRodCycle(pc, rod, generation, cycleTime, nextSeconds, mode,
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

    private void finishRodCycle(L1PcInstance pc, L1ItemInstance rod, long generation, long cycleTime,
            int nextSeconds, int mode, boolean exchange, int drop, String specialName, FishingExperienceReward experience) {
        final boolean active = sameCycle(pc, rod, generation, cycleTime);
        if (exchange) {
            if (active) EndFishing(pc);
            return;
        }

        if (active) setNextFishing(pc, nowMillis(), nextSeconds);
        experience.finish(pc);

        if (active) {
            if (drop == DROP_FULL) SC_ServerMessage.send(pc, 263);
            else if (drop == 0) SC_ServerMessage.send(pc, 1136);
        }
        if (drop > 0) notifyFishingReward(pc, drop, specialName);
        if (active && mode == MODE_NORMAL) SC_ServerMessage.send(pc, 1147);
    }

    private static boolean sameCycle(L1PcInstance pc, L1ItemInstance rod, long generation, long cycleTime) {
        return pc.isFishing() && pc.getFishingGeneration() == generation
                && pc._fishingRod == rod && pc.getFishingTime() == cycleTime;
    }

    private static void setNextFishing(
            final L1PcInstance pc,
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

    public void EndFishing(L1PcInstance pc) {
        CancelFishing(pc, 1163, false);
    }

    public void CancelFishing(L1PcInstance pc, int message, boolean forceIcon) {
        if (pc == null || (!pc.isFishing() && pc._fishingRod == null)) return;
        final L1ItemInstance rod = pc._fishingRod;
        final RodSpec spec = rod == null ? null : getRod(rod.getItemId());
        pc.setFishing(false);
        CIOThreadCallback.getInstance().stopFishing(pc);

        try {
            final long visual = SC_CharVisualUpdate.pack(pc);
            SC_CharVisualUpdate.sendPacked(pc, visual);
            SC_CharVisualUpdate.broadcastPacked(pc, visual);
            if (forceIcon || (spec != null && spec.showIcon()))
                SC_InventoryIcon.icoEnd(pc, L1SkillId.Fishing_etc);
            if (message != 0) SC_ServerMessage.send(pc, message);
        } catch (RuntimeException failure) {
            _log.log(Level.FINE, "Fishing stop notification failed for " + pc.getId(), failure);
        }
    }

    // reward helpers
    // ---------------------------------------------------------------------

    private void distribute_message(
            int owner_object_id,String message,int effect_id){
        final L1Map terrain = L1WorldMap.getInstance().findMap(5490);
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

    private void notifyFishingReward(L1PcInstance pc, int drop, String specialName) {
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
