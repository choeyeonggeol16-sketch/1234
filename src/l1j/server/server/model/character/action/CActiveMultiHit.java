package l1j.server.server.model.character.action;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;

/** The CIO wheel signals due strikes. The caster's controller runs the attacks. */
public final class CActiveMultiHit implements WheelTask {
    public static final int NO_FOU_BONUS = Integer.MIN_VALUE;
    private static final int HIT_COUNT = 3;
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final long INTERVAL_NANOS = 80L * NANOS_PER_MILLI;
    private static final long OWNER_RETRY_MS = 50L;
    private static final int MAX_OWNER_RETRIES = 5;

    private final L1Map terrain;
    private final long sourceId, targetId, sourceLife, targetLife, startedAt;
    private final int sourceSession, targetSession, sourceTeleport, targetTeleport;
    private final int sourceRelocation, targetRelocation, targetObjectId, token;
    private final boolean fouSlayer;
    private volatile int nextStrike;
    private int fouCharges, ownerRetries;
    private boolean fouBonusUsed;

    public static void startTripleArrow(L1PcInstance source, L1Character target) {
        new CActiveMultiHit(source, target, source.newMultiHitToken(), false, 0).submit(source, target);
    }

    public static void startFouSlayer(L1PcInstance source, L1Character target, int token, int charges) {
        new CActiveMultiHit(source, target, token, true, charges).submit(source, target);
    }

    private CActiveMultiHit(L1PcInstance source, L1Character target, int token, boolean fouSlayer, int charges) {
        final CWorld world = CWorld.getInstance();
        terrain = source.getMap();
        sourceId = world.smartIdOf(source);
        targetId = world.smartIdOf(target);
        sourceLife = L1PcInstance.focusWaveLifeOf(source);
        targetLife = L1PcInstance.focusWaveLifeOf(target);
        sourceSession = source.getSessionStamp();
        targetSession = sessionOf(target);
        sourceTeleport = source.teleportTimerEpoch();
        targetTeleport = teleportOf(target);
        sourceRelocation = source.teleportPublicationRevision();
        targetRelocation = target.teleportPublicationRevision();
        targetObjectId = target.getId();
        this.token = token;
        this.fouSlayer = fouSlayer;
        fouCharges = charges;
        startedAt = System.nanoTime();
    }

    private void submit(L1PcInstance source, L1Character target) {
        if (!matches(source, target)) return;
        final CCreatureController controller = source.getCreatureController();
        if (controller == null || controller.actor() != source) return;
        if (!controller.AddDeferredExecutableWheelTask(this)) schedule(source, 1L);
    }

    @Override public boolean isCancelled() { return nextStrike >= HIT_COUNT; }

    @Override public void run() {
        if (isCancelled()) return;
        final CWorld world = CWorld.getInstance();
        if (!(world.findObjectBySmartId(sourceId) instanceof L1PcInstance source)
                || !(world.findObjectBySmartId(targetId) instanceof L1Character target)
                || !matches(source, target)) {
            nextStrike = HIT_COUNT;
            return;
        }
        if (!CIOThreadCallback.getInstance().postCharacterEffectOnOwner(source, this)) {
            if (++ownerRetries <= MAX_OWNER_RETRIES) schedule(source, OWNER_RETRY_MS);
            else nextStrike = HIT_COUNT;
        }
    }

    @Override public void runOnController(L1PcInstance source) {
        if (isCancelled()) return;
        final CCreatureController controller = source.getCreatureController();
        if (controller == null || !controller.IsExecutingActor(source)
                || !(CWorld.getInstance().findObjectBySmartId(targetId) instanceof L1Character target)
                || !matches(source, target)) {
            nextStrike = HIT_COUNT;
            return;
        }
        fouBonusUsed = false;
        try {
            controller.executeMultiHitStrike(this, source, target);
            if (nextStrike == HIT_COUNT - 1) {
                final long sound = SC_SkillSound.pack(source.getId(), fouSlayer ? 7020 : 15103);
                SC_SkillSound.sendPacked(source, sound);
                SC_SkillSound.broadcastFastPacked(source, sound);
            }
        } finally {
            if (++nextStrike < HIT_COUNT && matches(source, target)) {
                ownerRetries = 0;
                final long remaining = startedAt + nextStrike * INTERVAL_NANOS - System.nanoTime();
                if (remaining > 0L) {
                    schedule(source, (remaining + NANOS_PER_MILLI - 1L) / NANOS_PER_MILLI);
                } else if (!controller.AddDeferredExecutableWheelTask(this)) {
                    schedule(source, 1L);
                }
            } else {
                nextStrike = HIT_COUNT;
            }
        }
    }

    private void schedule(L1PcInstance source, long delayMs) {
        if (!CIOThreadCallback.getInstance().scheduleCharacterEffectTick(source, this, delayMs))
            nextStrike = HIT_COUNT;
    }

    boolean isTarget(L1Character target) { return target.getId() == targetObjectId; }

    int consumeFouBonus(L1PcInstance source, L1Character target) {
        if (!fouSlayer || !isTarget(target)) return NO_FOU_BONUS;
        if (fouBonusUsed || !matches(source, target)) return 0;
        fouBonusUsed = true;
        final int base = source.GetFouDmgUp();
        if (fouCharges <= 0) return base;
        --fouCharges;
        return base + 20;
    }

    boolean matches(L1PcInstance source, L1Character target) {
        if (terrain == null || source.getMultiHitToken() != token || source.getMap() != terrain || target.getMap() != terrain
                || source.getSessionStamp() != sourceSession || sessionOf(target) != targetSession
                || source.teleportTimerEpoch() != sourceTeleport || teleportOf(target) != targetTeleport
                || source.teleportPublicationRevision() != sourceRelocation
                || target.teleportPublicationRevision() != targetRelocation
                || L1PcInstance.focusWaveLifeOf(source) != sourceLife || L1PcInstance.focusWaveLifeOf(target) != targetLife
                || !isLive(source) || !isLive(target)) return false;
        final CWorld world = CWorld.getInstance();
        return world.findObjectBySmartId(sourceId) == source && world.findObjectBySmartId(targetId) == target
                && L1WorldMap.getInstance().findMap(terrain.getId()) == terrain;
    }

    private static boolean isLive(L1Character character) {
        if (character.isDead() || character.getCurrentHp() <= 0) return false;
        return switch (character) {
            case L1PcInstance pc -> !pc.get_teleport() && !pc.isLogoutStarted();
            case L1NpcInstance npc -> !npc.isDestroyed();
            default -> true;
        };
    }

    private static int sessionOf(L1Character target) {
        return target instanceof L1PcInstance pc ? pc.getSessionStamp() : 0;
    }

    private static int teleportOf(L1Character target) {
        return target instanceof L1PcInstance pc ? pc.teleportTimerEpoch() : 0;
    }
}
