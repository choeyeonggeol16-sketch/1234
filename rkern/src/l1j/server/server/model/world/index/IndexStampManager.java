package l1j.server.server.model.world.index;

import java.sql.Timestamp;
import java.util.Calendar;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.gametime.CGameTime;

public class IndexStampManager {
	public static void update(StampIndex index){
		update(index, CGameTime.getRealTimeCalendar());
	}
	
	public static void update(StampIndex index, Calendar cal){
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("insert into tb_index_stamp set idx=?, stamp=? on duplicate key update stamp=?")) {
			Timestamp ts = new Timestamp(cal.getTimeInMillis());
			pstm.setInt(1, index.to_int());
			pstm.setTimestamp(2, ts);
			pstm.setTimestamp(3, ts);
			pstm.executeUpdate();
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(IndexStampManager.class, "update", failure);
		}
	}
	
	public static Calendar select(StampIndex index){
		Calendar cal = CGameTime.getRealTimeCalendar();
		long millis = cal.getTimeInMillis();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("select * from tb_index_stamp where idx=?")) {
			pstm.setInt(1, index.to_int());
			try (var rs = pstm.executeQuery()) {
				if(rs.next()){
					cal.setTimeInMillis(rs.getTimestamp("stamp").getTime());
				}
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(IndexStampManager.class, "select", failure);
		}
		return millis == cal.getTimeInMillis() ? null : cal;
	}
}
