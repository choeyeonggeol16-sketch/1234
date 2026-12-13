// 소환 지팡이 사용 내역을 저장하고 NPC를 출현시킨다.
package l1j.server.server.model.item.function;

import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.CSpawnUtil;

public final class NpcWandAndSpawnItems {
    private NpcWandAndSpawnItems() {}
	public static void useNpcSpownWand(User pc, int targetId, CItem item) {
        if (pc == null || item == null || pc.getInventory().GetByServerID(item.getId()) != item
                || item.getChargeCount() <= 0) return;
        final CNPCClassConst template = CObjectDB.GetNPC(targetId);
        if (template == null) return;
        final Supplier<CNPC> constructor;
        try {
            constructor = CObjectDB.DirectNPCConstructor(template);
        } catch (RuntimeException invalidTemplate) {
            Logger.getLogger(NpcWandAndSpawnItems.class.getName())
                    .log(Level.WARNING, "NPC wand template is not instantiable", invalidTemplate);
            return;
        }
        try {
            if (item.getRecordingColumns() != 0)
                pc.getInventory().saveItem(item, CUserInventory.COL_SAVE_ALL);
        } catch (RuntimeException saveFailure) {
            Logger.getLogger(NpcWandAndSpawnItems.class.getName())
                    .log(Level.WARNING, "NPC wand prior state flush failed", saveFailure);
            return;
        }
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc, CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (pc.getInventory().GetByServerID(item.getId()) != item) return;
            final int chargeCount = item.getChargeCount();
            if (chargeCount <= 0) return;
            if (chargeCount == 1) {
                if (!tx.debit(item, item.getCount())) return;
            } else {
                tx.changeChargeCount(item, chargeCount - 1);
            }
            tx.onFailure(() -> SC_SystemMessage.send(pc, "소환 지팡이 저장에 실패했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                try {
                    CNPC npc = constructor.get();
                    npc.setId(IdFactory.getInstance().nextId());
                    npc.setMap(pc.getMapId());
                    npc.setX(pc.getX());
                    npc.setY(pc.getY());
                    npc.setHomeX(pc.getX());
                    npc.setHomeY(pc.getY());
                    npc.setHeading(2);
                    CWorld.getInstance().storeAndEnterWorld(npc);
                    npc.startTimedDelete(60000);
                } catch (Exception spawnFailure) {
                    throw new IllegalStateException("NPC wand spawn failed after committed charge", spawnFailure);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
                try {
                    SC_AttackStatus.sendAndBroadcast(pc, 0, ActionCodes.ACTION_Wand, false);
                } catch (RuntimeException packetFailure) {
                    Logger.getLogger(NpcWandAndSpawnItems.class.getName())
                            .log(Level.WARNING,
                                    "NPC wand visual packet failed after spawn", packetFailure);
                }
            });
        } catch (RuntimeException failure) {
            Logger.getLogger(NpcWandAndSpawnItems.class.getName())
                    .log(Level.WARNING, "NPC wand transaction admission failed", failure);
            try { SC_SystemMessage.send(pc, "소환 지팡이를 처리하지 못했습니다."); }
            catch (RuntimeException notificationFailure) {
                Logger.getLogger(NpcWandAndSpawnItems.class.getName())
                        .log(Level.WARNING, "NPC wand failure notification failed", notificationFailure);
            }
        }
    }

	public static void spawn(int x, int y, short MapId, int Heading, int npcId, int randomRange,
			int roomnumber) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			CSpawnUtil.prepareLegacyEventSpawn(npc, x, y, MapId, Heading, randomRange);
			if (npc instanceof CDoor) {
				if (npc.getNpcId() == 5147) {
					((CDoor) npc).setLeftEdgeLocation(32816);
					((CDoor) npc).setRightEdgeLocation(32821);
					((CDoor) npc).setDirection(1);
				} else if (npc.getNpcId() == 5148) {
					((CDoor) npc).setLeftEdgeLocation(32804);
					((CDoor) npc).setRightEdgeLocation(32809);
					((CDoor) npc).setDirection(1);
				} else if (npc.getNpcId() == 5149) {
					((CDoor) npc).setLeftEdgeLocation(32853);
					((CDoor) npc).setRightEdgeLocation(32858);
					((CDoor) npc).setDirection(1);
				} else if (npc.getNpcId() == 5150) {
					((CDoor) npc).setLeftEdgeLocation(32760);
					((CDoor) npc).setRightEdgeLocation(32764);
					((CDoor) npc).setDirection(0);
				} else if (npc.getNpcId() == 5151) {
					((CDoor) npc).setLeftEdgeLocation(32918);
					((CDoor) npc).setRightEdgeLocation(32923);
					((CDoor) npc).setDirection(1);
				}
			}
			CSpawnUtil.publishLegacyEventSpawn(npc, Heading);

		} catch (Exception e) {
			e.printStackTrace();
		}
	}
}
