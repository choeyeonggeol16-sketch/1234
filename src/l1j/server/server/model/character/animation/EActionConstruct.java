// 애니메이션 동작 유형을 구분하는 비트 값을 정의한다.
package l1j.server.server.model.character.animation;

public class EActionConstruct {
	public static final int ACTION_TYPE_BREATH = 1;
	public static final int ACTION_TYPE_WALK = 2;
	public static final int ACTION_TYPE_ATTACK = 4;
	public static final int ACTION_TYPE_DAMAGE = 8;
	public static final int ACTION_TYPE_ETC = 16;
	public static final int ACTION_TYPE_ATTACK_ALT = 32;
}
