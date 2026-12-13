// 투견 경기 이벤트 종류를 번호와 문자열로 변환한다.
package l1j.server.server.model.character.combat.arena.dogfight.game.trigger;

public enum DogFightTiggerType {
	_3SECONDS_BEFORE_THE_START(0, "3SECONDS_BEFORE_THE_START"),
	ON_GAME_START(1, "ON_GAME_START"),
	ON_GAME_WIN(2, "ON_GAME_WIN"),
	ON_GAME_LOSE(3, "ON_GAME_LOSE");

	private int m_val;
	private String m_name;
	DogFightTiggerType(int val, String name){
		m_val = val;
		m_name = name;
	}

	public int to_int(){
		return m_val;
	}
	public String to_string(){
		return m_name;
	}
	public static final int TRIGGER_INT_3SECONDS_BEFORE_THE_START = 0;
	public static final int TRIGGER_INT_ON_GAME_START = 1;
	public static final int TRIGGER_INT_ON_GAME_WIN = 2;
	public static final int TRIGGER_INT_ON_GAME_LOSE = 3;

	public static DogFightTiggerType from_string(String name){
		for(DogFightTiggerType t : values()){
			if(t.to_string().equalsIgnoreCase(name))
				return t;
		}
		throw new IllegalArgumentException(String.format("invalid DogFightTiggerType::from_string... %s", name));
	}
	public static DogFightTiggerType from_int(int val){
		for(DogFightTiggerType t : values()){
			if(t.to_int() == val)
				return t;
		}
		throw new IllegalArgumentException(String.format("invalid DogFightTiggerType::from_int... %d", val));
	}
}
