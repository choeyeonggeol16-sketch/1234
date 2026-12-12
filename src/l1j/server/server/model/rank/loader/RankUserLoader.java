package l1j.server.server.model.rank.loader;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_TOP_RANKER_NOTI;
import java.util.logging.Logger;
import java.util.logging.Level;

public class RankUserLoader {
    private static volatile RankUserLoader _instance;
    public static RankUserLoader getInstance(){
        RankUserLoader current = _instance;
        if (current != null) return current;
        synchronized (RankUserLoader.class) {
            current = _instance;
            if (current == null) _instance = current = new RankUserLoader();
        }
        return current;
    }
    
    public void release() {
        if(_instance != null){
            _instance.dispose();
            _instance = null;
        }
    }
    
    public static synchronized void reload(){
        // A JDBC failure must not replace the live table with a partial result.
        final RankUserLoader next = new RankUserLoader();
        if (!next.loaded) return;
        _instance = next;
        // A player may have left through the previous table while the query was running.
        for (SC_TOP_RANKER_NOTI record : next._ranks.values()) {
            L1PcInstance pc = record.get_characterInstance();
            if (pc != null && pc.isLogoutStarted()) record.OnLogout(pc);
        }
    }

    private final ConcurrentHashMap<Integer, SC_TOP_RANKER_NOTI> _ranks = new ConcurrentHashMap<>();
    private final ArrayList<SC_TOP_RANKER_NOTI> _dummys = new ArrayList<>();
    private final boolean loaded;

    private RankUserLoader(){
        for (int i = RankLoadManager.MRK_SYS_TOTAL_RANGE; i > 0; --i)
            _dummys.add(SC_TOP_RANKER_NOTI.newDummyInstance());
        loaded = RequestLoadRanking();
    }

    // The account login key is unique. Preserve characters with no account row
    // as the former per-login ban lookup did. Never fetch unrelated account data.
    private boolean RequestLoadRanking() {
        final String sql = "SELECT c.objid, c.Exp, c.char_name, c.Class, c.level FROM characters c "
                + "WHERE c.level>=? AND c.Banned=0 AND COALESCE(c.AccessLevel,0)<>? "
                + "AND NOT EXISTS (SELECT 1 FROM accounts a WHERE a.login=c.account_name AND a.Banned<>0)";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, RankLoadManager.MRK_SYS_MINLEVEL);
            ps.setInt(2, Config.GMCODE);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) put(SC_TOP_RANKER_NOTI.newInstance(rs));
            }
            return true;
        } catch (SQLException | RuntimeException failure) {
            _ranks.clear();
            Logger.getLogger(RankUserLoader.class.getName()).log(Level.SEVERE, "Rank load failed", failure);
            return false;
        }
    }

    public SC_TOP_RANKER_NOTI create_user_information(L1PcInstance pc){
        SC_TOP_RANKER_NOTI noti = SC_TOP_RANKER_NOTI.newInstance(pc);
        SC_TOP_RANKER_NOTI existing = _ranks.putIfAbsent(pc.getId(), noti);
        if (existing != null) {
            existing.set_characterInstance(pc);
            return existing;
        }
        // Logout may have looked up the ID before the first insertion.
        if (pc.isLogoutStarted()) noti.OnLogout(pc);
        return noti;
    }
    
    public void onUser(L1PcInstance pc){
        if(pc == null || pc.isGm() || pc.isLogoutStarted()){
            return;
        }
        
        SC_TOP_RANKER_NOTI noti = get(pc.getId());
    //    System.out.println("[Rank] onUser " + pc.getName());
        if(noti == null){
            if(pc.getLevel() < RankLoadManager.MRK_SYS_MINLEVEL)
                return;
            
            noti = create_user_information(pc);

        }else{
            noti.set_characterInstance(pc);
        }
        if (noti.get_characterInstance() != pc) return;
        if (!noti.isInRank()) {
            noti.updatePlace();
            noti.updateAlmost();
        }
        noti.syncBuff();
        if(!noti.get_class_ranker().get_name().equalsIgnoreCase(pc.getName()))
            noti.get_class_ranker().set_name(pc.getName());
        if(!noti.get_total_ranker().get_name().equalsIgnoreCase(pc.getName()))
            noti.get_total_ranker().set_name(pc.getName());
    }
    
    public void offUser(L1PcInstance pc){
        if (pc == null) return;
        try {
            if (!pc.isGm()) pc.getInventory().DeleteAllItemsByClassID(RankLoadManager.MRK_TOPPROTECTION_ID);
        } finally {
            SC_TOP_RANKER_NOTI noti = get(pc.getId());
            if (noti != null) noti.OnLogout(pc);
        }
    }
    
    public void banUser(L1PcInstance pc){
        if(pc == null || pc.isGm())
            return;
        pc.getInventory().DeleteAllItemsByClassID(RankLoadManager.MRK_TOPPROTECTION_ID);
        SC_TOP_RANKER_NOTI noti = remove(pc.getId());
        
        if(noti != null)
            noti.set_characterInstance(null);
    }
    
    public void removeUser(L1PcInstance pc){
        if(pc == null || pc.isGm())
            return;
        
        pc.getInventory().DeleteAllItemsByClassID(RankLoadManager.MRK_TOPPROTECTION_ID);
        remove(pc.getId());
    
    }

    public void offBuff(){
        CWorldWork.execute(new Runnable(){
            @Override
            public void run(){
                try{
                    createStream()
                    .filter((SC_TOP_RANKER_NOTI noti) -> noti.get_characterInstance() != null)
                    .forEach((SC_TOP_RANKER_NOTI noti) ->{
                        try{
                            noti.offBuff();
                        }catch(Exception e){
                            e.printStackTrace();
                        }
                    });
                }catch(Exception e){
                    e.printStackTrace();
                }
            }
        });
    }
    
    public Stream<SC_TOP_RANKER_NOTI> createStream(){
        return _ranks.values().size() >= 1024 ? _ranks.values().parallelStream() : _ranks.values().stream();
    }
    
    public SC_TOP_RANKER_NOTI get(int id){
        return _ranks.get(id);
    }
    
    public void put(SC_TOP_RANKER_NOTI rnk){
        _ranks.put(rnk.get_objectId(), rnk);
    }
    
    public SC_TOP_RANKER_NOTI remove(int id){
        return _ranks.remove(id);
    }
    
    public SC_TOP_RANKER_NOTI remove(L1PcInstance pc){
        return _ranks.remove(pc.getId());
    }
    
    public SC_TOP_RANKER_NOTI remove(SC_TOP_RANKER_NOTI rnk){
        return _ranks.remove(rnk.get_objectId());
    }
    
    public ArrayList<SC_TOP_RANKER_NOTI> createSortSnapshot(){
        ArrayList<SC_TOP_RANKER_NOTI> rankers = createSnapshot();
        if(rankers != null){
            rankers.addAll(_dummys);
            // Comparing live EXP while a player earns it violates TimSort's contract.
            for (SC_TOP_RANKER_NOTI entry : rankers) entry.CaptureRankExp();
            rankers.sort(SC_TOP_RANKER_NOTI::CompareRankExp);
        }
        return rankers;
    }
    
    public ArrayList<SC_TOP_RANKER_NOTI> createSnapshot(){
        return _ranks.size() <= 0 ? null : new ArrayList<SC_TOP_RANKER_NOTI>(_ranks.values());		
    }
    
    public boolean isRankPoly(L1PcInstance pc){
        SC_TOP_RANKER_NOTI noti = get(pc.getId());
        if(noti == null)
            return false;
        
        return noti.isInRank() && (noti.get_total_ranker().get_rating() > 0
                || noti.get_class_ranker().get_rank() <= Math.min(3, RankLoadManager.MRK_SYS_CLASS_RANGE));
    }
    
    public int getRankLevel(L1PcInstance pc){
        SC_TOP_RANKER_NOTI noti = get(pc.getId());
        return noti == null ? 0 :noti.get_total_ranker().get_rating();
    }
    
    public SC_TOP_RANKER_NOTI getRankNoti(L1PcInstance pc){
        SC_TOP_RANKER_NOTI noti = get(pc.getId());
        return noti;
    }
    
    public void dispose(){
        _ranks.clear();
    }
}
