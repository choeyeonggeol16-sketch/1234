package l1j.server.server.model.monsterbook;


import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.WeeklyMonsterBookInfo;

public class WeeklyMonsterBookInfoDB {
	private static volatile WeeklyMonsterBookInfoDB _instance;
	public static synchronized WeeklyMonsterBookInfoDB getInstance(){
		if(_instance == null)
			_instance = new WeeklyMonsterBookInfoDB();
		return _instance;
	}
	
    public static synchronized void reload(){
        _instance = new WeeklyMonsterBookInfoDB();
    }

    public static synchronized void release(){
        // A reader may still own the old generation. Do not clear its data.
        _instance = null;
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
            throw new IllegalStateException("Monster book definition load failed; previous generation retained", failure);
		}
		return wq_informations;
	}
	
	public WeeklyMonsterBookInfo get(int level){
		return level >= 0 && level < _wq_informations.length ? _wq_informations[level] : null;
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
