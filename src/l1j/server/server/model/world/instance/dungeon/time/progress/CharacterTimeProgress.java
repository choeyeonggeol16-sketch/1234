// 캐릭터별로 따로 적용되는 던전 잔여 시간을 기록한다.
package l1j.server.server.model.world.instance.dungeon.time.progress;

import java.sql.ResultSet;
import java.sql.SQLException;

public class CharacterTimeProgress extends DungeonTimeProgress<Integer>{
	public static CharacterTimeProgress newInstance(){
		return new CharacterTimeProgress();
	}

	public static CharacterTimeProgress newInstance(ResultSet rs) throws SQLException{
		return (CharacterTimeProgress) newInstance()
				.set_owner_info(rs.getInt("owner_info"))
				.set_timer_id(rs.getInt("timer_id"))
				.set_remain_seconds(rs.getInt("remain_seconds"));
	}

	protected CharacterTimeProgress(){}
}
