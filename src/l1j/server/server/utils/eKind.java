// 특수 저항과 관통에 쓰이는 능력 종류를 정의한다.
package l1j.server.server.utils;

public enum eKind {
    ABILITY(1),
    SPIRIT(2),
    DRAGON_SPELL(3),
    FEAR(4),
    ALL(5);

    private final int _value;
    eKind(int v) { _value = v; }
    public int value() { return _value; }
}
