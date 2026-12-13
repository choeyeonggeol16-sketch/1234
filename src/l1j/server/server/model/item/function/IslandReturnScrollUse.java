// 섬 귀환 주문서의 사용 제한을 확인하고 귀환 지점으로 이동한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.TravelUseTables.LOST_ISLAND_X;
import static l1j.server.server.model.item.function.TravelUseTables.LOST_ISLAND_Y;
import static l1j.server.server.model.item.function.TravelUseTables.LOST_RETURN_X;
import static l1j.server.server.model.item.function.TravelUseTables.LOST_RETURN_Y;
import static l1j.server.server.model.item.function.TravelUseTables.PIRATE_INNER_XY;
import static l1j.server.server.model.item.function.TravelUseTables.PIRATE_RETURN_X;
import static l1j.server.server.model.item.function.TravelUseTables.PIRATE_RETURN_Y;

import l1j.server.server.model.CLocation;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CommonUtil;

final class IslandReturnScrollUse {
    private IslandReturnScrollUse() {}

    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        switch (itemId) {
		case 3000147:
            final int tebeX = 32769 + CommonUtil.random(-5, 5);
            final int tebeY = 32832 + CommonUtil.random(-5, 5);
			TeleportItemPayment.use(pc, itemInstance, tebeX, tebeY, 782, pc.getAutoHunt(), () -> {
				SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\aA[알림]: \\aG[주의] 강력한 힘을 가지고 있는 몬스터가 있습니다.");
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			});
			break;

		case 202099: {
			final CSetting settings = CSetting.getInstance();
			final long point = CTownLocation.getTownRestartPoint(CTownLocation.TOWNID_claudia);
			pc.TeleportToLocation(settings.GetRestartX(point), settings.GetRestartY(point),
					settings.GetRestartMap(point), pc.getHeading(), 169, true, pc.getAutoHunt());
		}
		break;

		case 3000229:
		case 875640424:
		case 875640415:
			useIslandReturn(pc, itemInstance, itemId);
			break;

		case 3000413: {
			if (pc.hasSkillEffect(CSkillId.쉐도우제약)) {
				SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
				return;
			}
			if (pc.hasSkillEffect(CSkillId.버닝샷)) {
				SC_SystemMessage.send(pc, "\\fY버닝샷중에는 이동 및 귀환이 불가합니다.");
				return;
			}
			if (pc.hasSkillEffect(CSkillId.DESPERADO)) {
				return;
			}
			if (pc.getMapId() >= 1708 && pc.getMapId() <= 1709) {

			} else {
				SC_SystemMessage.send(pc, "잊혀진 섬 필드 에서만 사용이 가능 합니다.");
				return;
			}
			int[] x = LOST_RETURN_X;
			int[] y = LOST_RETURN_Y;
			int type = GameRandom.nextInt(x.length);
			CLocation base = new CLocation(x[type], y[type], 4);
			CLocation random = CLocation.randomLocation(base, 0, 3, true);
			TeleportItemPayment.use(pc, itemInstance, random.getX(), random.getY(), random.getMapId(),
					pc.getAutoHunt(), null);
		}
		break;

		case 240100:
			TeleportItemPayment.use(pc, itemInstance, pc.getX(), pc.getY(), pc.getMapId(),
					pc.getAutoHunt(), pc::cancelAbsoluteBarrier);
			break;

        }
    }

    private static void useIslandReturn(User pc, CItem item, int itemId) {
        final boolean lost = itemId == 3000229;
        if (pc.hasSkillEffect(CSkillId.쉐도우제약)) {
        	SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
        	return;
        }

        if (pc.hasSkillEffect(CSkillId.DESPERADO)) {
        	return;
        }
        if (!(pc.getMapId() >= (lost ? 1708 : 440) && pc.getMapId() <= (lost ? 1709 : 441))) {
        	SC_SystemMessage.send(pc, lost ? "잊혀진 섬/대기실 에서만 사용 가능합니다." : "해적섬에서만 사용할 수 있습니다.");
        	return;
        }
        final boolean inner = itemId == 875640424;
        final int[] x = lost ? LOST_ISLAND_X : inner ? PIRATE_INNER_XY : PIRATE_RETURN_X;
        final int[] y = lost ? LOST_ISLAND_Y : inner ? PIRATE_INNER_XY : PIRATE_RETURN_Y;
        final int index = GameRandom.nextInt(x.length);
        final CLocation base = new CLocation(x[index], y[index], lost ? 1710 : inner ? 441 : 440);
        final CLocation random = CLocation.randomLocation(base, 0, 3, true);
        TeleportItemPayment.use(pc, item, random.getX(), random.getY(), random.getMapId(), pc.getAutoHunt(), null);
    }
}
