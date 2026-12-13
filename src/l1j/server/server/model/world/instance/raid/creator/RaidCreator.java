// 레이드 개설에 필요한 아이템과 수량을 확인하고 해당 레이드를 생성한다.
package l1j.server.server.model.world.instance.raid.creator;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.raid.RaidMessage;
import l1j.server.server.model.world.instance.raid.RaidType;
import l1j.server.server.model.world.instance.raid.loader.RaidTypesLoader;

public class RaidCreator {
	public static final String TB_NAME 	= "mjraid_creator_items";
	protected static Logger	_log		= Logger.getLogger(RaidCreator.class.getName());

	private int _needItemId;
	private int _needCount;
	private int _raidId;
	public RaidCreator(){
		_needItemId = -1;
		_needCount 	= -1;
		_raidId		= -1;
	}
	public int getNeedItemId(){
		return _needItemId;
	}
	public int getNeedCount(){
		return _needCount;
	}
	public int getRaidId(){
		return _raidId;
	}

	public boolean setInformation(ResultSet rs) {
	    return readInformation(CDefinitionScript.Row.jdbc(rs));
	}

	public boolean setInformation(CDefinitionScript.Rows rs) {
	    return readInformation(rs);
	}

	private boolean readInformation(CDefinitionScript.Row rs) {
		String column = null;
		try{
			column		= "needItemId";
			_needItemId = rs.getInt(column);

			column 		= "needCount";
			_needCount	= rs.getInt(column);

			column		= "raidId";
			_raidId		= rs.getInt(column);
		}catch(Exception e){
			StringBuilder sb = new StringBuilder();
			sb.append("RaidCreator at setInformation()...invalid column! ").append(column);
			e.printStackTrace();
			return false;
		}
		return true;
	}

	public void create(User pc, CItem item){
		if(item == null || item.getItemId() != _needItemId || _needCount <= 0 || item.getCount() < _needCount){
			RaidMessage.RAID_OPEN_FAIL_INVALID_ITEM.sendMessage(pc);
			return;
		}

		RaidType type = RaidTypesLoader.getInstance().get(_raidId);
		if(type == null){
			RaidMessage.RAID_OPEN_FAIL_INVALID_TYPE.sendMessage(pc);
			return;
		}

		if (!type.create(pc, () -> {
            if (pc.getInventory().DeleteItemInInventory(item, _needCount)) return true;
            RaidMessage.RAID_OPEN_FAIL_INVALID_ITEM.sendMessage(pc);
            return false;
        })) return;
        ArrayList<User> pcs = new ArrayList<User>();
		pcs.addAll(CWorld.getInstance().getAllPlayers());
		RaidMessage.RAID_OPEN_SUCCESS_MESSAGE.sendMessage(pcs);
		pcs.clear();
	}

}
