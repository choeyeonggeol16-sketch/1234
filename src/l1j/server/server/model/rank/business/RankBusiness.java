package l1j.server.server.model.rank.business;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import l1j.server.Config;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.gametime.CDateTime;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.gametime.CTimeListener;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.rank.loader.RankLoadManager;
import l1j.server.server.model.rank.loader.RankUserLoader;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacketWriter;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MY_RANKING_ACK;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_TOP_RANKER_ACK;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_TOP_RANKER_NOTI;

/**
 * 랭킹 비즈니스 로직.
 */
public class RankBusiness implements CTimeListener{
    private static RankBusiness _instance;
    public static RankBusiness getInstance(){
        if(_instance == null)
            _instance = new RankBusiness();
        return _instance;
    }
    
    private int _accumulate_second;
    private volatile int _expendiant;
    /** Publish a complete set of native pages with the exact version used to encode it. */
    private record CUserRanking(long version, byte[][][] pages) {
        byte[][] GetRanking(int classId) {
            return classId >= 0 && classId < pages.length ? pages[classId] : null;
        }
    }

    private long _buildingVersion;
    private byte[] _nowNotServiceAck;
    private volatile CUserRanking _ranking = new CUserRanking(0L, new byte[9][2][]);
    private SC_TOP_RANKER_ACK[][] _rankInfos;
    private final AtomicBoolean _refreshRunning = new AtomicBoolean();
    private volatile boolean _refreshPending;
    private volatile long _refreshGeneration;
    private volatile SC_TOP_RANKER_NOTI _lastTopRanker;
    private volatile boolean _isrun;
    
    private RankBusiness(){
        _accumulate_second = 0;
        
        _nowNotServiceAck = new SC_TOP_RANKER_ACK()
                .resultCodeOnly(SC_TOP_RANKER_ACK.ResultCode.NOW_NOT_SERVICE.toInt())
                .encode();
        
        _rankInfos = new SC_TOP_RANKER_ACK[9][2];
        for(int i=8; i>=0; --i){
            _rankInfos[i][0] = SC_TOP_RANKER_ACK.newInstance(i, 2, 1);
            _rankInfos[i][1] = SC_TOP_RANKER_ACK.newInstance(i, 2, 2);
        }
    }
    
    /** One-off ranking refreshes: no permanently parked instant-pool worker. */
    public synchronized void run(){
        if (_isrun) {
            requestRefresh();
            return;
        }
        _accumulate_second = 0;
        _refreshGeneration++;
        _isrun = true;
        CGameTime.addRealListener(this, Calendar.SECOND);
        requestRefresh();
    }

    public synchronized void dispose(){
        if (!_isrun) return;
        _isrun = false;
        _refreshPending = false;
        _refreshGeneration++;
        CGameTime.removeRealListener(this, Calendar.SECOND);
    }


    @Override
    public void onSecondChanged(CDateTime time) {
        if (!_isrun) return;
        if (++_accumulate_second >= RankLoadManager.MRK_SYS_UPDATE_CLOCK) {
            _accumulate_second = 0;
            requestRefresh();
            if (Config.멘트온오프) {
                CWorld.getInstance().broadcastServerMessage(Config.랭킹멘트);
            }
        } else if (_refreshPending) {
            // A rejected admission is retried by the existing clock, not inline.
            trySubmitRefresh();
        }
    }

    public void on_update(){
        _accumulate_second = 0;
        requestRefresh();
    }

    private void requestRefresh() {
        if (!_isrun) return;
        _refreshPending = true;
        trySubmitRefresh();
    }

    private void trySubmitRefresh() {
        if (!_isrun || !_refreshPending || !_refreshRunning.compareAndSet(false, true)) return;
        final long generation = _refreshGeneration;
        try {
            CWorldWork.execute(() -> {
                try {
                    if (!_isrun || _refreshGeneration != generation || !_refreshPending) return;
                    _refreshPending = false;
                    initializeRankerInfo();
                    doUpdateRank();
                    makeStream();
                } catch (Throwable failure) {
                    ITEM_LOG.log(Level.SEVERE, "Rank refresh failed", failure);
                } finally {
                    _refreshRunning.set(false);
                    // A refresh requested while one was executing stays pending
                    // and is admitted on the next clock tick. Never spin on rejection.
                }
            });
        } catch (RejectedExecutionException rejected) {
            _refreshRunning.set(false);
            // _refreshPending stays set. No ranking work runs on an IO/owner thread.
        }
    }

    private void initializeRankerInfo(){
        _buildingVersion = Math.max(_ranking.version() + 1L, System.currentTimeMillis());
        for(int i=8; i>=0; --i){
            _rankInfos[i][0].clearRankers();
            _rankInfos[i][0].set_version(_buildingVersion);
            _rankInfos[i][1].clearRankers();
            _rankInfos[i][1].set_version(_buildingVersion);
        }
    }
    
    private void makeStream(){
        if(!RankLoadManager.MRK_SYS_ISON)
            return;
        
        byte[][][] acks = new byte[9][2][];
        for(int i=8; i>=0; --i){
            int totalPage = 1;
            if(_rankInfos[i][1].hasRankers()){
                totalPage = 2;
                _rankInfos[i][1].set_current_page(2);
                _rankInfos[i][1].set_total_page(2);
                acks[i][1] = _rankInfos[i][1].encode();
            }
            if(_rankInfos[i][0].hasRankers()){
                _rankInfos[i][0].set_current_page(1);
                _rankInfos[i][0].set_total_page(totalPage);
                acks[i][0] = _rankInfos[i][0].encode();
            }
        }
        _ranking = new CUserRanking(_buildingVersion, acks);
    }
    
    private void doUpdateRank(){
        ArrayList<SC_TOP_RANKER_NOTI> rankers = RankUserLoader.getInstance().createSortSnapshot();
        if (rankers == null) {
            _lastTopRanker = null;
            _expendiant = 0;
            return;
        }
        SC_TOP_RANKER_NOTI top = null;
        int potionExp = 0;
        
        int[] currentPlace = new int[]{1,1,1,1,1,1,1,1,1};
        SC_TOP_RANKER_NOTI[] prevRankers = new SC_TOP_RANKER_NOTI[9];
        
        try{
            int size = rankers.size();
            for(int i=0; i<size; ++i){
                SC_TOP_RANKER_NOTI rnk = rankers.get(i);
                int class_id = rnk.get_class();
                int current_class_place = currentPlace[class_id];
                int current_total_place = currentPlace[8];
                if(!rnk.isInRank()){
                    rnk.updatePlace();
                    rnk.updateAlmost();
                }else{
                    rnk.updatePlace(current_class_place, current_total_place);
                    rnk.updateRating(current_class_place, current_total_place);
                    SC_TOP_RANKER_NOTI prev_class = prevRankers[class_id];
                    SC_TOP_RANKER_NOTI prev_total = prevRankers[8];
                    rnk.updateAlmost(prev_class, prev_total);
                    if(current_class_place <= RankLoadManager.MRK_SYS_CLASS_RANGE){
                        _rankInfos[class_id][current_class_place > 100 ? 1 : 0].add_rankers(rnk.get_class_ranker());
                        prevRankers[class_id] = rnk;
                        currentPlace[class_id] = ++current_class_place;
                    }
                    
                    if(current_total_place <= RankLoadManager.MRK_SYS_TOTAL_RANGE){
                        if(current_total_place == 1)
                            top = rnk;
                        
                        _rankInfos[8][current_total_place > 100 ? 1 : 0].add_rankers(rnk.get_total_ranker());
                        prevRankers[8] = rnk;
                        
                        if(current_total_place == RankLoadManager.MRK_SYS_RANK_POTION - 1) 
                            potionExp = rnk.get_exp();
                        currentPlace[8] = ++current_total_place;
                    }
                }
                rnk.buff();
            }
            _lastTopRanker = top;
            _expendiant = potionExp;
        } finally {
            rankers.clear();
        }
    }
    
    public int getExpendiant(){
        return _expendiant;
    }

    private static final Logger ITEM_LOG = Logger.getLogger(RankBusiness.class.getName());

    /** The rank reward and its consumable must survive or roll back together. */
    public void onExpendiantItem(L1PcInstance pc, L1ItemInstance input) {
        if (pc == null || input == null || input.getItemId() != 5990
                || pc.getInventory().GetByServerID(input.getId()) != input) return;
        if (_expendiant <= 0 || !RankLoadManager.MRK_SYS_ISON) {
            pc.sendPackets("운영자에 의해 랭킹 시스템이 중단되어 있는 상태입니다.");
            return;
        }
        if (pc.isGm()) {
            pc.sendPackets("GM은 해당 아이템을 사용할 수 없습니다.");
            return;
        }
        SC_TOP_RANKER_NOTI noti = RankUserLoader.getInstance().get(pc.getId());
        if (noti == null) noti = RankUserLoader.getInstance().create_user_information(pc);
        else if (noti.get_total_ranker().get_rank() <= RankLoadManager.MRK_SYS_RANK_POTION) {
            pc.sendPackets("진입하려는 랭킹보다 현재 랭킹이 높습니다.");
            return;
        }
        final int beforeExp = pc.getExp();
        final int level = pc.getLevel();
        final int rankExp = _expendiant;
        final int afterExp = (int) Math.min((long) ExpTable.MAX_EXP, (long) rankExp + 5L);
        if (afterExp <= beforeExp || level <= 0 || level >= ExpTable.MAX_LEVEL) return;
        try {
            // Serialize the character save ahead of the item+EXP receipt.
            CacheD.getInstance().saveCharacter(new CharacterSnapshot(pc));
            try (L1InventoryTransaction tx = L1InventoryTransaction.begin(pc, input.getId())) {
                if (!tx.debit(input, 1)) return;
                tx.requireTables("characters");
                tx.sql(con -> {
                    try (PreparedStatement update = con.prepareStatement(
                            "UPDATE characters SET Exp=? WHERE objid=? AND level=? AND Exp=?")) {
                        update.setInt(1, afterExp);
                        update.setInt(2, pc.getId());
                        update.setInt(3, level);
                        update.setInt(4, beforeExp);
                        if (update.executeUpdate() != 1)
                            throw new SQLException("Rank EXP preimage changed: " + pc.getId());
                    }
                });
                tx.onFailure(() -> SC_SystemMessage.send(pc, "랭킹 경험치 물약 저장에 실패했습니다."));
                tx.commitAfterInventoryRelease(() -> {
                    if (pc.getExp() != beforeExp || pc.getLevel() != level)
                        throw new IllegalStateException("Rank EXP live preimage changed");
                    pc.setExp(afterExp);
                    pc.sendPackets(String.format("%s님의 경험치가 랭킹 %d위의 경험치로 재조정 됩니다.",
                            pc.getName(), RankLoadManager.MRK_SYS_RANK_POTION));
                });
            }
        } catch (RuntimeException failure) {
            ITEM_LOG.log(Level.WARNING, "Rank potion prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "랭킹 경험치 물약을 처리하지 못했습니다.");
        }
    }

    public boolean onExpendiant(L1PcInstance pc){
        try{
            if(pc == null)
                return false;
            
            if(_expendiant <= 0 || !RankLoadManager.MRK_SYS_ISON){
                pc.sendPackets("운영자에 의해 랭킹 시스템이 중단되어 있는 상태입니다.");
                return false;
            }
            
            if(pc.isGm()){
                pc.sendPackets("GM은 해당 아이템을 사용할 수 없습니다.");
                return false;
            }
            
            SC_TOP_RANKER_NOTI noti = RankUserLoader.getInstance().get(pc.getId());
            if(noti == null){
                noti = RankUserLoader.getInstance().create_user_information(pc);
            }else{
                if(noti.get_total_ranker().get_rank() <= RankLoadManager.MRK_SYS_RANK_POTION){
                    pc.sendPackets("진입하려는 랭킹보다 현재 랭킹이 높습니다.");
                    return false;
                }
            }
            
            pc.setExp((int)(_expendiant + 5));
            pc.sendPackets(String.format("%s님의 경험치가 랭킹 %d위의 경험치로 재조정 됩니다.", pc.getName(), RankLoadManager.MRK_SYS_RANK_POTION));
            return true;
        }catch(Exception e){
            e.printStackTrace();
            pc.sendPackets("운영자에 의해 랭킹 시스템이 중단되어 있는 상태입니다.");
            return false;
        }
    }
    
    public void noti(CUserSocket clnt, int objid){
        SC_TOP_RANKER_NOTI noti = RankUserLoader.getInstance().get(objid);
        if(noti != null) {
            clnt.sendPacket(noti);
        }
    }
    
    public void ack_private_version(L1PcInstance pc, long version){
        final long current = _ranking.version();
        if(!RankLoadManager.MRK_SYS_ISON){
            SC_MY_RANKING_ACK.send_not_service(pc);
        }else if(current == version){
            SC_MY_RANKING_ACK.send(pc);
        }else{
            SC_TOP_RANKER_NOTI noti = RankUserLoader.getInstance().getRankNoti(pc);
            if(noti != null){
                SC_MY_RANKING_ACK.send(pc, noti, current);
            }
        }
    }
    
    public void ack(L1PcInstance pc, int classId, long version){
        final CUserRanking published = _ranking;
        if (!RankLoadManager.MRK_SYS_ISON) {
            Proto.sendRaw(pc, _nowNotServiceAck);
            return;
        }
        if (version == published.version()) {
            SC_TOP_RANKER_ACK.sendNoChange(pc, version);
            return;
        }
        final byte[][] streams = published.GetRanking(classId);
        if (streams == null) {
            Proto.sendRaw(pc, _nowNotServiceAck);
            return;
        }
        int sending = 0;
        for(int i=0; i<streams.length; ++i){
            byte[] data = streams[i];
            if(data != null){
                l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, data);
                ++sending;
            }
        }
        if(sending == 0) {
            l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, _nowNotServiceAck);
        }
    }
    
    public SC_TOP_RANKER_NOTI getLastTopRanker(){
        return _lastTopRanker;
    }
}