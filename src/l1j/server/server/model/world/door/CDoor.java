package l1j.server.server.model.world.door;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.Instance.L1CastleGuardInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Door;
import l1j.server.server.model.network.core.sc.packet.SC_DoorPack;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.world.residence.HouseTable;
import l1j.server.server.templates.L1Npc;

/** A stationary world door with one synchronized transition for state and collision. */
public final class CDoor extends L1NpcInstance {
    private static final long serialVersionUID = 1L;
    private static final Logger LOG = Logger.getLogger(CDoor.class.getName());
    private static final int AUTO_CLOSE_TIMER = 0x444F4F52;
    private static final Set<CDoor> NEED_WORK = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean RECOVERING = new AtomicBoolean();

    private int doorId;
    private int direction;
    private int leftEdge;
    private int rightEdge;
    private int keeperId;
    private volatile int openStatus = ActionCodes.ACTION_Close;
    private volatile int crackStatus;
    private boolean retiring;
    private boolean deleteRequested;
    private L1Map attachedMap;
    private L1Map blockedMap;
    private int blockedX;
    private int blockedY;
    private int generation = 1;
    private long closeDeadline;
    private boolean timerQueued;
    private boolean retryTimer;
    private PendingUse pending;

    public CDoor(L1Npc template) { super(template); }

    @Override
    public boolean shouldUseNpcOccupancy() { return false; }

    @Override
    public void onAction(L1PcInstance pc) {
        if (getMaxHp() > 1 && getCurrentHp() > 0 && !isDead() && !isDestroyed())
            CAttackAction.attackPcNpc(pc, this, true);
    }

    @Override
    public synchronized void onPerceive(L1PcInstance player) {
        if (player == null || _destroyed) return;
        bestEffort(() -> {
            if (!SC_DoorPack.send(player, this)) return;
            player.addKnownObject(this);
            SendDoorStatus(player);
            if (isDead()) {
                SC_DoActionGFX.send(player.getNetConnection(), getId(), actionFor(ActionCodes.ACTION_DoorDie));
            } else if (crackStatus > 0) {
                SC_DoActionGFX.send(player.getNetConnection(), getId(), damageAction(crackStatus));
            }
        });
    }

    @Override
    public synchronized void deleteMe() {
        if (_destroyed) return;
        if (pending != null) {
            deleteRequested = true;
            retiring = true;
            return;
        }
        _destroyed = true;
        retiring = true;
        clearDeadline();
        clearCollision();
        bestEffort(() -> SendDoorStatus(null));
        try {
            CWorld.getInstance().leaveAndRemoveObject(this);
        } finally {
            try {
                if (getInventory() != null) getInventory().clearItems();
                allTargetClear();
                _master = null;
            } finally {
                dispose();
            }
        }
    }

    @Override
    public synchronized void receiveDamage(L1Character attacker, int damage) {
        if (!usable() || pending != null || getMaxHp() <= 1 || getCurrentHp() <= 0) return;
        final int hp = applyNpcHpDelta(-(long) damage);
        if (hp == 0) {
            destroyDoor();
            return;
        }
        if (attacker instanceof L1PcInstance player) {
            final var world = CWorld.getInstance();
            final var clan = world.getClan(player.getClanid());
            if (clan == null || clan.getCastleId() != L1CastleLocation.getCastleIdByArea(player)) {
                for (var actor : world.getVisibleObjects(player)) {
                    if (actor instanceof L1CastleGuardInstance guard) guard.setTarget(player);
                }
            }
        }
        final long maximum = getMaxHp();
        for (int remaining = 1; remaining <= 5; remaining++) {
            if (maximum * remaining / 6 <= hp) continue;
            final int grade = 6 - remaining;
            if (crackStatus != grade) {
                crackStatus = grade;
                final int action = damageAction(grade);
                setStatus(action);
                bestEffort(() -> SC_DoActionGFX.broadcast(this, action));
            }
            break;
        }
    }

    private void destroyDoor() {
        if (!Die()) return;
        try {
            clearDeadline();
            final int action = actionFor(ActionCodes.ACTION_DoorDie);
            setStatus(action);
            ValidatePlaneCollision(openStatus);
            announce(action);
        } finally {
            DeathFinished(false);
        }
    }

    private int damageAction(int grade) {
        return switch (grade) {
            case 1 -> ActionCodes.ACTION_DoorAction1;
            case 2 -> ActionCodes.ACTION_DoorAction2;
            case 3 -> ActionCodes.ACTION_DoorAction3;
            case 4 -> ActionCodes.ACTION_DoorAction4;
            case 5 -> actionFor(ActionCodes.ACTION_DoorAction5);
            default -> throw new IllegalArgumentException("Invalid door damage grade");
        };
    }

    private int actionFor(int action) {
        return switch (getCurrentSpriteId()) {
            case 11987, 11989, 11991, 12127, 12129, 12133, 12163, 12164, 12167, 12170 ->
                action == ActionCodes.ACTION_DoorDie ? 36 : action == ActionCodes.ACTION_DoorAction5 ? 35 : action;
            default -> action;
        };
    }

    public synchronized boolean Open() { return setOpen(true, false); }

    public synchronized boolean Close() { return setOpen(false, false); }

    private boolean setOpen(boolean open, boolean committed) {
        if ((!committed && !usable()) || pending != null || attachedMap == null || _destroyed || isDead()) return false;
        final int status = open ? ActionCodes.ACTION_Open : ActionCodes.ACTION_Close;
        if (openStatus == status) return false;
        clearDeadline();
        ValidatePlaneCollision(status);
        // Publish status after the matching collision so lock-free callers can trust it.
        openStatus = status;
        if (open) {
            final long duration = autoCloseDelay();
            if (duration != 0L) {
                closeDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(duration);
                processDeadline();
            }
        }
        announce(status);
        return true;
    }

    public synchronized void ResetDoorState() {
        if (attachedMap == null || _destroyed || retiring || pending != null || getMaxHp() <= 1) return;
        clearDeadline();
        setDead(false);
        setCurrentHp(getMaxHp());
        setStatus(0);
        crackStatus = 0;
        ValidatePlaneCollision(ActionCodes.ACTION_Close);
        openStatus = ActionCodes.ACTION_Close;
        announce(ActionCodes.ACTION_Close);
    }

    private boolean usable() { return attachedMap != null && !retiring && !_destroyed && !isDead(); }

    private long autoCloseDelay() {
        if (doorId == 113 || doorId == 125) return 5_000L;
        if (doorId >= 4100 && doorId <= 4111) return 300_000L;
        if (doorId >= 8001 && doorId <= 8010) return 1_800_000L;
        return 0;
    }

    private void scheduleTimer(long delay) {
        timerQueued = CIOThreadCallback.getInstance().tryScheduleNpcTimer(this, AUTO_CLOSE_TIMER, generation, delay);
        retryTimer = !timerQueued;
        if (retryTimer) NEED_WORK.add(this);
        else NEED_WORK.remove(this);
    }

    private void clearDeadline() {
        closeDeadline = 0L;
        retryTimer = false;
        if (pending == null || !pending.committed) NEED_WORK.remove(this);
    }

    @Override
    public synchronized void TimerExpired(int timer, int token) {
        if (timer != AUTO_CLOSE_TIMER) {
            super.TimerExpired(timer, token);
            return;
        }
        if (token != generation || !timerQueued) return;
        timerQueued = false;
        processDeadline();
    }

    private void processDeadline() {
        if (timerQueued || closeDeadline == 0L || attachedMap == null) return;
        if (pending != null || retiring) {
            retryTimer = true;
            NEED_WORK.add(this);
            return;
        }
        final long remaining = closeDeadline - System.nanoTime();
        if (remaining <= 0L) {
            if (!Close()) clearDeadline();
        } else {
            scheduleTimer(1L + (remaining - 1L) / 1_000_000L);
        }
    }

    /** Runs only while an existing deadline or a committed action still needs delivery. */
    public static void RetryPending() {
        if (NEED_WORK.isEmpty() || !RECOVERING.compareAndSet(false, true)) return;
        boolean submitted = false;
        try {
            submitted = CWorldWork.tryExecute(() -> {
                try {
                    for (CDoor door : NEED_WORK) bestEffort(door::recover);
                } finally {
                    RECOVERING.set(false);
                }
            });
        } finally {
            if (!submitted) RECOVERING.set(false);
        }
    }

    private synchronized void recover() {
        if (pending != null && pending.committed) Complete(pending);
        if (retryTimer) processDeadline();
        if (!retryTimer && (pending == null || !pending.committed)) NEED_WORK.remove(this);
    }

    public synchronized void EnterWorld() {
        attachedMap = getMap();
        ValidatePlaneCollision(openStatus);
        processDeadline();
    }

    public synchronized void LeaveWorld() {
        attachedMap = null;
        clearCollision();
        // The wake-up belongs to the old world attachment, but visibility removal
        // can be temporary. Keep the deadline for a subsequent EnterWorld.
        if (++generation == 0) ++generation;
        timerQueued = false;
        retryTimer = false;
        if (pending == null || !pending.committed) NEED_WORK.remove(this);
    }

    synchronized boolean ReserveRetirement() {
        if (pending != null) return false;
        retiring = true;
        return true;
    }

    synchronized void CancelRetirement() { if (!_destroyed) retiring = false; }

    public synchronized boolean CanBeOpenedBy(L1PcInstance pc, int x, int y) {
        if (pc == null || !usable() || pc.isDead() || pc.isGhost() || pc.getMap() != attachedMap
                || CWorld.getInstance().findObject(getId()) != this
                || Math.abs((long) pc.getX() - x) > 1 || Math.abs((long) pc.getY() - y) > 1
                || !nearDoor(pc.getX(), pc.getY()) || !nearDoor(x, y) || !pc.canSeeObject(this)) return false;
        final int npcId = getNpcId();
        if (npcId >= 5147 && npcId <= 5151 || npcId >= 7210013 && npcId <= 7210015
                || doorId >= 900151 && doorId <= 900154) return false;
        if (keeperId == 0) return true;
        final var clan = CWorld.getInstance().getClan(pc.getClanid());
        if (clan == null || clan.getHouseId() == 0) return false;
        final var house = HouseTable.getInstance().getHouseTable(clan.getHouseId());
        return house != null && house.getKeeperId() == keeperId;
    }

    private boolean nearDoor(int x, int y) {
        final int start = Math.min(leftEdge, rightEdge), end = Math.max(leftEdge, rightEdge);
        if (start == 0 || start == end) {
            return adjacent(x, y, getX(), getY()) || adjacent(x, y, getEntranceX(), getEntranceY());
        }
        return direction == 0
                ? x >= start - 1 && x <= end + 1 && y >= getY() - 1 && y <= getY() + 2
                : y >= start - 1 && y <= end + 1 && x >= getX() - 2 && x <= getX() + 1;
    }

    private static boolean adjacent(int x, int y, int a, int b) {
        return Math.abs((long) x - a) <= 1 && Math.abs((long) y - b) <= 1;
    }

    public synchronized void DoDoorAction(L1PcInstance pc, int x, int y) {
        if (pending != null || !CanBeOpenedBy(pc, x, y)) return;
        final boolean open = openStatus == ActionCodes.ACTION_Close;
        final boolean chest = doorId >= 8001 && doorId <= 8010;
        final boolean egg = doorId >= 7210016 && doorId <= 7210019;
        if (!open && (chest || egg)) return;
        if (doorId != 113 && !chest && !egg) {
            setOpen(open, false);
            return;
        }
        if (pc.isItemTransferBusy() || pc.getTradeID() != 0 || pc.isTradeResolving()) return;
        final PendingUse use = new PendingUse(pc, x, y, open);
        pending = use;
        DoorUse.Submit(this, use, chest, egg);
    }

    static final class PendingUse {
        final L1PcInstance pc;
        final int x;
        final int y;
        final int stamp;
        final boolean open;
        boolean committed;

        PendingUse(L1PcInstance pc, int x, int y, boolean open) {
            this.pc = pc;
            this.x = x;
            this.y = y;
            this.open = open;
            this.stamp = pc.getSessionStamp();
        }
    }

    synchronized boolean IsCurrent(PendingUse use) {
        final var client = use.pc.getNetConnection();
        return pending == use && client != null && client.ownsReadyGameSession()
                && client.getActiveChar() == use.pc && use.pc.getSessionStamp() == use.stamp
                && CanBeOpenedBy(use.pc, use.x, use.y);
    }

    synchronized void Committed(PendingUse use) {
        if (pending != use) return;
        use.committed = true;
        NEED_WORK.add(this);
    }

    synchronized void Complete(PendingUse use) {
        if (pending != use || !use.committed) return;
        pending = null;
        setOpen(use.open, true);
        if (deleteRequested) deleteMe();
        if (!retryTimer) NEED_WORK.remove(this);
    }

    synchronized void Rollback(PendingUse use) {
        if (pending != use || use.committed) return;
        pending = null;
        if (deleteRequested) deleteMe();
        if (!retryTimer) NEED_WORK.remove(this);
    }

    private void ValidatePlaneCollision(int status) {
        final L1Map map = attachedMap;
        final boolean closed = map != null && !_destroyed && !isDead() && status == ActionCodes.ACTION_Close;
        if (blockedMap != null && (!closed || blockedMap != map || blockedX != getX() || blockedY != getY()))
            clearCollision();
        if (closed && blockedMap == null) {
            blockedMap = map;
            blockedX = getX();
            blockedY = getY();
            applyCollision(map, blockedX, blockedY, 1);
        }
    }

    private void clearCollision() {
        if (blockedMap != null) applyCollision(blockedMap, blockedX, blockedY, -1);
        blockedMap = null;
    }

    private void applyCollision(L1Map map, int x, int y, int delta) {
        final int start = Math.min(leftEdge, rightEdge), end = Math.max(leftEdge, rightEdge);
        if (start == 0 || start == end) {
            map.AdjustClosedDoor(x, y, delta);
        } else {
            for (int cell = start; cell <= end; cell++) {
                if (direction == 0) map.AdjustClosedDoor(cell, y, delta);
                else map.AdjustClosedDoor(x, cell, delta);
            }
        }
    }

    private void announce(int action) {
        bestEffort(() -> SC_DoActionGFX.broadcast(this, action));
        bestEffort(() -> SendDoorStatus(null));
    }

    private void SendDoorStatus(L1PcInstance player) {
        final int x = getEntranceX(), y = getEntranceY();
        final int start = Math.min(leftEdge, rightEdge), end = Math.max(leftEdge, rightEdge);
        final int width = end - start;
        if (start == 0 || width == 0) {
            sendTile(player, x, y, getX(), getY());
        } else if (direction == 0) {
            for (int a = start; a <= end; a++) {
                sendTile(player, a, y, a, getY());
                if (width >= 5) sendTile(player, a, y - 1, a, getY());
            }
        } else {
            for (int b = start; b <= end; b++) {
                sendTile(player, x, b, getX(), b);
                if (width >= 4) sendTile(player, x + 1, b, getX(), b);
            }
        }
    }

    private void sendTile(L1PcInstance player, int x, int y, int mapX, int mapY) {
        final L1Map map = attachedMap;
        final int blocked = map != null && map.isClosedDoorCached(mapX, mapY) ? 1 : 0;
        if (player == null) SC_Door.broadcast(this, x, y, direction, blocked);
        else SC_Door.send(player, x, y, direction, blocked);
    }

    private static void bestEffort(Runnable output) {
        try { output.run(); }
        catch (RuntimeException failure) { LOG.log(Level.FINE, "Door update notification failed", failure); }
    }

    public int getDoorId() { return doorId; }
    public void setDoorId(int id) { doorId = id; }
    public int getDirection() { return direction; }
    public synchronized void setDirection(int value) {
        if (value != 0 && value != 1 || value == direction) return;
        clearCollision();
        direction = value;
        ValidatePlaneCollision(openStatus);
    }
    public int getLeftEdgeLocation() { return leftEdge; }
    public synchronized void setLeftEdgeLocation(int value) {
        if (value == leftEdge) return;
        clearCollision();
        leftEdge = value;
        ValidatePlaneCollision(openStatus);
    }
    public int getRightEdgeLocation() { return rightEdge; }
    public synchronized void setRightEdgeLocation(int value) {
        if (value == rightEdge) return;
        clearCollision();
        rightEdge = value;
        ValidatePlaneCollision(openStatus);
    }
    public int getKeeperId() { return keeperId; }
    public void setKeeperId(int value) { keeperId = value; }
    public int getOpenStatus() { return openStatus; }
    public int getEntranceX() { return direction == 0 ? getX() : getX() - 1; }
    public int getEntranceY() { return direction == 0 ? getY() + 1 : getY(); }
}
