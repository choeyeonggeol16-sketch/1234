package l1j.server.server.model.character.action.listener;

import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;

import l1j.server.server.model.character.action.listener.npc.CombatActionListener;
import l1j.server.server.model.character.action.listener.npc.DungeonTimeActionListener;
import l1j.server.server.model.character.action.listener.npc.NpcActionListener;
import l1j.server.server.model.character.action.listener.npc.TeleporterActionListener;
import l1j.server.server.storage.sql.handler.FullSelectorHandler;
import l1j.server.server.model.character.combat.arena.CombatEGameType;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.event.CEventMatch;
import l1j.server.server.model.world.event.CFieldCycle;
import l1j.server.server.model.world.event.CFieldCycleSystem;
import l1j.server.server.model.world.event.TimePeriodInfo;

public class ActionListenerLoader {
    private static final Logger LOG = Logger.getLogger(ActionListenerLoader.class.getName());

    private static class Holder {
        static final ActionListenerLoader INSTANCE = new ActionListenerLoader();
    }

    public static ActionListenerLoader getInstance() { return Holder.INSTANCE; }

    private record Snapshot(Map<Integer, HashMap<String, ArrayList<ActionListener>>> listeners,
            int[] towerTeleport, Map<Integer, List<CFieldCycle>> fields) {}

    private volatile Snapshot snapshot = new Snapshot(Map.of(), new int[12 * 4], Map.of());

	/** Copy the main action (1..11) destination from the already loaded NPC table. */
	public boolean copyTowerTeleport(int floor, int[] destination) {
		if (floor < 1 || floor > 11 || destination == null || destination.length < 4)
			return false;
		final int[] snapshot = this.snapshot.towerTeleport();
		final int offset = floor << 2;
		final int map = snapshot[offset + 2];
		if (map != 12851 + floor) return false;
		destination[0] = snapshot[offset];
		destination[1] = snapshot[offset + 1];
		destination[2] = map;
		destination[3] = snapshot[offset + 3];
		return true;
	}
    private ActionListenerLoader() {
        if (!updateNpcActionListener()) throw new IllegalStateException("NPC actions could not be initialized");
    }

    public synchronized boolean updateNpcActionListener() {
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            final var actions = new HashMap<Integer, HashMap<String, ArrayList<ActionListener>>>(256);
            final int[] tower = new int[12 * 4];
            final var definitions = new CFieldCycleSystem.Definitions();
            final var matchPeriods = new LinkedHashMap<CombatEGameType, List<TimePeriodInfo>>();
            final var matchEntrances = new LinkedHashMap<CombatEGameType, List<CombatActionListener>>();
            con.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            con.setReadOnly(true);
            con.setAutoCommit(false);
            loadNpcActionListener(con, actions);
            loadTeleporterActionListener(con, actions, tower);
            loadTimeTeleporterActionListener(con, actions, definitions);
            final var events = new ArrayList<CEvent>();
            final var fields = new HashMap<Integer, List<CFieldCycle>>();
            definitions.finish(events, fields);
            loadCombatActionListener(con, actions);
            loadTimeCombatActionListener(con, actions, matchPeriods, matchEntrances);
            matchPeriods.forEach((type, periods) -> {
                var match = new CEventMatch(type, periods);
                events.add(match);
                matchEntrances.get(type).forEach(listener -> listener.setEventMatch(match));
            });
            loadDungeonTimeActionListener(con, actions);
            con.commit();
            final Snapshot staged = new Snapshot(Map.copyOf(actions), tower, Map.copyOf(fields));
            return CEventManager.getInstance().ReloadAll("npc-actions", events, () -> snapshot = staged);
        } catch (Exception failure) {
            LOG.log(Level.WARNING, "NPC action reload failed. Keeping the current definitions.", failure);
            return false;
        }
    }

    public CFieldCycle getOpenField(int npcId) {
        final List<CFieldCycle> cycles = snapshot.fields().get(npcId);
        if (cycles == null) return null;
        for (CFieldCycle cycle : cycles) {
            if (cycle.IsOpen()) return cycle;
        }
        return null;
    }

    public boolean isFieldOpen(int npcId) {
        final List<CFieldCycle> cycles = snapshot.fields().get(npcId);
        return cycles == null ? CFieldCycleSystem.IsInitiallyOpen(npcId)
                : cycles.stream().anyMatch(CFieldCycle::IsOpen);
    }

    private static void select(Connection con, String query, FullSelectorHandler handler) throws Exception {
        try (var statement = con.prepareStatement(query); var result = statement.executeQuery()) {
            handler.result(result);
        }
    }

	private HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> loadNpcActionListener(Connection con, HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> listeners_2d) throws Exception {
		select(con, "select * from tb_act_listener_npc", new FullSelectorHandler(){
			@Override
			public void result(ResultSet rs) throws Exception {
				while(rs.next()){
					NpcActionListener listener = NpcActionListener.newInstance(rs);
					int npc_id = listener.get_npc_id();

					HashMap<String, ArrayList<ActionListener>> listeners = listeners_2d.get(npc_id);
					if(listeners == null){
						listeners = new HashMap<String, ArrayList<ActionListener>>(4);
						listeners_2d.put(npc_id, listeners);
					}
					
					ArrayList<ActionListener> listener_array = listeners.get(listener.get_action_name());
					if(listener_array == null){
						listener_array = new ArrayList<ActionListener>(4);
						listeners.put(listener.get_action_name(), listener_array);
					}
					listener_array.add(listener);
				}
			}
		});
		return listeners_2d;
	}
	
	private HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> loadTeleporterActionListener(Connection con, HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> listeners_2d, int[] towerTeleport) throws Exception {
		select(con, "select * from tb_act_listener_npc_teleporter", new FullSelectorHandler(){
			@Override
			public void result(ResultSet rs) throws Exception {
				while(rs.next()){
					int npc_id = rs.getInt("npc_id");
					String action_name	= rs.getString("action_name");
					
					HashMap<String, ArrayList<ActionListener>> listeners = listeners_2d.get(npc_id);
					if(listeners == null){
						to_invalid_listener("텔레포터", npc_id, action_name);
						continue;
					}
					
					ArrayList<ActionListener> listener_array = listeners.get(action_name);
					if(listener_array == null){
						to_invalid_listener("텔레포터", npc_id, action_name);
						continue;
					}
					
					ActionListener a_listener = listener_array.get(0);
					TeleporterActionListener teleporter = TeleporterActionListener.newInstance(
							(NpcActionListener) a_listener.deep_copy(), rs);
					if(a_listener instanceof NpcActionListener){
						listener_array.set(0, teleporter);
					}else{
						listener_array.add(teleporter);
					}
					// Only numeric main actions select a floor. Event 'a' rows remain
					// available to their existing NPC action flow, not GM test routing.
					final int floor = npc_id - 8500027;
					if (floor >= 1 && floor <= 11 && action_name.equals(Integer.toString(floor))) {
						final short[] maps = teleporter.get_teleport_map_id();
						if (maps != null && maps.length != 0 && maps[0] == 12851 + floor) {
							final int o = floor << 2;
							towerTeleport[o] = teleporter.get_teleport_x();
							towerTeleport[o + 1] = teleporter.get_teleport_y();
							towerTeleport[o + 2] = maps[0];
							towerTeleport[o + 3] = Math.max(0, teleporter.get_range());
						}
					}
				}
			}
		});
		return listeners_2d;
	}
	
    private void loadTimeTeleporterActionListener(Connection con,
            Map<Integer, HashMap<String, ArrayList<ActionListener>>> actions,
            CFieldCycleSystem.Definitions definitions) throws Exception {
        select(con, "SELECT * FROM tb_act_listener_npc_time_teleporter ORDER BY npc_id, action_name, opened_hour, opened_minute, opened_second",
                new FullSelectorHandler() {
            @Override
            public void result(ResultSet rs) throws Exception {
                while (rs.next()) {
                    final int npcId = rs.getInt("npc_id");
                    final String action = rs.getString("action_name");
                    final ActionListener listener = first(actions, npcId, action);
                    if (listener instanceof TeleporterActionListener teleporter)
                        definitions.add(teleporter, TimePeriodInfo.Load(rs));
                    else to_invalid_listener("타임 텔레포터", npcId, action);
                }
            }
        });
    }

	private HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> loadCombatActionListener(Connection con, HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> listeners_2d) throws Exception {
		select(con, "select * from tb_act_listener_npc_combat", new FullSelectorHandler(){
			public void result(ResultSet rs) throws Exception {
				while(rs.next()){
					int npc_id = rs.getInt("npc_id");
					String action_name	= rs.getString("action_name");
					
					HashMap<String, ArrayList<ActionListener>> listeners = listeners_2d.get(npc_id);
					if(listeners == null){
						to_invalid_listener("배틀필드", npc_id, action_name);
						continue;
					}
					
					ArrayList<ActionListener> listener_array = listeners.get(action_name);
					if(listener_array == null){
						to_invalid_listener("배틀필드", npc_id, action_name);
						continue;
					}
					
					ActionListener a_listener = listener_array.get(0);
					if (a_listener instanceof NpcActionListener
                            && !(a_listener instanceof TeleporterActionListener timed && timed.hasFieldCycle())) {
						listener_array.set(0, CombatActionListener.newInstance((NpcActionListener)a_listener.deep_copy(), rs));
					}else{
						listener_array.add(CombatActionListener.newInstance((NpcActionListener)a_listener.deep_copy(), rs));
					}
				}
			}
		});
		return listeners_2d;
	}
	
    private void loadTimeCombatActionListener(Connection con,
            Map<Integer, HashMap<String, ArrayList<ActionListener>>> actions,
            Map<CombatEGameType, List<TimePeriodInfo>> periods,
            Map<CombatEGameType, List<CombatActionListener>> entrances) throws Exception {
        select(con, "SELECT * FROM tb_act_listener_npc_time_combat ORDER BY npc_id, action_name, opened_hour, opened_minute, opened_second",
                new FullSelectorHandler() {
            @Override
            public void result(ResultSet rs) throws Exception {
                while (rs.next()) {
                    final int npcId = rs.getInt("npc_id");
                    final String action = rs.getString("action_name");
                    final ActionListener listener = first(actions, npcId, action);
                    if (listener instanceof CombatActionListener combat) {
                        final var type = combat.get_g_type();
                        periods.computeIfAbsent(type, ignored -> new ArrayList<>()).add(TimePeriodInfo.Load(rs));
                        var routes = entrances.computeIfAbsent(type, ignored -> new ArrayList<>());
                        if (!routes.contains(combat)) routes.add(combat);
                    } else to_invalid_listener("타임 배틀필드", npcId, action);
                }
            }
        });
    }

    private static ActionListener first(Map<Integer, HashMap<String, ArrayList<ActionListener>>> actions,
            int npcId, String action) {
        final var npc = actions.get(npcId);
        if (npc == null) return null;
        final var matches = npc.get(action);
        return matches == null ? null : matches.getFirst();
    }

	private HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> loadDungeonTimeActionListener(Connection con, HashMap<Integer, HashMap<String, ArrayList<ActionListener>>> listeners_2d) throws Exception {
		select(con, "select * from tb_act_listener_npc_dungeon_telepeorter", new FullSelectorHandler(){
			@Override
			public void result(ResultSet rs) throws Exception {
				while(rs.next()){
					int npc_id = rs.getInt("npc_id");
					String action_name	= rs.getString("action_name");
					
					HashMap<String, ArrayList<ActionListener>> listeners = listeners_2d.get(npc_id);
					if(listeners == null){
						to_invalid_listener("던전타이머 텔레포터", npc_id, action_name);
						continue;
					}
					
					ArrayList<ActionListener> listener_array = listeners.get(action_name);
					if(listener_array == null){
						to_invalid_listener("던전타이머 텔레포터", npc_id, action_name);
						continue;
					}
					
					ActionListener a_listener = listener_array.get(0);

					if (!(a_listener instanceof NpcActionListener)
                            || a_listener instanceof TeleporterActionListener timed && timed.hasFieldCycle()
                            || a_listener instanceof CombatActionListener timedCombat && timedCombat.hasEventMatch()) {
					//    System.out.println(String.format("[에러] 던전타이머 리스너 타입 불일치. NPC ID: %d, 클래스: %s", npc_id, a_listener.getClass().getName()));
					    continue; 
					}

					NpcActionListener npcListener = (NpcActionListener) a_listener;

					if(a_listener instanceof TeleporterActionListener){
					    listener_array.set(0, DungeonTimeActionListener.newInstance(npcListener, rs));
					} else {
					    listener_array.add(DungeonTimeActionListener.newInstance(npcListener, rs));
					}
				}
			}
		});
		return listeners_2d;
	}
		
	public ActionListener findListener(int npc_id, String action){
		
		HashMap<String, ArrayList<ActionListener>> listeners = snapshot.listeners().get(npc_id);
		if(listeners == null)
			return null;
		
		ArrayList<ActionListener> listener_array = listeners.get(action);
		if(listener_array == null){
			return null;
		}
		
		if(listener_array.size() > 1){
			for(ActionListener listener : listener_array){
				if(listener.is_action())
					return listener;
			}
		}
		return listener_array.get(0);
	}
	
	private void to_invalid_listener(String owner, int id, String action_name){
		System.out.println(String.format("[ActionListenerLoader] %s의 액션 리스너를 찾을 수 없습니다. 아이디 : %d, 액션 : %s",owner, id, action_name));
	}

}
