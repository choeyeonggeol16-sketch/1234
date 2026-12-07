package l1j.server.server.model.character.action.listener.npc;

import l1j.server.server.model.item.CDefinitionScript;

import l1j.server.server.datatables.CObjectDB;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.action.listener.ActionListener;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.world.event.CFieldCycle;
import l1j.server.server.model.item.function.TeleportItemPayment;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.arrangement.ArrangeParseeFactory;
import l1j.server.server.shared.arrangement.ArrangeParser;
import l1j.server.server.shared.geometry.GamePoint;
import l1j.server.server.templates.L1Item;

public class TeleporterActionListener extends NpcActionListener{
	public static TeleporterActionListener newInstance(NpcActionListener listener, ResultSet rs) throws SQLException{
		return newInstance(listener)
				.set_destination_name(rs.getString("destination_name"))
				.set_teleport_x(rs.getInt("teleport_x"))
				.set_teleport_y(rs.getInt("teleport_y"))
				.set_teleport_map_id(rs.getString("teleport_map_id"))
				.set_range(rs.getInt("range"));
	}

    public static TeleporterActionListener newInstance(NpcActionListener listener, CDefinitionScript.Rows rs) throws SQLException{
		return newInstance(listener)
				.set_destination_name(rs.getString("destination_name"))
				.set_teleport_x(rs.getInt("teleport_x"))
				.set_teleport_y(rs.getInt("teleport_y"))
				.set_teleport_map_id(rs.getString("teleport_map_id"))
				.set_range(rs.getInt("range"));
	}
		
	public static TeleporterActionListener newInstance(NpcActionListener listener){
		return (TeleporterActionListener) newInstance().drain(listener);
	}
	
	public static TeleporterActionListener newInstance(){
		return new TeleporterActionListener();
	}
	
	private String _destination_name;
	private int _teleport_x;
	private int _teleport_y;
	private short[] _teleport_map_id;
	private int _range;
    private record LandingPoints(L1Map map, java.util.List<GamePoint> positions) {}
    private volatile LandingPoints landingPoints;
    private CFieldCycle fieldCycle;

    public void setFieldCycle(CFieldCycle cycle) { fieldCycle = cycle; }
    public boolean hasFieldCycle() { return fieldCycle != null; }

    @Override
    public boolean is_opened() { return fieldCycle == null ? super.is_opened() : fieldCycle.IsOpen(); }

    @Override
    protected String consumeAndAct(L1PcInstance pc, int itemId, int amount) {
        if (fieldCycle == null) return super.consumeAndAct(pc, itemId, amount);
        if (!TeleportItemPayment.hasPortalCost(pc, itemId, amount)) return result_short_item(pc);
        return enterField(pc, itemId, amount);
    }

    private String enterField(L1PcInstance pc, int itemId, int amount) {
        final Object token = fieldCycle.OpenToken();
        if (!fieldCycle.Accepts(token)) return result_un_opened(pc);
        final L1Map map = L1WorldMap.getInstance().findMap(get_teleport_map_id()[0]);
        if (map == null) return result_un_opened(pc);
        final var points = passablePoints(map);
        if (points.isEmpty()) return result_un_opened(pc);
        final var location = points.get(GameRandom.next(points.size()));
        final int x = location.x;
        final int y = location.y;
        final var request = pc.PreparePaidTeleport(x, y, map.getId(), false);
        if (request == null) return result_un_opened(pc);
        final Runnable arrived = () -> {
            if (map.getId() == 5490) pc.CancelTransform();
            fieldCycle.OnArrival(pc, map, token);
        };
        if (amount > 0) {
            if (!TeleportItemPayment.chargeFieldEntry(pc, itemId, amount, request,
                    () -> acceptsFieldRoute(token, map.getId()), arrived)) return result_un_opened(pc);
        } else {
            if (!acceptsFieldRoute(token, map.getId()) || !pc.CompletePreparedTeleport(request))
                return result_un_opened(pc);
            arrived.run();
        }
        return super.result_success(pc);
    }

    private boolean acceptsFieldRoute(Object token, int mapId) {
        final var listener = l1j.server.server.model.character.action.listener.ActionListenerLoader
                .getInstance().findListener(get_npc_id(), get_action_name());
        return listener instanceof TeleporterActionListener route && route.fieldCycle != null
                && route._teleport_map_id.length > 0 && route._teleport_map_id[0] == mapId
                && route._teleport_x == _teleport_x && route._teleport_y == _teleport_y && route._range == _range
                && route.get_need_item_id() == get_need_item_id()
                && route.get_need_item_amount() == get_need_item_amount()
                && route.fieldCycle.Accepts(token, mapId);
    }

	protected TeleporterActionListener(){}
	
	@Override
	public ActionListener deep_copy(){
		return deep_copy(newInstance());
	}
	
	@Override
	public ActionListener drain(ActionListener listener){
		if(listener instanceof TeleporterActionListener){
			TeleporterActionListener t_listener = (TeleporterActionListener) listener;
			set_destination_name(t_listener.get_destination_name());
			set_teleport_x(t_listener.get_teleport_x());
			set_teleport_y(t_listener.get_teleport_y());
			set_teleport_map_id(t_listener.get_teleport_map_id());
			set_range(t_listener.get_range());
		}
		return super.drain(listener);
	}
	
	@Override
	public void dispose(){
		super.dispose();
		_destination_name = null;
	}
	
	public TeleporterActionListener set_destination_name(String destination_name){
		_destination_name = destination_name;
		return this;
	}
	
	public String get_destination_name(){
		return _destination_name;
	}
	
	public TeleporterActionListener set_teleport_x(int teleport_x){
		_teleport_x = teleport_x;
		return this;
	}
	
	public int get_teleport_x(){
		return _teleport_x;
	}
	
	public TeleporterActionListener set_teleport_y(int teleport_y){
		_teleport_y = teleport_y;
		return this;
	}
	
	public int get_teleport_y(){
		return _teleport_y;
	}
	
	public TeleporterActionListener set_teleport_map_id(short[] teleport_map_id){
		_teleport_map_id = teleport_map_id;
		return this;
	}
		
	public TeleporterActionListener set_teleport_map_id(String teleport_map_ids){
		Integer[] ids = (Integer[])ArrangeParser.parsing(teleport_map_ids, ",", ArrangeParseeFactory.createIntArrange()).result();
		
		int size = ids.length;
		_teleport_map_id = new short[size];
		for(int i= size - 1; i>=0; --i)
			_teleport_map_id[i] = ids[i].shortValue();
		return this;
	}
	
	public short[] get_teleport_map_id(){
		return _teleport_map_id;
	}
	
	public TeleporterActionListener set_range(int range){
		_range = range;
		return this;
	}
	
	public int get_range(){
		return _range;
	}
	
	@Override
	public String result_un_opened(L1PcInstance pc){
		pc.sendPackets(String.format("%s 은(는) 현재 오픈 중이지 않습니다.", get_destination_name()));
		return super.result_un_opened(pc);
	}
	
	@Override
	public String result_short_level(L1PcInstance pc){
		pc.sendPackets(String.format("%s 은(는) %d레벨 부터 입장이 가능합니다.", get_destination_name(), get_need_level())); 
		return super.result_short_level(pc);
	}
	
	@Override
	public String result_no_buff(L1PcInstance pc){
		pc.sendPackets("입장 조건을 충족하지 않습니다.");
		return super.result_no_buff(pc);
	}
	
	@Override
	public String result_no_pc_buff(L1PcInstance pc){
		pc.sendPackets("PC방 이용권을 사용중에만 사용 가능한 행동입니다.");
		return super.result_no_pc_buff(pc);
	}
	
	@Override
	public String result_short_item(L1PcInstance pc){
		L1Item item = CObjectDB.GetItem(get_need_item_id());
		int needAmount = get_need_item_amount();
		if(needAmount > 0)
			pc.sendPackets(String.format("%s %d 이(가) 부족합니다.", item.getName(), get_need_item_amount()));
		else
			pc.sendPackets(String.format("%s 이(가) 없습니다.", item.getName()));
		return super.result_short_item(pc);
	}
	
	@Override
	public String result_success(L1PcInstance pc){
		if (fieldCycle != null) return enterField(pc, 0, 0);
        final var points = passablePoints(L1WorldMap.getInstance().getMap(get_teleport_map_id()[0]));
        if (points.isEmpty()) return result_un_opened(pc);
        GamePoint pt = points.get(GameRandom.next(points.size()));
		pc.TeleportToLocation(pt.x, pt.y, pt.mapId, pc.getHeading(), 169, true, false);
		if(pt.mapId == 5490) {
			pc.CancelTransform();
		}
/*		int range_x = GameRandom.next(get_range());
		if(GameRandom.isBoolean())
			range_x *= -1;
		int range_y = GameRandom.next(get_range());
		if(GameRandom.isBoolean())
			range_y *= -1;
		pc.TeleportToLocation(get_teleport_x() + range_x, get_teleport_y() + range_y, get_teleport_map_id()[0], pc.getHeading(), 169, true, false);*/
		return super.result_success(pc);
	}
	
    public void makePassableMap() {
        passablePoints(L1WorldMap.getInstance().getMap(get_teleport_map_id()[0]));
    }

    private java.util.List<GamePoint> passablePoints(L1Map map) {
        final LandingPoints existing = landingPoints;
        if (existing != null && existing.map() == map) return existing.positions();
        final int range = Math.max(0, get_range());
        final var points = new ArrayList<GamePoint>();
        for (int x = get_teleport_x() + range; x >= get_teleport_x() - range; --x) {
            for (int y = get_teleport_y() + range; y >= get_teleport_y() - range; --y) {
                if (!GamePoint.isValidPosition(map, x, y)) continue;
                final var point = GamePoint.newInstance();
                point.x = x;
                point.y = y;
                point.mapId = (short) map.getId();
                points.add(point);
            }
        }
        final var ready = java.util.List.copyOf(points);
        landingPoints = new LandingPoints(map, ready);
        return ready;
    }

	public boolean simple_teleport(L1PcInstance pc){
        final var points = passablePoints(L1WorldMap.getInstance().getMap(get_teleport_map_id()[0]));
        if (points.isEmpty()) return false;
        GamePoint pt = points.get(GameRandom.next(points.size()));
		pc.TeleportToLocation(pt.x, pt.y, pt.mapId, pc.getHeading(), 169, true, false);
		return true;
		/*
		L1Map map = L1WorldMap.getInstance().getMap(get_teleport_map_id()[0]);
		int try_count = 0;
		int r = get_range();
		int cx = 0;
		int cy = 0;
		int x = get_teleport_x();
		int y = get_teleport_y();
		do{
			cx = x + (GameRandom.isBoolean() ? GameRandom.next(r) : -GameRandom.next(r));
			cy = y + (GameRandom.isBoolean() ? GameRandom.next(r) : -GameRandom.next(r));
		}while(!GamePoint.isValidPosition(map, cx, cy) && ++try_count < 10);
		
		if(try_count >= 10){
			cx = x;
			cy = y;
		}
		pc.TeleportToLocation(cx, cy, map.getId(), pc.getHeading(), 169, true, false);
		return true;*/
	}
}
