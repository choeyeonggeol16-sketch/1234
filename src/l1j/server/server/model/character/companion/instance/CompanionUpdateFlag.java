// 저장할 펫 정보의 변경 항목을 비트 값으로 구분한다.
package l1j.server.server.model.character.companion.instance;

public class CompanionUpdateFlag {
	public static final int UPDATE_NONE = 0;
	public static final int UPDATE_NAME = 1;
	public static final int UPDATE_CLASS_ID = 2;
	public static final int UPDATE_EXP = 4;
	public static final int UPDATE_HP = 8;
	public static final int UPDATE_STATS = 16;
	public static final int UPDATE_FRIEND_SHIP = 32;
	public static final int UPDATE_AC = 64;
	public static final int UPDATE_MR = 128;
	public static final int UPDATE_DELAY_REDUCE = 256;
	public static final int UPDATE_PVP_DAMAGE = 512;
	public static final int UPDATE_COMBO_TIME = 1024;
	public static final int UPDATE_ALL =
			UPDATE_NAME |
			UPDATE_CLASS_ID |
			UPDATE_EXP |
			UPDATE_HP |
			UPDATE_STATS |
			UPDATE_FRIEND_SHIP |
			UPDATE_AC |
			UPDATE_MR |
			UPDATE_DELAY_REDUCE |
			UPDATE_PVP_DAMAGE;

}
