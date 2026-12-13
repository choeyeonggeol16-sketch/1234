package l1j.server.server.model.character.skill;

import java.util.Arrays;
import l1j.server.server.templates.CSkillData;

/**
 * One PC session's normal spell deadlines. The animation gate remains global.
 * Entries use pairs of primitive values (skill ID, monotonic deadline). Nothing
 * is scheduled per cast, and expired storage is reused by the next spell.
 */
public final class CSkillReuseDelay {
    // Fixed-width records [skill ID, deadline high, deadline low]. Preserve
    // nanoTime's full 64 bits, including signed wraparound, under the same lock.
    private static final int WORDS = 3;
    private int[] entries;

    private long deadline(int offset) {
        return ((long) entries[offset + 1] << 32) | Integer.toUnsignedLong(entries[offset + 2]);
    }

    public synchronized boolean isActive(int skillId) {
        if (entries == null || skillId <= 0) return false;
        for (int i = 0; i < entries.length; i += WORDS) {
            if (entries[i] == skillId) return deadline(i) - System.nanoTime() > 0;
        }
        return false;
    }

    // Check and reserve together after validation. A resisted spell still
    // used the caster's turn. Do not extend a deadline on a rejected retry.
    public synchronized boolean tryStart(CSkillData skill) {
        final int id = skill.getSkillId();
        final int millis = skill.getReuseDelay();
        if (id <= 0) return false;
        final long now = System.nanoTime();
        int slot = -1;
        if (entries != null) {
            for (int i = 0; i < entries.length; i += WORDS) {
                if (entries[i] == id) {
                    if (deadline(i) - now > 0) return false;
                    slot = i;
                    break;
                }
                if (slot < 0 && (entries[i] == 0 || deadline(i) - now <= 0)) slot = i;
            }
        }
        if (millis <= 0) return true;
        if (entries == null) {
            entries = new int[2 * WORDS];
            slot = 0;
        } else if (slot < 0) {
            slot = entries.length;
            entries = Arrays.copyOf(entries, slot * 2);
        }
        entries[slot] = id;
        final long end = now + millis * 1_000_000L;
        entries[slot + 1] = (int) (end >>> 32);
        entries[slot + 2] = (int) end;
        return true;
    }

    public synchronized void clear() {
        entries = null;
    }
}
