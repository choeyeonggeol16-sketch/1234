// 아이템을 소모하고 아인하사드의 축복 충전량을 저장한다.
package l1j.server.server.model.item.function;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

public final class AinBlessingItems {
	private static final Logger LOG = Logger.getLogger(AinBlessingItems.class.getName());
	private static final int MAX_BLESS = 50000000;

	private AinBlessingItems() {}

	public static void consume(User pc, CItem input, int delta,
			int maximumBefore, Runnable afterCommitted) {
		if (pc == null || input == null || delta <= 0 || maximumBefore < 0
				|| maximumBefore > MAX_BLESS || pc.getAccount() == null
				|| pc.getInventory().GetByServerID(input.getId()) != input) return;
		final Account account = pc.getAccount();
		final String login = account.getName();
		if (login == null || login.isEmpty()) return;
		if (account.getBlessOfAin() > maximumBefore) return;
		try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
				CacheD.accountOrderKey(login))) {
			if (!tx.debit(input, 1)) return;
			tx.requireTables("accounts");
			tx.sql(con -> {
				try (PreparedStatement ps = con.prepareStatement(
						"UPDATE accounts SET bless_of_ain=LEAST(?, bless_of_ain+?) "
								+ "WHERE login=? AND bless_of_ain<=?")) {
					ps.setInt(1, MAX_BLESS);
					ps.setInt(2, delta);
					ps.setString(3, login);
					ps.setInt(4, maximumBefore);
					if (ps.executeUpdate() != 1) {
						if (maximumBefore != MAX_BLESS || !atMaximum(con, login))
							throw new SQLException("Account blessing threshold changed or missing");
					}
				}
			});
			tx.onFailure(() -> SC_SystemMessage.send(pc,
					"아인하사드 축복 사용을 저장하지 못했습니다. 아이템을 확인해 주세요."));
			CDB.RequestUseItem(pc, tx, () -> {
				account.addBlessOfAin(delta, pc);
				if (afterCommitted != null) afterCommitted.run();
			});
		} catch (RuntimeException failure) {
			LOG.log(Level.WARNING, "Dragon gem transaction prepare failed: " + pc.getId(), failure);
			SC_SystemMessage.send(pc, "아인하사드 축복 사용을 처리하지 못했습니다.");
		}
	}

	public static boolean useGemCase(User pc, CItem item, int itemId) {
		return AinBlessingGemConsumables.useGemCase(pc, item, itemId);
	}

	private static boolean atMaximum(Connection con, String login) throws SQLException {
		try (PreparedStatement ps = con.prepareStatement(
				"SELECT bless_of_ain FROM accounts WHERE login=? FOR UPDATE")) {
			ps.setString(1, login);
			try (ResultSet rows = ps.executeQuery()) {
				return rows.next() && rows.getInt(1) == MAX_BLESS && !rows.wasNull();
			}
		}
	}
}
