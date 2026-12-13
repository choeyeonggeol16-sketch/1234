// 접속 제한 대상 주소를 관리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.datatables;

import java.awt.List;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.StringTokenizer;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.utils.SQLUtil;
import l1j.server.swing.CServerManager;

public class IpTable {

	public static IpTable getInstance() {
		if (_instance == null) {
			_instance = new IpTable();
		}
		return _instance;
	}

	private IpTable() {
		if (!isInitialized) {
			_banip = new ArrayList<String>();
			getIpTable();
		}
	}

	public static void reload() {
		IpTable oldInstance = _instance;
		List view = CServerManager.iplist;
		if (view != null) view.removeAll();
		_instance = new IpTable();
		oldInstance._banip.clear();
	}

	public void banIp(String ip) {
		Connection con = null;
		PreparedStatement pstm = null;

		try {

			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("INSERT INTO ban_ip SET ip=?");
			pstm.setString(1, ip);
			pstm.execute();
			_banip.add(ip);
			List view = CServerManager.iplist;
			if (view != null) view.add(ip);
		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
	}

	public boolean isBannedIp(String s) {
		return _banip.contains(s);
	}

	public void getIpTable() {
		Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		try {

			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("SELECT * FROM ban_ip");

			rs = pstm.executeQuery();

			while (rs.next()) {
				String s = rs.getString(1);
				_banip.add(s);
				List view = CServerManager.iplist;
				if (view != null) view.add(s);
			}

			isInitialized = true;

		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
	}

	public boolean liftBanIp(String ip) {
		boolean ret = false;
		Connection con = null;
		PreparedStatement pstm = null;

		try {

			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("DELETE FROM ban_ip WHERE ip=?");
			pstm.setString(1, ip);
			pstm.execute();
			ret = _banip.remove(ip);
			List view = CServerManager.iplist;
			if (view != null) {
				synchronized (view) {
					for (int i = view.getItemCount() - 1; i >= 0; i--) {
						if (ip.equals(view.getItem(i))) view.remove(i);
					}
				}
			}
		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
		return ret;
	}
	public void rangeBanIp(Integer[] octet){
		try {
			DatabaseFactory.executeBatch("insert ignore into ban_ip SET ip=?", 255, (pstm, callNumber) -> {
				pstm.setString(1, String.format("%d.%d.%d.%d", octet[0], octet[1], octet[2], callNumber + 1));
			});
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(IpTable.class, "rangeBanIp", failure);
		}
	}

	public void rangeBanIp(String ip) {
		Connection c = null;
		PreparedStatement p = null;
		String ip1, ip2, ip3;
		StringTokenizer st = new StringTokenizer(ip, ".");

		ip1 = st.nextToken();
		ip2 = st.nextToken();
		ip3 = st.nextToken();
		try {
			c = DatabaseFactory.getInstance().getConnection();
			for (int i = 1; i <= 255; i++) {
				String temp = ip1 + "." + ip2 + "." + ip3 + "." + i;

				if (isBannedIp(temp)) {
					continue;
				}
				p = c.prepareStatement("INSERT INTO ban_ip SET ip=?");
				p.setString(1, temp);
				p.execute();
				_banip.add(temp);
			}
		} catch (Exception e) {
		} finally {
			SQLUtil.close(p);
			SQLUtil.close(c);
		}
	}

	private static Logger _log = Logger.getLogger(IpTable.class.getName());

	private static ArrayList<String> _banip;

	public static boolean isInitialized;

	private static IpTable _instance;

}
