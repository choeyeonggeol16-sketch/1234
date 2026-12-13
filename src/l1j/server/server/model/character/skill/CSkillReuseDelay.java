// 스킬 재사용 대기 시간을 시작하고 만료 여부를 확인한다.
package l1j.server.server.model.character.skill;

import java.util.Arrays;

import l1j.server.server.templates.CSkillData;

public final class CSkillReuseDelay {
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
