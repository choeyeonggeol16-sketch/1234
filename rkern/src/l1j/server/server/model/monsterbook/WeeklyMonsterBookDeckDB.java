package l1j.server.server.model.monsterbook;

import java.util.ArrayList;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.monsterbook.UserMonsterBook;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.packets.Protocol.MainServer.Proto.MonsterBook.MonsterBookV2Info;

public class WeeklyMonsterBookDeckDB {
	private static volatile WeeklyMonsterBookDeckDB _instance;
	public static synchronized WeeklyMonsterBookDeckDB getInstance(){
		if(_instance == null)
			_instance = new WeeklyMonsterBookDeckDB();
		return _instance;
	}
	
    public static synchronized void reload(){
        _instance = new WeeklyMonsterBookDeckDB();
    }

    public static synchronized void release(){
        _instance = null;
    }

	public static void truncate(){
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var statement = connection.prepareStatement("truncate table tb_mbook_wq_decks")) {
			statement.executeUpdate();
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookDeckDB.class, "truncate", failure);
		}
	}
	
	private volatile ArrayList<MonsterBookV2Info.DeckT> _decks;
	private WeeklyMonsterBookDeckDB(){
		_decks = loadDecks();
	}
	
    public synchronized void updateDecks(){
        _decks = createDecks();
        storeDecks();
        // Published deck templates remain readable during login/weekly rollover.
        notifyUpdated();
    }

	public int notifyUpdated(){
		String message = "주간퀘스트가 갱신되었습니다.";
		int amount = 0;
		try{
			try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
       SC_SystemMessage.nativeWriter(message),Integer.MIN_VALUE,Integer.MAX_VALUE)) {
for(L1PcInstance pc : CWorld.getInstance().getAllPlayers()){
				if(pc == null)
					continue;
				
				UserMonsterBook bqs = pc.GetMonsterBook();
				if(bqs == null)
					continue;
				
				++amount;
				bqs
				.set_decks_version(0L)
				.realloc_decks(pc)
				.send_decks_noti(pc);
				l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
			}
}
		}catch(Exception e){
			e.printStackTrace();
		}
//		finally{
//			message.clear();
//		}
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
	
	public void storeDecks(){
		try {
			DatabaseFactory.executeBatch("insert into tb_mbook_wq_decks set difficulty=?, col1=?, col2=?, col3=? on duplicate key update col1=?, col2=?, col3=?", MonsterBookManager.BQS_WQ_HEIGHT, (pstm, callNumber) -> {
				int idx = 0;
				pstm.setInt(++idx, callNumber);
				MonsterBookV2Info.DeckT deck = _decks.get(callNumber);
				for(MonsterBookV2Info.DeckT.CardT card : deck.get_cards())
					pstm.setInt(++idx, card.get_criteria_id());
				for(MonsterBookV2Info.DeckT.CardT card : deck.get_cards())
					pstm.setInt(++idx, card.get_criteria_id());
			});
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(WeeklyMonsterBookDeckDB.class, "storeDecks", failure);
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
