// 장애물을 확인하고 비전 텔레포트 이동을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class VisionTeleportItemEffect {
    private VisionTeleportItemEffect() {}

	public static void 비전텔레포트(User pc, int spellsc_x, int spellsc_y ) {
	int tx = spellsc_x;
	int ty = spellsc_y;
	if (!pc.glanceCheck(tx, ty) ) {

		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\fY장애물로 인해 이동할 수 없습니다.");
		SC_SystemMessage.send(pc, "\\fY장애물로 인해 이동할 수 없습니다.");
	return;
	}
	int diffLocX = Math.abs(pc.getX() - spellsc_x);
	int diffLocY = Math.abs(pc.getY() - spellsc_y);

	if (!CCreatureSkillMod.CanVisionTeleport(pc)) {
		SC_SystemMessage.send(pc, "\\fY사용할 수 없는 상태입니다.");
		return;
	}
	if (pc.isSkillDelay()) {
		SC_SystemMessage.send(pc, "\\f3스킬 딜레이중이므로 사용할 수 없습니다");
		return;
	}
	if (diffLocX > 7 || diffLocY > 7) {

		SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "\\fY거리가 멀어서 사용할 수 없습니다.");
		SC_SystemMessage.send(pc, "\\fY거리가 멀어서 사용할 수 없습니다.");
		return;
	}
	if (pc.hasSkillEffect(CSkillId.비전텔레포트)) {
		int n = pc.getSkillEffectTimeSec(CSkillId.비전텔레포트);
		SC_SystemMessage.send(pc, "\\fY비전 텔레포트 대기시간 : " + n + "초 후에 사용가능합니다.");
		return;
	}
	if (pc.getCurrentMp() < Config.비전엠피) {
		SC_ServerMessage.send(pc, 278);
		return;
	}
	if (pc.getZoneType() == 1) {
		SC_SystemMessage.send(pc, "\\fY세이프티존에서는 사용할 수 없습니다");
		return;
	}

	if (pc.getType() == 3 || pc.isGm()) {
	pc.setSkillEffect(CSkillId.비전텔레포트, Config.비전대기시간 * 1000);
	pc.setCurrentMp(pc.getCurrentMp() - Config.비전엠피);
	pc.TeleportToLocation(spellsc_x, spellsc_y, pc.getMapId(), pc.getHeading(), 169, false, pc.getAutoHunt());
	SC_EffectLocation.send(pc, pc.getX(), pc.getY(), 2235);
	SC_EffectLocation.broadcast(pc, pc.getX(), pc.getY(), 2235);
	} else {
		SC_SystemMessage.send(pc, "\\fY해당 스킬을 사용할 수 없는 클래스입니다.");
	}

}
}
