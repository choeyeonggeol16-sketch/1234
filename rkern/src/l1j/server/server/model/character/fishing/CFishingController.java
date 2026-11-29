package l1j.server.server.model.character.fishing;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.ActionCodes;
import l1j.server.server.GameServerSetting;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.Exp.CalcExp;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.User;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Fishing;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Pledge.Proto.SC_REST_EXP_INFO_NOTI;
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
        final int directExp = spec.directExp();
        final byte expType = spec.expType();
        final int charge = rod.getChargeCount();
        final boolean exchange = spec.requiresCharge() && charge <= 0;
        final boolean unlimited = spec.unlimited();
        final int drop;
        final String specialName;
        // Baitless unlimited rod: no inventory work on a missed catch or
        // a catch rejected by the existing 164-slot fishing limit.
        final int unlimitedRoll = unlimited ? rollFishingDrop(mode, expType) : 0;
        if (unlimited && (unlimitedRoll == 0 || pc.getInventory().getSize() > FISHING_MAX_SLOTS)) {
            finishRodCycle(pc, rod, generation, cycleTime, nextSeconds, mode, directExp, expType,
                    false, unlimitedRoll == 0 ? 0 : DROP_FULL, null);
            return;
        }
        try (L1InventoryTransaction tx = User.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey("item-use:", pc.getId()))) {
            int slots = pc.getInventory().getSize();
            if (!spec.baitless()) {
                // Same first eligible stack as the transaction template debit.
                // Track its removal for the original post-debit slot limit.
                final L1ItemInstance bait = pc.getInventory().GetFirstUnequippedItemByClassID(BAIT_ITEM_ID);
                if (bait == null || !tx.debit(bait, 1)) {
                    EndFishing(pc);
                    return;
                }
                if (bait.getCount() == 1) slots--;
            }
            if (exchange) {
                if (!tx.debit(rod, 1) || tx.grant(spec.replacement(), 1) == null) {
                    EndFishing(pc);
                    return;
                }
                drop = 0;
                specialName = null;
            } else {
                if (spec.requiresCharge()) tx.changeChargeCount(rod, charge - 1);
                final int rolled = unlimited ? unlimitedRoll : rollFishingDrop(mode, expType);
                drop = rolled != 0 && slots > FISHING_MAX_SLOTS ? DROP_FULL : rolled;
                if (drop > 0) {
                    // Commit the fish together with the bait/charge, never as
                    // a separate post-commit storeItem operation.
                    final L1ItemInstance granted = tx.grant(drop >>> 4, 1);
                    if (granted == null) {
                        EndFishing(pc);
                        return;
                    }
                    specialName = (drop & 15) == DROP_SPECIAL ? granted.getItem().getName() : null;
                } else specialName = null;
            }
            tx.onFailure(() -> {
                if (sameCycle(pc, rod, generation, cycleTime)) {
                    EndFishing(pc);
                    SC_SystemMessage.send(pc, "낚시 아이템 처리를 저장하지 못했습니다.");
                }
            });
            CDB.RequestUseItem(pc, tx, () -> finishRodCycle(pc, rod, generation, cycleTime,
                    nextSeconds, mode, directExp, expType, exchange, drop, specialName));
        } catch (RuntimeException failure) {
            if (sameCycle(pc, rod, generation, cycleTime)) EndFishing(pc);
            _log.log(Level.WARNING, "Fishing rod receipt prepare failed", failure);
        }
    }

    private void finishRodCycle(L1PcInstance pc, L1ItemInstance rod, long generation, long cycleTime,
            int nextSeconds, int mode, int directExp, byte expType, boolean exchange,
            int drop, String specialName) {
        final boolean active = sameCycle(pc, rod, generation, cycleTime);
        if (exchange) {
            if (active) EndFishing(pc);
            return;
        }

        // Advance the committed cycle before optional experience or packets can fail.
        if (active) setNextFishing(pc, nowMillis(), nextSeconds);

        // The original owner receives experience for a committed catch even after putting the rod away.
        final int oldExp = pc.getExp();
        if (mode == 0 && !(pc.getLevel() >= Config.LIMITLEVEL
                && oldExp >= ExpTable.getExpByLevel(Config.LIMITLEVEL + 1))) {
            CalcExp.AddExp(pc, directExp, 0);
        }
        if (drop > 0) applyCatchExperience(pc, expType);
        if (pc.getExp() != oldExp && !pc.isLogoutStarted()) {
            try {
                pc.save();
            } catch (RuntimeException failure) {
                _log.log(Level.WARNING, "Fishing character save admission failed for " + pc.getId(), failure);
            }
        }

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

    private void notifyGrowthExperienceLimit(L1PcInstance pc, byte expType) {
        try {
            final int level = Math.max(pc.getLevel(), 2);
            final FishingExperience eInfo = getExperience(expType, level);

            if (eInfo == null) {
                return;
            }

            if (Config.STANDBY_SERVER) {
                SC_SystemMessage.send(pc, "오픈대기중에는 경험치를 획득할 수 없으며 물품은 낚입니다");
                return;
            }

            if (pc.getLevel() >= Config.LIMITLEVEL) {
                SC_SystemMessage.send(pc, "더 이상 경험치를 획득 할 수 없습니다.");
            }

        } catch (Exception e) {
            _log.log(Level.WARNING, "Fishing experience limit notice failed", e);
        }
    }

    private void awardAncientExperience(L1PcInstance pc, byte expType) {
        try {
            final int level = Math.max(pc.getLevel(), 2);
            final FishingExperience eInfo = getExperience(expType, level);

            if (eInfo == null) {
                return;
            }

            if (Config.STANDBY_SERVER) {
                SC_SystemMessage.send(pc, "오픈대기중에는 경험치를 획득할 수 없으며 물품은 낚입니다");
                return;
            }

            final int needExp = ExpTable.getNeedExpNextLevel(52);
            double exp = needExp * eInfo.baseExp();

            final int ain = pc.getAccount().getBlessOfAin();

            if (ain >= 10000) {
                double ainEffect = 1D;

                if (ain > 20000) {
                    ainEffect += 0.3D;
                }

                if (pc.hasSkillEffect(L1SkillId.DRAGON_TOPAZ) && ain >= 20000) {
                    ainEffect += 0.8D;
                }

                exp += (exp * ainEffect);

                pc.getAccount().addBlessOfAin(
                        -(int) SC_REST_EXP_INFO_NOTI.calcDecreaseCharacterEinhasad(
                                pc,
                                exp * eInfo.ainRatio()),
                        pc);
            }

            if (pc.PC방_버프) {
                exp *= 1.1D;
            }

            exp *= eInfo.multiplier();
            exp = Math.max(1D, exp);

            final int maxLevel =
                    GameServerSetting.getInstance().get_maxLevel();

            if (pc.getLevel() >= maxLevel) {
                final int maxExp =
                        ExpTable.getExpByLevel(maxLevel + 1);

                if (pc.getExp() + exp >= maxExp) {
                    return;
                }
            }

            final int nextLevelExp =
                    ExpTable.getExpByLevel(level + 1);

            if ((exp + pc.getExp()) > nextLevelExp) {
                exp = nextLevelExp - pc.getExp();
            }

            pc.addExp((int) exp);

        } catch (Exception e) {
            _log.log(Level.WARNING, "Ancient fishing experience credit failed", e);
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

    private void applyCatchExperience(L1PcInstance pc, byte expType) {
        switch (expType) {
            case EXP_GROWN_UP, EXP_HIGH_GROWN_UP -> notifyGrowthExperienceLimit(pc, expType);
            case EXP_ANCIENT_SILVER, EXP_ANCIENT_GOLD -> awardAncientExperience(pc, expType);
            default -> { }
        }
    }

}
