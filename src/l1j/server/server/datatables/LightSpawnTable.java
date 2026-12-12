package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1FieldObjectInstance;
import l1j.server.server.templates.L1Npc;

public class LightSpawnTable {
	private static final Logger _log = Logger.getLogger(LightSpawnTable.class.getName());

	private static volatile LightSpawnTable _instance;

	public static LightSpawnTable getInstance() {
		if (_instance == null) {
			synchronized (LightSpawnTable.class) {
				if (_instance == null) {
					_instance = new LightSpawnTable();
				}
			}
		}
		return _instance;
	}

	private LightSpawnTable() {
		fillLightSpawnTable();
	}

	private void fillLightSpawnTable() {
		try (var rs = CDefinitionScript.open("spawnlist_light")) {
			
			while (rs.next()) {
				int npcId = rs.getInt(2);
				L1Npc l1npc = CObjectDB.GetNPC(npcId);
				if (l1npc != null) {
					try {
						L1FieldObjectInstance field = (L1FieldObjectInstance) CObjectDB.DirectNPCConstructor(l1npc).get();
						field.setId(IdFactory.getInstance().nextId());
						field.setX(rs.getInt("locx"));
						field.setY(rs.getInt("locy"));
						field.setMap((short) rs.getInt("mapid"));
						field.setHomeX(field.getX());
						field.setHomeY(field.getY());
						field.setHeading(0);
						field.setLightSize(l1npc.getLightSize());

						CWorld.getInstance().storeAndEnterWorld(field);
					} catch (Exception e) {
						_log.log(Level.SEVERE, "Light instantiation error for npcId: " + npcId, e);
					}
				}
			}
		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load spawnlist_light definition", e);
		}
	}
}