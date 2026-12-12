package l1j.server.server.model.character.skill;

import java.util.Arrays;
import l1j.server.server.templates.CSkillData;

/**
 * One PC session's normal spell deadlines. The animation gate remains global.
 * Entries use pairs of primitive values (skill ID, monotonic deadline). Nothing
 * is scheduled per cast, and expired storage is reused by the next spell.
 */
public final class CSkillReuseDelay {
    private long[] entries;

    public synchronized boolean isActive(int skillId) {
        if (entries == null || skillId <= 0) return false;
        for (int i = 0; i < entries.length; i += 2) {
            if (entries[i] == skillId) return entries[i + 1] - System.nanoTime() > 0;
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
            for (int i = 0; i < entries.length; i += 2) {
                if (entries[i] == id) {
                    if (entries[i + 1] - now > 0) return false;
                    slot = i;
                    break;
                }
                if (slot < 0 && (entries[i] == 0 || entries[i + 1] - now <= 0)) slot = i;
            }
        }
        if (millis <= 0) return true;
        if (entries == null) {
            entries = new long[4];
            slot = 0;
        } else if (slot < 0) {
            slot = entries.length;
            entries = Arrays.copyOf(entries, slot * 2);
        }
        entries[slot] = id;
        entries[slot + 1] = now + millis * 1_000_000L;
        return true;
    }

    public synchronized void clear() {
        entries = null;
    }
}
