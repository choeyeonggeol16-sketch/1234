package l1j.server.server.model;

import java.util.BitSet;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.templates.CNPCClassConst;


public class CWarSpawn {

	private static CWarSpawn _instance;

	public CWarSpawn() {
	}

	public static CWarSpawn getInstance() {
		if (_instance == null) {
			_instance = new CWarSpawn();
		}
		return _instance;
	}

	public void SpawnTower(int castleId) {
		int npcId = 81111;
		if (castleId == CCastleLocation.ADEN_CASTLE_ID) {
			npcId = 81189;
		}
		CNPCClassConst npcTemplate = CObjectDB.GetNPC(npcId);

		int[] loc = new int[3];
		loc = CCastleLocation.getTowerLoc(castleId);
		SpawnWarObject(npcTemplate, loc[0], loc[1], (short) (loc[2]));
		if (castleId == CCastleLocation.ADEN_CASTLE_ID) {
			spawnSubTower();
		}
	}

	private void spawnSubTower() {
		CNPCClassConst npcTemplate;
		int[] loc = new int[3];
		for (int i = 1; i <= 4; i++) {
			npcTemplate = CObjectDB.GetNPC(81189 + i);
			loc = CCastleLocation.getSubTowerLoc(i);
			SpawnWarObject(npcTemplate, loc[0], loc[1], (short) (loc[2]));
		}
	}

	public void SpawnCrown(int castleId) {
		CNPCClassConst npcTemplate = CObjectDB.GetNPC(81125);
		int[] loc = new int[3];
		loc = CCastleLocation.getTowerLoc(castleId);
		SpawnWarObject(npcTemplate, loc[0], loc[1], (short) (loc[2]));
	}

	public void SpawnFlag(int castleId) {
		spawnFlags(castleId, new BitSet());
	}

	/** Each edge slot is distinct, including the two orientations at a corner.
	 * Retain successful slots across retries of the same battlefield only. */
	public boolean spawnFlags(int castleId, BitSet installed) {
		int slot = 0;
		CNPCClassConst npcTemplate = CObjectDB.GetNPC(81122);
		if (npcTemplate == null) return false;
		int[] loc = CCastleLocation.getWarArea(castleId);
		int x = 0;
		int y = 0;
		int locx1 = loc[0];
		int locx2 = loc[1];
		int locy1 = loc[2];
		int locy2 = loc[3];
		short mapid = (short) loc[4];

		int gfxId = -1;
		if (castleId == 1)
			gfxId = 10457;
		else if (castleId == 2)
			gfxId = 10453;
		else if (castleId == 3)
			gfxId = 10461;
		else if (castleId == 4)
			gfxId = 10477;
		else if (castleId == 5)
			gfxId = 10469;
		else if (castleId == 6)
			gfxId = 10473;
		else if (castleId == 7)
			gfxId = 10449;
		else if (castleId == 8) 
			gfxId = 10457;		      

		for (x = locx1, y = locy1; x <= locx2; x += 8) {
			if (!installed.get(slot) && SpawnWarObject(npcTemplate, x, y, mapid, gfxId) != null)
				installed.set(slot);
			slot++;
		}
		for (x = locx2, y = locy1; y <= locy2; y += 8) {
			if (!installed.get(slot) && SpawnWarObject(npcTemplate, x, y, mapid, gfxId + 2) != null)
				installed.set(slot);
			slot++;
		}
		for (x = locx2, y = locy2; x >= locx1; x -= 8) {
			if (!installed.get(slot) && SpawnWarObject(npcTemplate, x, y, mapid, gfxId) != null)
				installed.set(slot);
			slot++;
		}
		for (x = locx1, y = locy2; y >= locy1; y -= 8) {
			if (!installed.get(slot) && SpawnWarObject(npcTemplate, x, y, mapid, gfxId + 2) != null)
				installed.set(slot);
			slot++;
		}
		return installed.nextClearBit(0) >= slot;
	}

	private CNPC SpawnWarObject(CNPCClassConst npcTemplate, int locx, int locy, short mapid) {
		return SpawnWarObject(npcTemplate, locx, locy, mapid, -1);
	}
	private CNPC SpawnWarObject(CNPCClassConst npcTemplate, int locx, int locy, short mapid, int gfxId) {
		try {
			if (npcTemplate != null) {
				CNPC npc = CObjectDB.CreateNPC(npcTemplate);
				npc.setId(IdFactory.getInstance().nextId());
				npc.setX(locx);
				npc.setY(locy);
				npc.setHomeX(locx);
				npc.setHomeY(locy);
				npc.setHeading(0);
				npc.setMap(mapid);
				if (gfxId != -1) {
					npc.setCurrentSprite(gfxId);
				}
				CWorld.getInstance().storeAndEnterWorld(npc);
				
				return npc;
			}
		} catch (Exception exception) {
		}
		return null;
	}

}
