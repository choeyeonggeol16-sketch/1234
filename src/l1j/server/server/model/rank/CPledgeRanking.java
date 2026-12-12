package l1j.server.server.model.rank;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.storage.CacheD;

public class CPledgeRanking  {
	
	private static final Logger _log = Logger.getLogger(CPledgeRanking.class.getName());

	private static CPledgeRanking _instance = new CPledgeRanking();

	public static CPledgeRanking getInstance() {
		return _instance;
	}

    private static final String EVENT_ID = "clan-ranking";
    private static final long HOUR = 3_600_000L;
    private final AtomicBoolean updateQueued = new AtomicBoolean();
    private volatile long updatedHour = Long.MIN_VALUE;
    private volatile RankData[] rankings = new RankData[0];

    public void start() {
        CEventManager.getInstance().Reload(new CEvent(EVENT_ID, CEvent.Type.ET_MAINTENANCE, true) {
            @Override protected long DoTickAction(long now) {
                final long hour = Math.floorDiv(now, HOUR);
                if (hour <= updatedHour) return (hour + 1) * HOUR;
                submitUpdate(hour);
                // Wait for a positive SQL confirmation before retiring this due hour.
                return now + 60_000L;
            }
        });
    }

    private void submitUpdate(long hour) {
        if (!updateQueued.compareAndSet(false, true)) return;
        try {
            CacheD.getInstance().submitDbJob(() -> {
                try {
                    if (CEventManager.getInstance().GetEvent(EVENT_ID) != null && clanchange())
                        updatedHour = Math.max(updatedHour, hour);
                } finally {
                    updateQueued.set(false);
                }
            });
        } catch (RejectedExecutionException failure) {
            updateQueued.set(false);
            _log.log(Level.WARNING, "Clan ranking update rejected", failure);
        }
    }

	public void gmcommand() {
		try {
			clanchange();	
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
    private synchronized boolean clanchange() {
        final var previous = new HashMap<String, Integer>();
        for (RankData entry : rankings) previous.put(entry.getClanName(), entry.getCurrentR());
        final var next = new java.util.ArrayList<RankData>();
        try (var con = DatabaseFactory.getInstance().getConnection();
                var query = con.prepareStatement("SELECT clan_id, clan_name, ranktime, rankdate "
                        + "FROM clan_data WHERE ranktime > 0 ORDER BY ranktime, clan_id LIMIT 200");
                var rows = query.executeQuery()) {
            while (rows.next()) {
                final String name = rows.getString("clan_name");
                next.add(new RankData(next.size() + 1, previous.getOrDefault(name, 0), rows.getInt("clan_id"),
                        name, rows.getInt("ranktime"), rows.getTimestamp("rankdate")));
            }
            rankings = next.toArray(RankData[]::new);
            return true;
        } catch (Exception failure) {
            _log.log(Level.WARNING, "Clan ranking load failed", failure);
            return false;
        }
    }

    public RankData[] getRankerDatas() { return rankings.clone(); }

    public RankData getClanRankerData(String name) {
        for (RankData entry : rankings) {
            if (entry.getClanName().equals(name)) return entry;
        }
        return null;
    }

	public class RankData {
		private int _currentR;
		private int _pastR;
		private int _clanid;
		private String _clanname;
		private int _comtime;
		private Timestamp _date;

		public int getCurrentR() {
			return _currentR;
		}

		public int getPastR() {
			return _pastR;
		}

		public int getClanid() {
			return _clanid;
		}

		public String getClanName() {
			return _clanname;
		}

		public int getComTime() {
			return _comtime;
		}

		public Timestamp getDate() {
			return _date;
		}
		
		public RankData(int currentRank, int pastRank, int clanId, String clanName, int tiMe, Timestamp daTa) {
			_currentR = currentRank;
			_pastR = pastRank == 0 ? currentRank : pastRank;
			_clanid = clanId;
			_clanname = clanName;
			_comtime = tiMe;
			_date = daTa;		
		}
	}
}
