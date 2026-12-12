package l1j.server.server.model.item.pride;

import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathDB;
import l1j.server.server.model.character.combat.statistics.CUserKillDeathInfo;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.shared.ObjectWrapper;
import l1j.server.server.shared.PropertyReader;
import l1j.server.server.storage.CacheD;

public class PrideLoadManager {
	private static volatile PrideLoadManager _instance;
	public static PrideLoadManager getInstance(){
		if(_instance == null)
			_instance = new PrideLoadManager();
		return _instance;
	}
	
	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}
	
	public static void reload(){
		PrideLoadManager old = _instance;
		_instance = new PrideLoadManager();
		if(old != null){
			old.dispose();
			old = null;
		}
	}
	
	private volatile ConcurrentHashMap<Integer, PrideInfo> m_prides;
	private PrideLoadManager(){
		load_config();
		m_prides = load();
	}
	
	private ConcurrentHashMap<Integer, PrideInfo> load(){
		final ObjectWrapper<ConcurrentHashMap<Integer, PrideInfo>> wrapper = new ObjectWrapper<ConcurrentHashMap<Integer, PrideInfo>>();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from pride_items");
				var rs = statement.executeQuery()) {
			ConcurrentHashMap<Integer, PrideInfo> prides = new ConcurrentHashMap<Integer, PrideInfo>();
			while(rs.next()){
				PrideInfo pInfo = PrideInfo.newInstance(rs);
				prides.put(pInfo.get_object_id(), pInfo);
			}
			wrapper.value = prides;
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(PrideLoadManager.class, "load", failure);
		}
		return wrapper.value;
	}
	
	public void put_pride(final PrideInfo pInfo){
		m_prides.put(pInfo.get_object_id(), pInfo);
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("insert into pride_items set object_id=?, target_object_id=?, target_name=?")) {
			int idx = 0;
			pstm.setInt(++idx, pInfo.get_object_id());
			pstm.setInt(++idx, pInfo.get_target_object_id());
			pstm.setString(++idx, pInfo.get_target_name());
			pstm.executeUpdate();
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(PrideLoadManager.class, "put_pride", failure);
		}
	}
	public void remove_pride(final PrideInfo pInfo){
		m_prides.remove(pInfo.get_object_id());
		deleteRecord(pInfo);
	}

	/** Only a permanently destroyed drop retires its record. A transfer or logout retains it. */
	public static void retireDestroyedDrop(L1ItemInstance item) {
		if (!USE_PRIDE_SYSTEM || item.getItemId() != PRIDE_ITEM_ID) return;
		final PrideLoadManager current = _instance;
		final var entries = current == null ? null : current.m_prides;
		if (entries == null) return;
		final PrideInfo record = entries.remove(item.getId());
		if (record == null) return;
		try {
			// Do not hold a ground tile monitor across JDBC or capture the item and its owner.
			CacheD.getInstance().submitDbJob(() -> deleteRecord(record));
		} catch (RuntimeException failure) {
			DatabaseFactory.logOperationFailure(PrideLoadManager.class, "retireDestroyedDrop", failure);
		}
	}

	private static void deleteRecord(PrideInfo pInfo) {
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("delete from pride_items where object_id=?")) {
			int idx = 0;
			pstm.setInt(++idx, pInfo.get_object_id());
			pstm.executeUpdate();
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(PrideLoadManager.class, "remove_pride", failure);
		}
	}
	
	
	public static boolean USE_PRIDE_SYSTEM;
	public static int PRIDE_ITEM_ID;
	public static int NEED_ADENA_COUNT;
	private void load_config(){
		PropertyReader reader = null;
		try{
			reader = new PropertyReader("./config/pride_system.properties");
			USE_PRIDE_SYSTEM = reader.readBoolean("UseSystem", "false");
			PRIDE_ITEM_ID = reader.readInt("PrideItemId", "4100205");
			NEED_ADENA_COUNT = reader.readInt("NeedAdenaCount", "1000000");
		}catch(Exception e){
			e.printStackTrace();
		}finally{
			if(reader != null){
				reader.dispose();
				reader = null;
			}
		}
	}
	
	public PrideInfo get_pride(int object_id){
		return m_prides.get(object_id);
	}
	
	public void dispose(){
		if(m_prides != null){
			m_prides.clear();
			m_prides = null;
		}
	}
	
	public void on_kill(L1PcInstance target){
		if(!USE_PRIDE_SYSTEM)
			return;
		
		L1ItemInstance adena_item = target.getInventory().GetFirstItemByClassID(L1ItemId.ADENA);
		if(adena_item == null || adena_item.getCount() <= NEED_ADENA_COUNT)
			return;
		
		final var location = target.CopyPosition();
		if (location.getMap() == null || !location.getMap().isInMap(location.getX(), location.getY())) return;
		final CWorld world = CWorld.getInstance();
		L1ItemInstance item = CObjectDB.LoadItem().createItem(PRIDE_ITEM_ID);
		if (item == null) return;
		CInventory inv = null;
		boolean adopted = false;
		try {
			put_pride(PrideInfo.newInstance(item.getId(), target.getId(), target.getName()));
			// Resolve only after the DB write. A map can close or a tile can retire in the meantime.
			inv = world.getInventory(location);
			if (inv == null) return;
			synchronized (inv) {
				if (world.findGroundInventory(location.getX(), location.getY(), (short) location.getMapId()) != inv) return;
				adopted = inv.storeTradeItem(item) == item;
			}
		} finally {
			if (!adopted && (inv == null || inv.GetByServerID(item.getId()) != item)) {
				world.removeObject(item);
				retireDestroyedDrop(item);
			}
		}
	}
	
	public boolean use_item(L1PcInstance pc, L1ItemInstance item){
		if(!USE_PRIDE_SYSTEM)
			return false;
		
		PrideInfo pInfo = get_pride(item.getId());
		if(pInfo == null)
			return false;
		
		if(pInfo.get_target_object_id() != pc.getId()){
			pc.sendPackets(String.format("해당 아이템은 %s님만 사용할 수 있습니다.", pInfo.get_target_name()));
			return true;
		}
		CUserKillDeathInfo record = pc.getKillDeathInfo();
		if (record == null || record.getDeathCount() <= 0) {
			pc.sendPackets("복구할 데스 수가 없습니다.");
			return true;
		}
		CUserKillDeathDB db = CUserKillDeathDB.getInstance();
		if (!db.beginDeathRestore(record)) {
			pc.sendPackets("킬/데스 기록 처리 중입니다. 잠시 후 다시 시도해 주세요.");
			return true;
		}
		boolean restored = false;
		int deaths;
		try {
			if (pc.getInventory().DeleteItemAmount(item, 1) != 1) return true;
			remove_pride(pInfo);
			restored = true;
		} finally {
			deaths = db.finishDeathRestore(record, restored);
		}
		pc.sendPackets(String.format("데스가 1감소 했습니다.(현재 데스 : %d)", deaths));
		return true;
	}
}
