// 플레이어 성향에 따른 NPC 대화문과 이동 안내 정보를 관리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.dialog;

public class CNpcTalkData {

	int ID;

	int NpcID;

	String normalAction;

	String caoticAction;

	String teleportURL;

	String teleportURLA;

	public String getNormalAction() {
		return normalAction;
	}

	public void setNormalAction(String normalAction) {
		this.normalAction = normalAction;
	}

	public String getCaoticAction() {
		return caoticAction;
	}

	public void setCaoticAction(String caoticAction) {
		this.caoticAction = caoticAction;
	}

	public String getTeleportURL() {
		return teleportURL;
	}

	public void setTeleportURL(String teleportURL) {
		this.teleportURL = teleportURL;
	}

	public String getTeleportURLA() {
		return teleportURLA;
	}

	public void setTeleportURLA(String teleportURLA) {
		this.teleportURLA = teleportURLA;
	}

	public int getID() {
		return ID;
	}

	public void setID(int id) {
		ID = id;
	}

	public int getNpcID() {
		return NpcID;
	}

	public void setNpcID(int npcID) {
		NpcID = npcID;
	}

}
