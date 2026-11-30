package l1j.server.server.model.monsterbook;

import java.util.ArrayList;
import java.util.Calendar;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.UserMonsterBook;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;

public class WeeklyMonsterBookDeckDB {
	private static volatile WeeklyMonsterBookDeckDB _instance;
    public static WeeklyMonsterBookDeckDB getInstance(){
        WeeklyMonsterBookDeckDB db = _instance;
        if (db != null) return db;
        synchronized (WeeklyMonsterBookDeckDB.class) {
            if (_instance == null) _instance = new WeeklyMonsterBookDeckDB();
            return _instance;
        }
    }

    public static synchronized void reload(){
        _instance = new WeeklyMonsterBookDeckDB();
    }

    public static synchronized void release(){
        _instance = null;
    }

	private volatile ArrayList<MonsterBookV2Info.DeckT> _decks;
	private WeeklyMonsterBookDeckDB(){
		_decks = loadDecks();
	}
	
    public record WeekGeneration(long version, ArrayList<MonsterBookV2Info.DeckT> decks) {}

    public static synchronized WeekGeneration GetWeekGeneration() {
        final Calendar date = MonsterBookManager.BQS_UPDATE_CALENDAR;
        return date == null ? null : new WeekGeneration(date.getTimeInMillis(), getInstance()._decks);
    }

    static synchronized void PublishWeek(Calendar date, ArrayList<MonsterBookV2Info.DeckT> decks) {
        getInstance()._decks = decks;
        MonsterBookManager.BQS_UPDATE_CALENDAR = date;
    }

    public int notifyUpdated() { return notifyUpdated(true); }

    public int notifyUpdated(boolean force) {
        final String message = "주간퀘스트가 갱신되었습니다.";
        int amount = 0;
        // The global date/deck pair is committed and published before any
        // user book is entered. One failing session must not skip later users.
        try (var shared = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_SystemMessage.nativeWriter(message), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance pc : CWorld.getInstance().getAllPlayers()) {
                if (pc == null) continue;
                try {
                    final UserMonsterBook book = pc.GetMonsterBook();
                    if (book == null || !book.RefreshWeeklyDecks(pc, force)) continue;
                    amount++;
                    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared, pc);
                } catch (RuntimeException failure) {
                    DatabaseFactory.logOperationFailure(WeeklyMonsterBookDeckDB.class, "notifyUpdated", failure);
                }
            }
        } catch (RuntimeException failure) {
            DatabaseFactory.logOperationFailure(WeeklyMonsterBookDeckDB.class, "notifyUpdated", failure);
        }
        return amount;
    }

	public ArrayList<MonsterBookV2Info.DeckT> createDecks(){
		ArrayList<MonsterBookV2Info.DeckT> decks = createEmptyDecks();
		for(int i=0; i<MonsterBookManager.BQS_WQ_HEIGHT; ++i)
			decks.add(MonsterBookV2Info.DeckT.newInstance(i));
		return decks;
	}
	
	private ArrayList<MonsterBookV2Info.DeckT> createEmptyDecks(){
		return new ArrayList<MonsterBookV2Info.DeckT>(MonsterBookManager.BQS_WQ_HEIGHT);
	}
	
    /** Use the caller's date transaction. No separate connection/COMMIT. */
    static void StoreDecks(Connection con, ArrayList<MonsterBookV2Info.DeckT> decks) throws SQLException {
        try (var ps = con.prepareStatement("insert into tb_mbook_wq_decks set difficulty=?, col1=?, col2=?, col3=? on duplicate key update col1=?, col2=?, col3=?")) {
            for (int i = 0, n = decks.size(); i < n; i++) {
                final var deck = decks.get(i);
                if (deck == null || deck.get_cards() == null || deck.get_cards().size() != 3)
                    throw new SQLException("Invalid weekly monster book deck width");
                ps.setInt(1, i);
                for (int j = 0; j < 3; j++) {
                    final int id = deck.get_card(j).get_criteria_id();
                    ps.setInt(j + 2, id);
                    ps.setInt(j + 5, id);
                }
                ps.addBatch();
            }
            final int[] counts = ps.executeBatch();
            if (counts.length != decks.size()) throw new SQLException("Incomplete weekly monster book batch");
            for (int count : counts)
                if (count == Statement.EXECUTE_FAILED) throw new SQLException("Weekly monster book deck write failed");
        }
        try (var ps = con.prepareStatement("DELETE FROM tb_mbook_wq_decks WHERE difficulty>=?")) {
            ps.setInt(1, decks.size());
            ps.executeUpdate();
        }
    }

	public ArrayList<MonsterBookV2Info.DeckT> loadDecks(){
		ArrayList<MonsterBookV2Info.DeckT> decks = createEmptyDecks();
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("select * from tb_mbook_wq_decks order by difficulty asc");
				var rs = statement.executeQuery()) {
			while(rs.next())
				decks.add(MonsterBookV2Info.DeckT.newInstance(rs));
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookDeckDB.class, "loadDecks", failure);
            throw new IllegalStateException("Monster book definition load failed; previous generation retained", failure);
		}
		for (int i = 0, n = decks.size(); i < n; i++) {
			MonsterBookV2Info.DeckT deck = decks.get(i);
			if (deck != null) deck.alignWireIndices(i);
		}
		return decks;
	}
	
	public ArrayList<MonsterBookV2Info.DeckT> getDecks(){
		return _decks;
	}
	
	public MonsterBookV2Info.DeckT.CardT findDeck(int deck_index, int card_index){
		return _decks.get(deck_index).get_card(card_index);
	}
	
	public void dispose(){
		if(_decks != null){
			for(MonsterBookV2Info.DeckT deck : _decks)
				deck.dispose();
			_decks.clear();
			_decks = null;
		}
	}
}
