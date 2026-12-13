package l1j.server.server.model.npc.ai;

import org.jctools.queues.MpmcArrayQueue;
import l1j.server.server.model.CCreature;

/** Compact NPC input event. One lease is the payload AND the inbox link. */
public final class CNPCEvent {
    // The free pool is bounded; the backlog must remain lossless.
    private static final MpmcArrayQueue<CNPCEvent> POOL = new MpmcArrayQueue<>(4096);
    public static final CNPCEvent CLOSED = new CNPCEvent();

    // Script event IDs for the shared actions, negative IDs for local inputs.
    public static final byte ATTACKED = 0x01;
    public static final byte SEE_CREATURE = 0x05;
    public static final byte CLAN_ATTACKED = 0x16;
    public static final byte HATE = -1;
    public static final byte INVISIBILITY = -2;
    public static final byte GROUP_LINK = -3;
    public static final byte AIR_FOOD = -4;
    public static final byte AIR_LAND = -5;
    public static final byte HIDE = -6;
    public static final byte CLOAK_FOCUS = -7;
    public static final byte PET_COMMAND = -8;

    private byte m_nEventId;
    public CCreature cha;
    // Ordinary signed hate or command argument. Attack events retain their
    // old tagged value for legacy readers only. Dispatch never decodes it.
    public int value;
    // The 24-bit damage limit leaves one byte for the event kind in the
    // existing object alignment gap. Signed hate still has all 32 bits.
    private short damageLow;
    private byte damageHigh;
    public int epoch;
    public CNPCEvent next;

    private CNPCEvent() {}

    public byte GetEventID() { return m_nEventId; }

    void SetDamage(int amount) {
        damageLow = (short) amount;
        damageHigh = (byte) (amount >>> 16);
    }

    public int GetDamage() {
        return (Byte.toUnsignedInt(damageHigh) << 16) | Short.toUnsignedInt(damageLow);
    }

    static CNPCEvent Create(byte eventId, CCreature cha, int value, int epoch) {
        CNPCEvent event = POOL.poll();
        if (event == null) event = new CNPCEvent();
        event.m_nEventId = eventId;
        event.cha = cha;
        event.value = value;
        event.epoch = epoch;
        return event;
    }

    /** An atomic detach owns the entire chain. Reverse once for FIFO order. */
    public static CNPCEvent Reverse(CNPCEvent head) {
        CNPCEvent ordered = null;
        while (head != null && head != CLOSED) {
            final CNPCEvent next = head.next;
            head.next = ordered;
            ordered = head;
            head = next;
        }
        return ordered;
    }

    public static void Release(CNPCEvent event) {
        if (event == null || event == CLOSED) return;
        event.m_nEventId = 0;
        event.SetDamage(0);
        event.cha = null;
        event.value = 0;
        event.epoch = 0;
        event.next = null;
        POOL.offer(event);
    }

    public static void ReleaseChain(CNPCEvent head) {
        while (head != null && head != CLOSED) {
            final CNPCEvent next = head.next;
            Release(head);
            head = next;
        }
    }
}
