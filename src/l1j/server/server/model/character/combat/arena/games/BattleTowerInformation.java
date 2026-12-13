// 배틀타워의 탑 배치와 경기 설정을 불러온다.
package l1j.server.server.model.character.combat.arena.games;

import java.util.HashMap;

import l1j.server.server.model.character.combat.arena.CombatInformation;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.shared.CBattleTower;
import l1j.server.server.shared.builder.TowerBuilder;

public class BattleTowerInformation extends CombatInformation{
	public static BattleTowerInformation newInstance(){
		return new BattleTowerInformation();
	}

	private HashMap<Integer, TowerBuilder> _t_builders;
	private BattleTowerInformation(){}

	@Override
	public CombatInformation deep_copy(CombatInformation destination){
		super.deep_copy(destination);
		if(destination instanceof BattleTowerInformation){
			((BattleTowerInformation) destination).set_t_builders(get_t_builders());
		}
		return destination;
	}

	public BattleTowerInformation load_tower_informations(){
		try (var rs = CDefinitionScript.open("combat_towers")) {
            {
				_t_builders = new HashMap<Integer, TowerBuilder>();
                rs.orderByInt(false, "team_id");
				while(rs.next()){
                    if (rs.getInt("combat_id") != get_combat_id()) continue;
					_t_builders.put(
							rs.getInt("team_id"),
							new TowerBuilder()
								.set_npcid(rs.getInt("npc_id"))
								.set_x(rs.getInt("x"))
								.set_y(rs.getInt("y"))
					);
				}
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load BattleTowerInformation definitions", failure);
		}
		return this;
	}

	public BattleTowerInformation set_t_builders(HashMap<Integer, TowerBuilder> t_builders){
		_t_builders = t_builders;
		return this;
	}

	public HashMap<Integer, TowerBuilder> get_t_builders(){
		return _t_builders;
	}

	public CBattleTower do_spawn_tower(Short map_id, int team_id){
		return _t_builders.get(team_id).set_map_id(map_id).build();
	}
}
