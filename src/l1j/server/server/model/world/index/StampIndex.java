// 던전 시간 초기화와 마을 정산의 처리 시점을 기록할 항목을 구분한다.
package l1j.server.server.model.world.index;

import java.sql.Connection;
import java.sql.SQLException;

public enum StampIndex {
	SIDX_DUNGEON_TIME_TRUNCATE(1),
	SIDX_TOWN_DAILY_CLOSE(2),
	SIDX_TOWN_MONTHLY_SETTLEMENT(3);

	private int _val;
	StampIndex(int val){
		_val = val;
	}

	public int to_int(){
		return _val;
	}

	public void ensureRow(Connection connection) throws SQLException {
		try (var insert = connection.prepareStatement(
				"INSERT INTO index_stamp (idx) VALUES (?) ON DUPLICATE KEY UPDATE idx=idx")) {
			insert.setInt(1, _val);
			insert.executeUpdate();
		}
	}

	public boolean equals(StampIndex stamp){
		return to_int() == stamp.to_int();
	}

	public static StampIndex from_int(int i){
		StampIndex[] indices = StampIndex.values();
		for(StampIndex stamp : indices){
			if(stamp.to_int() == i)
				return stamp;
		}
		return null;
	}
}
