package l1j.server.server.templates;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.ResultSet;
import java.sql.SQLException;

public class CShopEntry {

    /** Read only the current row; the caller owns its JDBC cursor and connection. */
    public static CShopEntry readRow(ResultSet rs) throws SQLException {
        return readDefinition(CDefinitionScript.Row.jdbc(rs));
    }

    public static CShopEntry readRow(CDefinitionScript.Rows rs) throws SQLException {
        return readDefinition(rs);
    }

    private static CShopEntry readDefinition(CDefinitionScript.Row rs) throws SQLException {
        CShopEntry shop = new CShopEntry();
        shop.setNpcId(rs.getInt("npc_id"));
        shop.setName(rs.getString("name"));
        shop.setX(rs.getInt("locx"));
        shop.setY(rs.getInt("locy"));
        shop.setMapId(rs.getShort("mapid"));
        shop.setHeading(rs.getInt("heading"));
        shop.setTitle(rs.getString("title"));
        shop.setShopName(rs.getString("shop_name"));
        return shop;
    }


	public CShopEntry() {
	}

	private int _npcId;

	public int getNpcId() {
		return _npcId;
	}

	public void setNpcId(int i) {
		_npcId = i;
	}

	private String _name;

	public String getName() {
		return _name;
	}

	public void setName(String s) {
		_name = s;
	}

	private int _locx;

	public int getX() {
		return _locx;
	}

	public void setX(int i) {
		_locx = i;
	}

	private int _locy;

	public int getY() {
		return _locy;
	}

	public void setY(int i) {
		_locy = i;
	}

	private short _mapid;

	public short getMapId() {
		return _mapid;
	}

	public void setMapId(short i) {
		_mapid = i;
	}

	private int _heading;

	public int getHeading() {
		return _heading;
	}

	public void setHeading(int i) {
		_heading = i;
	}

	private String _title;

	public String getTitle() {
		return _title;
	}

	public void setTitle(String s) {
		_title = s;
	}

	private String _shopname;

	public String getShopName() {
		return _shopname;
	}

	public void setShopName(String s) {
		_shopname = s;
	}

}
