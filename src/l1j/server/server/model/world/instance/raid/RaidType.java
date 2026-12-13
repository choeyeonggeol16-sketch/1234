// 레이드 종류별 입장 위치와 정원, 제한 시간을 정의한다.
package l1j.server.server.model.world.instance.raid;

import java.sql.ResultSet;
import java.util.function.BooleanSupplier;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.raid.objects.RaidAntaras;
import l1j.server.server.model.world.instance.raid.objects.RaidFafurion;
import l1j.server.server.model.world.instance.raid.objects.RaidRindvior;
import l1j.server.server.model.world.instance.raid.objects.RaidValakas;

public class RaidType {
	public static final String 	TB_NAME 		= "mjraid_types";

	public static final int		RID_ANTARAS 	= 1;
	public static final int		RID_FAFURION	= 2;
	public static final int		RID_RINDVIOR	= 3;
	public static final int		RID_VALAKAS		= 4;

	private int 	_id;
	private String 	_name;
	private int		_portalId;
	private int		_maxUser;
	private int		_inputMid;
	private int		_inputX;
	private int		_inputY;
	private int		_outMid;
	private int		_outX;
	private int		_outY;
	private int		_movX;
	private int		_movY;
	private long	_raidTime;

	public boolean setInformation(ResultSet rs) {
	    return readInformation(CDefinitionScript.Row.jdbc(rs));
	}

	public boolean setInformation(CDefinitionScript.Rows rs) {
	    return readInformation(rs);
	}

	private boolean readInformation(CDefinitionScript.Row rs) {
		String column = null;
		try{
			column		= "id";
			_id 		= rs.getInt(column);

			column 		= "name";
			_name		= rs.getString(column);

			column		= "portal_id";
			_portalId	= rs.getInt(column);

			column		= "max_user";
			_maxUser	= rs.getInt(column);

			column		= "input_mapId";
			_inputMid	= rs.getInt(column);

			column		= "input_x";
			_inputX		= rs.getInt(column);

			column		= "input_y";
			_inputY		= rs.getInt(column);

			column		= "out_mapId";
			_outMid		= rs.getInt(column);

			column		= "out_x";
			_outX		= rs.getInt(column);

			column		= "out_y";
			_outY		= rs.getInt(column);

			column		= "mov_x";
			_movX		= rs.getInt(column);

			column		= "mov_y";
			_movY		= rs.getInt(column);

			column		= "raid_time";
			_raidTime	= rs.getLong(column);
		}catch(Exception e){
			StringBuilder sb = new StringBuilder();
			sb.append("RaidType at setInformation()...invalid column! ").append(column);
			System.out.println(sb.toString());
			e.printStackTrace();
			return false;
		}
		return true;
	}

	public int getId(){
		return _id;
	}
	public void setId(int i){
		_id = i;
	}

	public String getName(){
		return _name;
	}
	public void setName(String s){
		_name = s;
	}

	public int getPortalId(){
		return _portalId;
	}

	public int getMaxUser(){
		return _maxUser;
	}

	public long getRaidTime(){
		return _raidTime;
	}

	public int getInputMapId(){
		return _inputMid;
	}

	public int getInputX(){
		return _inputX;
	}

	public int getInputY(){
		return _inputY;
	}

	public int getOutMapId(){
		return _outMid;
	}

	public int getOutX(){
		return _outX;
	}

	public int getOutY(){
		return _outY;
	}

	public void inputRaid(User pc, int mid){
		pc.TeleportToLocation(_inputX, _inputY, mid, 5, 169, true, false);
	}

	public void outRaid(User pc){
		pc.TeleportToLocation(_outX, _outY, _outMid, 5, 169, true, false);
	}

	public void move(User pc, int mid){
		pc.TeleportToLocation(_movX, _movY, mid, 5, 169, true, false);
	}

	public void create(User pc) {
        create(pc, () -> true);
    }

    public boolean create(User pc, BooleanSupplier accept){
		RaidObject obj = null;
		switch(_id){
		case RID_ANTARAS:
			obj = new RaidAntaras(pc, this);
			break;
		case RID_FAFURION:
			obj = new RaidFafurion(pc, this);
			break;
		case RID_RINDVIOR:
			obj = new RaidRindvior(pc, this);
			break;
		case RID_VALAKAS:
			obj = new RaidValakas(pc, this);
			break;
		default:
			break;
		}

		return obj != null && RaidSpace.getInstance().startInstance(obj, accept);
	}

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder(128);
		sb.append("raid id : ").append(_id).append("\n");
		sb.append("raid name : ").append(_name).append("\n");
		sb.append("portal id : ").append(_portalId).append("\n");
		sb.append("max user : ").append(_maxUser).append("\n");
		sb.append("input map id : ").append(_inputMid).append("\n");
		sb.append("input X : ").append(_inputX).append("\n");
		sb.append("input Y : ").append(_inputY).append("\n");
		sb.append("out map id : ").append(_outMid).append("\n");
		sb.append("out X : ").append(_outX).append("\n");
		sb.append("out y : ").append(_outY).append("\n");
		sb.append("raid time : ").append(_raidTime).append("\n");
		return sb.toString();
	}
}
