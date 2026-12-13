package l1j.server.server.utils;

import l1j.server.server.model.Instance.User;

/**
 * 아이템 보유 특수 저항/관통 옵션 컨테이너.
 */
public final class SpecialStats {

    // Keep the legacy wire slot zero in both groups, even though eKind starts at one.
    private static final int GROUP_SIZE = 6;
    private static final eKind[] KINDS = eKind.values();

    // Only templates with a positive option need storage. Load-time writes publish
    // a complete snapshot so readers can share it without locking or copying.
    private volatile int[] options;

    public void putResist(int wireValue, int v) {
        if (v > 0) put(0, wireValue, v);
    }

    public void putPierce(int wireValue, int v) {
        if (v > 0) put(GROUP_SIZE, wireValue, v);
    }

    private synchronized void put(int group, int wireValue, int value) {
        if (wireValue < 0 || wireValue >= GROUP_SIZE) {
            throw new ArrayIndexOutOfBoundsException(
                    "Index " + wireValue + " out of bounds for length " + GROUP_SIZE);
        }
        final int[] current = options;
        final int[] updated = current == null ? new int[2 * GROUP_SIZE] : current.clone();
        updated[group + wireValue] = value;
        options = updated;
    }

    public int getResist(eKind kind) {
        final int index = kind.value();
        final int[] values = options;
        return values == null ? 0 : values[index];
    }

    public int getPierce(eKind kind) {
        final int index = kind.value();
        final int[] values = options;
        return values == null ? 0 : values[GROUP_SIZE + index];
    }

    public boolean isEmpty() {
        return options == null;
    }

    /** 장착(+1)/해제(-1) — 캐릭터 Resistance에 그대로 흘려보냄 */
    public void equipTo(User pc, int sign) {
        final int[] values = options;
        if (values == null) return;
        for (eKind k : KINDS) {
            int v = values[k.value()];
            if (v != 0) pc.AddSpecialResistance(k, v * sign);
        }
        for (eKind k : KINDS) {
            int v = values[GROUP_SIZE + k.value()];
            if (v != 0) pc.AddSpecialPierce(k, v * sign);
        }
    }

    /** 툴팁용 — 보유 저항 나열 */
    public void appendResistText(StringBuilder sb) {
        final int[] values = options;
        if (values == null) return;
        boolean first = true;
        for (eKind k : KINDS) {
            int v = values[k.value()];
            if (v == 0) continue;
            if (!first) sb.append(", ");
            sb.append(label(k)).append("+").append(v);
            first = false;
        }
    }

    public static String label(eKind k) {
        switch (k) {
        case ABILITY: return "기술";
        case SPIRIT: return "정령";
        case DRAGON_SPELL: return "용언";
        case FEAR: return "공포";
        case ALL: return "전체";
        }
        return "?";
    }
}
