package l1j.server.server.model.character.action.listener.npc;

import l1j.server.server.model.Instance.User;

/** Entry actions report unmet conditions before returning the configured NPC response. */
abstract class EntryActionListener extends NpcActionListener {
	@Override
	public String result_no_buff(User pc){
		pc.sendPackets("입장 조건을 충족하지 않습니다.");
		return super.result_no_buff(pc);
	}

	@Override
	public String result_no_pc_buff(User pc){
		pc.sendPackets("PC방 이용권을 사용중에만 사용 가능한 행동입니다.");
		return super.result_no_pc_buff(pc);
	}
}
