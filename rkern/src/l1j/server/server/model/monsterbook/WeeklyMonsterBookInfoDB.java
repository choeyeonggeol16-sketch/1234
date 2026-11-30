package l1j.server.server.model.monsterbook;


import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookInfo;

public class WeeklyMonsterBookInfoDB {
	private static WeeklyMonsterBookInfoDB _instance;
	public static WeeklyMonsterBookInfoDB getInstance(){
		if(_instance == null)
			_instance = new WeeklyMonsterBookInfoDB();
		return _instance;
	}
	
	public static void reload(){
		WeeklyMonsterBookInfoDB old = _instance;
		_instance = new WeeklyMonsterBookInfoDB();
		if(old != null){
			old.dispose();
			old = null;
		}
	}
	
	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}
	
	private WeeklyMonsterBookInfo[] _wq_informations;
	private WeeklyMonsterBookInfoDB(){
		_wq_informations = loadWqInformations();
	}
	
	private WeeklyMonsterBookInfo[] loadWqInformations(){
		WeeklyMonsterBookInfo[] wq_informations = new WeeklyMonsterBookInfo[128];
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_wq_information order by start_level desc");
				var rs = statement.executeQuery()) {
			int latest_level = 127;
			while(rs.next()){
				WeeklyMonsterBookInfo wqInfo = WeeklyMonsterBookInfo.newInstance(rs);
				int start_level = wqInfo.get_start_level();
				for(int i=latest_level; i>= start_level; --i)
					wq_informations[i] = wqInfo;
				latest_level = start_level - 1;
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookInfoDB.class, "loadWqInformations", failure);
		}
		return wq_informations;
	}
	
	public WeeklyMonsterBookInfo get(int level){
		return _wq_informations[level];
	}
	
	public void dispose(){
		if(_wq_informations != null){
			int len = _wq_informations.length;
			for(int i = len - 1; i>=0; --i)
				_wq_informations[i] = null;
			_wq_informations = null;
		}
	}
}
