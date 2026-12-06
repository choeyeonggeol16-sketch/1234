/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.model.inventory;

import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;

/** One registration list and one valid wheel reservation for a character session. */
public final class CEquipmentTimer {
    private static final Logger LOG = Logger.getLogger(CEquipmentTimer.class.getName());
    private static final long TICK_MILLIS = 1_000L;

    private final L1PcInstance pc;
    private final int sessionStamp;
    private L1ItemInstance[] items = new L1ItemInstance[4];
    private long[] deadlines = new long[4];
    private long[] registrations = new long[4];
    private int size;
    private long registrationSequence;
    private long reservationSequence;
    private long pendingGeneration;
    private long pendingDeadline;
    private boolean closed;
    private volatile boolean admissionFailed;
    private boolean retiring;

    public CEquipmentTimer(L1PcInstance pc, int sessionStamp) {
        this.pc = pc;
        this.sessionStamp = sessionStamp;
    }

    public boolean isForSession(int stamp) {
        return sessionStamp == stamp;
    }

    public synchronized boolean register(L1ItemInstance item) {
        if (closed || admissionFailed) return false;
        if (!currentSession()) {
            cancel();
            return false;
        }
        int slot = -1;
        for (int i = 0; i < size; i++) {
            if (items[i] == item) return true;
            if (slot < 0 && items[i] == null) slot = i;
        }
        if (slot < 0) slot = size;
        if (slot == items.length) {
            final int capacity = items.length * 2;
            items = Arrays.copyOf(items, capacity);
            deadlines = Arrays.copyOf(deadlines, capacity);
            registrations = Arrays.copyOf(registrations, capacity);
        }

        final long now = nowMillis();
        final long deadline = now + TICK_MILLIS;
        // An existing earlier wake covers this item. Keep it if admission of
        // a replacement wake fails, so an unsuccessful equip can't stop peers.
        if (pendingGeneration == 0 || deadline < pendingDeadline) {
            if (!arm(deadline, now)) {
                if (size == 0) cancel();
                return false;
            }
        } else if (!CIOThreadCallback.getInstance().hasEquipmentTickOwner(pc, sessionStamp)) return false;
        items[slot] = item;
        deadlines[slot] = deadline;
        registrations[slot] = ++registrationSequence;
        if (slot == size) size++;
        return true;
    }

    public synchronized void unregister(L1ItemInstance item) {
        for (int i = 0; i < size; i++) {
            if (items[i] != item) continue;
            remove(i);
            return;
        }
    }

    public synchronized void cancel() {
        closed = true;
        pendingGeneration = 0;
        admissionFailed = false;
        Arrays.fill(items, 0, size, null);
        size = 0;
        pc.clearEquipmentTimer(this);
    }

    /** The wheel passes the token saved at admission, even after cancel/re-arm. */
    public void timerExpired(long generation) {
        final int limit;
        final long registrationCutoff;
        synchronized (this) {
            if (closed || generation != pendingGeneration || generation == 0) return;
            pendingGeneration = 0;
            limit = size;
            registrationCutoff = registrationSequence;
        }

        final CUserSocket session = pc.getNetConnection();
        if (session == null) {
            cancel();
            return;
        }
        synchronized (session) {
            if (!currentSession() || pc.getNetConnection() != session || !session.isConnected()) {
                cancel();
                return;
            }
            final CUserInventory inventory = pc.getInventory();
            final long dueAt = nowMillis();
            if (!inventory.tryBeginEquipmentChange()) {
                retryDue(dueAt, limit, registrationCutoff);
                rearm();
                retireAfterAdmissionFailure();
                return;
            }
            try {
                processDue(inventory, session, dueAt, limit, registrationCutoff);
            } finally {
                try {
                    rearm();
                    retireAfterAdmissionFailure();
                } finally {
                    inventory.endEquipmentChange();
                }
            }
        }
    }

    private void processDue(CUserInventory inventory, CUserSocket session, long dueAt,
            int limit, long registrationCutoff) {
        for (int i = 0; i < limit && currentSession() && pc.getNetConnection() == session; i++) {
            final L1ItemInstance item;
            final long registration;
            synchronized (this) {
                if (closed || i >= size) return;
                item = items[i];
                registration = registrations[i];
                if (item == null || deadlines[i] > dueAt || registration > registrationCutoff) continue;
            }
            // The transfer/equipment gate protects the owned item. No timer
            // monitor is held during inventory operations that can reenter us.
            if (!isWorn(inventory, item)) {
                removeRegistered(i, registration);
                continue;
            }
            try {
                final int remaining = item.getRemainingTime();
                if (remaining > 1) {
                    item.setRemainingTime(remaining - 1);
                    inventory.updateItem(item, CUserInventory.COL_REMAINING_TIME);
                } else if (inventory.DeleteItemAmount(item, 1) == 1) {
                    removeRegistered(i, registration);
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Timed equipment update failed: item=" + item.getId(), failure);
            } finally {
                // A successful deletion or reentrant re-equip may already
                // have replaced this registration, even at the same index.
                synchronized (this) {
                    if (isRegistered(i, registration)) deadlines[i] = nowMillis() + TICK_MILLIS;
                }
            }
        }
    }

    private synchronized void retryDue(long dueAt, int limit, long registrationCutoff) {
        for (int i = 0; i < size && i < limit; i++) {
            if (items[i] != null && deadlines[i] <= dueAt && registrations[i] <= registrationCutoff) {
                deadlines[i] = dueAt + TICK_MILLIS;
            }
        }
    }

    private synchronized void rearm() {
        if (closed || admissionFailed) return;
        if (!currentSession()) {
            cancel();
            return;
        }
        if (size == 0) return;
        long next = Long.MAX_VALUE;
        for (int i = 0; i < size; i++) {
            if (items[i] != null) next = Math.min(next, deadlines[i]);
        }
        if (pendingGeneration != 0 && pendingDeadline <= next) return;
        if (!arm(next, nowMillis()) && pendingGeneration == 0) admissionFailed = true;
    }

    // Caller owns the registration monitor. The wheel dispatches outside its lock.
    private boolean arm(long deadline, long now) {
        final long generation = ++reservationSequence;
        if (!CIOThreadCallback.getInstance().scheduleEquipmentTick(pc, sessionStamp,
                this, generation, Math.max(1L, deadline - now))) return false;
        pendingGeneration = generation;
        pendingDeadline = deadline;
        return true;
    }

    /**
     * The normal tick already owns the equipment gate. If admission failed
     * while a transfer was busy, the existing transfer completion retries
     * retirement under that same gate once the inventory becomes available.
     */
    public void retireAfterAdmissionFailure() {
        if (!admissionFailed) return;
        synchronized (this) {
            if (!admissionFailed || retiring) return;
            if (!currentSession()) {
                cancel();
                return;
            }
        }
        final CUserInventory inventory = pc.getInventory();
        if (!inventory.tryBeginEquipmentChange()) return;
        boolean claimed = false;
        try {
            synchronized (this) {
                if (!admissionFailed || retiring) return;
                retiring = claimed = true;
            }
            retireFailedItems(inventory);
        } finally {
            try {
                inventory.endEquipmentChange();
            } finally {
                if (claimed) {
                    synchronized (this) {
                        retiring = false;
                        if (size == 0) admissionFailed = false;
                    }
                }
            }
        }
    }

    private void retireFailedItems(CUserInventory inventory) {
        int index = 0;
        while (currentSession()) {
            final L1ItemInstance item;
            final long registration;
            synchronized (this) {
                if (closed || index >= size) return;
                item = items[index];
                registration = registrations[index];
            }
            if (item != null) {
                try {
                    if (isWorn(inventory, item)) pc.UnequipItem(item);
                    if (!isWorn(inventory, item)) removeRegistered(index, registration);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Timed equipment retirement failed: item=" + item.getId(), failure);
                }
            }
            index++;
        }
        cancel();
    }

    private synchronized void removeRegistered(int slot, long registration) {
        if (isRegistered(slot, registration)) remove(slot);
    }

    private boolean isRegistered(int slot, long registration) {
        return slot < size && items[slot] != null && registrations[slot] == registration;
    }

    private void remove(int slot) {
        items[slot] = null;
        while (size != 0 && items[size - 1] == null) size--;
        if (size == 0) {
            pendingGeneration = 0;
            if (!retiring) admissionFailed = false;
        }
    }

    private boolean currentSession() {
        return !pc.isLogoutStarted() && pc.getSessionStamp() == sessionStamp;
    }

    private static boolean isWorn(CUserInventory inventory, L1ItemInstance item) {
        return item.isEquipped() && inventory.GetByServerID(item.getId()) == item;
    }

    private static long nowMillis() {
        return System.nanoTime() / 1_000_000L;
    }
}
