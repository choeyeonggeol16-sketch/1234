// 월드 객체의 종류를 구분하는 비트 값을 정의한다.
package l1j.server.server.shared;

public class CObjectType {
    public static final int OBJECT = 1;
    public static final int CHARACTER = 2;
    public static final int PC = 4;
    public static final int NPC = 8;
    public static final int DOLL = 16;
    public static final int SUMMON = 32;
    public static final int LIFT = 64;
    public static final int TREASURE_CHEST = 128;
    public static final int INVENTORY = 256;
    public static final int ITEMINSTANCE = 512;
    public static final int MONSTER = 1024;
    public static final int CLANJOIN = 2048;
}
