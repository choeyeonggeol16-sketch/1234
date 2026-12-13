// 레이드 진행 단계에 맞춰 보스의 연속 기술을 순서대로 실행한다.
package l1j.server.server.model.world.instance.raid.boss.skill;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class RaidBossCombo {
	private String 						_nameId;
	private ArrayList<RaidBossSkill> 	_combos;
	private int							_phase;
	public RaidBossCombo(){
		_combos = new ArrayList<RaidBossSkill>(2);
	}

	public void add(RaidBossSkill skill){
		_combos.add(skill);
	}

	public void setPhase(int i){
		_phase = i;
	}

	public int getPhase(){
		return _phase;
	}

	public void setNameId(String s){
		_nameId = s;
	}
	public String getNameId(){
		return _nameId;
	}

	public void action(CNPC own, ArrayList<User> pcs){
		if(_combos == null)
			return;

		int size = _combos.size();
		RaidBossSkill skill = null;
		own.setParalyzed(true);
		if(_nameId != null)
			SC_NpcChatPacket.broadcastNpcFast(own, own, _nameId, 0);
		try{
			for(int i=0; i<size; i++){
				skill = _combos.get(i);
				if(skill == null)
					continue;

				skill.actionNoDelay(own, pcs);
				Thread.sleep(RaidLoadManager.MRS_CB_DELAY);
			}
		}catch(Exception e){
			e.printStackTrace();
		}
		own.setParalyzed(false);
	}

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder(64);
		sb.append("name id : ").append(_nameId).append("\n");
		sb.append("combos size : ").append(_combos.size()).append("\n");
		sb.append("phase : ").append(_phase).append("\n");
		return sb.toString();
	}
}
