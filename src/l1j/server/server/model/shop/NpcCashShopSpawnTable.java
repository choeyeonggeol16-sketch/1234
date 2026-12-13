// 캐시 상점 배치 정보를 불러와 지정된 위치에 상인을 배치한다.
package l1j.server.server.model.shop;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CShopEntry;

public class NpcCashShopSpawnTable {
	private static final Logger _log = Logger.getLogger(NpcCashShopSpawnTable.class.getName());

	private static volatile NpcCashShopSpawnTable _instance;

	private final ArrayList<CShopEntry> npcShoplist = new ArrayList<>();

	public static NpcCashShopSpawnTable getInstance() {
		if (_instance == null) {
			synchronized (NpcCashShopSpawnTable.class) {
				if (_instance == null) {
					_instance = new NpcCashShopSpawnTable();
				}
			}
		}
		return _instance;
	}

	public static void reload() {
		NpcCashShopSpawnTable oldInstance = _instance;
		_instance = new NpcCashShopSpawnTable();
		if (oldInstance != null) {
			synchronized (oldInstance.npcShoplist) {
				oldInstance.npcShoplist.clear();
			}
		}
	}

	private NpcCashShopSpawnTable() {
		load();
	}

	public void load() {
		try (var rs = CDefinitionScript.open("spawnlist_npc_cash_shop")) {

			while (rs.next()) {
				CShopEntry shop = CShopEntry.readRow(rs);

				npcShoplist.add(shop);
			}
		} catch (SQLException e) {
			_log.log(Level.SEVERE, "spawnlist_npc_cash_shop load error", e);
		}
	}

	public ArrayList<CShopEntry> getList() {
		return npcShoplist;
	}

	public void Start() {
		try {
			ArrayList<CShopEntry> list = getList();
			for (int i = 0; i < list.size(); i++) {
				CShopEntry shop = list.get(i);

				CNPC npc = CObjectDB.CreateNPC(shop.getNpcId());
				if (npc == null) {
					_log.warning("캐시 샵 NPC 템플릿을 찾을 수 없음 [ID: " + shop.getNpcId() + ", 이름: " + shop.getName() + "]");
					continue;
				}

				npc.setId(IdFactory.getInstance().nextId());
				npc.setMap(shop.getMapId());

				npc.setLocation(shop.getX(), shop.getY(), shop.getMapId());
				npc.forwardPosition(5);

				npc.setHomeX(npc.getX());
				npc.setHomeY(npc.getY());
				npc.setHeading(shop.getHeading());

				npc.setName(shop.getName());
				npc.setTitle(shop.getTitle());

				CWorld.getInstance().storeAndEnterWorld(npc);

				npc.refreshLight();
			}
		} catch (Exception e) {
			_log.log(Level.SEVERE, "NpcCashShopSpawnTable Start error", e);
		}
	}
}
