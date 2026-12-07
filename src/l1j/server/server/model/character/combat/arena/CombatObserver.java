package l1j.server.server.model.character.combat.arena;

import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.instance.CInstanceEvents;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.combat.arena.loader.CombatLoadManager;
import l1j.server.server.model.character.combat.arena.loader.CombatTrapsLoader;
import l1j.server.server.model.character.combat.statistics.shared.TeamKda;
import l1j.server.server.model.character.combat.statistics.shared.UserKda;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.item.reward.AbstractReward;
import l1j.server.server.model.network.packethelper.PacketFactory;
import l1j.server.server.model.world.trap.AbstractTrap;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_BOX_ATTR_CHANGE_NOTI_PACKET;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_NOTIFICATION_MESSAGE;
import l1j.server.server.shared.EPcStatus;
import l1j.server.server.shared.EStatus;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.shared.Party;
import l1j.server.server.shared.geometry.GameRectangle;
import l1j.server.server.shared.listener.SimpleListener;
import l1j.server.server.shared.observer.AbstractCopyMapObserver;
import l1j.server.server.shared.observer.CopyMapObservable;

/**
 * CombatObserver — 전투 필드 옵저버.
 * [전환 상태] SC_BOX_ATTR_CHANGE_NOTI_PACKET / SC_NOTIFICATION_MESSAGE 전부 신버전 패킷 사용 완료.
 */
public abstract class CombatObserver extends AbstractCopyMapObserver implements Runnable{
    public final static int REWARDS_INDEX_WINNER_KEEP = 0;
    public final static int REWARDS_INDEX_WINNER_DEAD = 1;
    public final static int REWARDS_INDEX_LOSER_KEEP = 2;
    public final static int REWARDS_INDEX_LOSER_DEAD = 3;
    
    public static CombatObserver execute(CombatObserver observer){
        try {
            return observer.initialize().execute_combat();
        } catch (RuntimeException | Error failure) {
            observer.closeCopyMap();
            throw failure;
        }
    }
    
    protected Lock _lock;
    protected long _start_sec;
    protected LinkedList<SimpleListener> _quit_listener;	
    protected CombatInformation _combat_info;
        
    protected AbstractReward[][] _rewards;	

    protected int _team_size;
    protected LinkedList<Integer> _team_q;
    protected CParty[]	_parties;
    protected volatile EStatus _status;
    private CServerTimer readyTimer;
    private CServerTimer finishTimer;
    private volatile boolean disposalStarted;
    protected AtomicInteger _team_id;
    protected byte[][] _box_attr;
    protected byte[][][][] _team_box_attr;
        
    protected int _remain_knock;
    protected TeamKda[] _team_kda;
    protected HashMap<Integer, UserKda> _user_kda_dictionary;	
    
    @Override
    public String toString(){
        StringBuilder sb = new StringBuilder(256);
        sb.append("[ID:").append(_combat_info.get_combat_id()).append("(").append(_combat_info.get_game_type().to_kr_desc()).append(")");
        sb.append("맵").append(_copyMapId).append(",상태:").append(_status.name());
        Calendar cal = CGameTime.getRealTimeCalendar();
        cal.setTimeInMillis(_start_sec * 1000L);
        sb.append(",시작시간:").append(cal.get(Calendar.HOUR_OF_DAY)).append(":").append(cal.get(Calendar.MINUTE)).append(":").append(cal.get(Calendar.SECOND));
        return sb.toString();
    }
    
    protected CombatObserver(){
        _status = EStatus.CLOSED;
        _team_id = new AtomicInteger(0);
        _team_size = 2;
        _team_q = new LinkedList<Integer>();
        _lock = new ReentrantLock();
    }
    public int next_team_id(){
        return _team_q.get(_team_id.getAndIncrement() % _team_q.size());
    }
    public boolean is_closed(){
        return _status.equals(EStatus.CLOSED);
    }
    public boolean is_ready(){
        return _status.equals(EStatus.READY);
    }
    public boolean is_running(){
        return _status.equals(EStatus.RUNNING);
    }
    public boolean is_disposing(){
        return _status.equals(EStatus.DISPOSING);
    }
    public CombatObserver set_status(EStatus status){
        _status = status;
        return this;
    }
    public EStatus get_status(){
        return _status;
    }
    public CombatObserver set_combat_info(CombatInformation combat_info){
        _combat_info = combat_info;
        return this;
    }
    public CombatInformation get_combat_info(){
        return _combat_info;
    }
    public CombatObserver set_rewards(AbstractReward[][] rewards){
        _rewards = rewards;
        return this;
    }
    public AbstractReward[][] get_rewards(){
        return _rewards;
    }
    
    public CombatObserver add_quit_listener(SimpleListener dispose_listener){
        if(_quit_listener == null)
            _quit_listener = new LinkedList<SimpleListener>();
        _quit_listener.add(dispose_listener);
        return this;
    }
    protected CombatObserver initialize(){
        return initialize_users()
        .initialize_copymap()
        .initialize_box()
        .initialize_team_box();
    }
    protected CombatObserver initialize_users(){
        int size = _combat_info.team_informations_size();
        _team_size = 0;
        _team_kda = new TeamKda[size];
        _parties = new CParty[size];
        _user_kda_dictionary = new HashMap<Integer, UserKda>(size * _combat_info.get_team_max_player());
        for(int i=0; i<size; ++i){
            CombatTeamInformation tInfo = _combat_info.get_team_informations(i);
            if(tInfo == null || !tInfo.is_use()){
                continue;
            }
            ++_remain_knock;
            ++_team_size;
            _team_kda[i] = TeamKda.newInstance(i);
            _team_q.add(new Integer(i));
        }
        return this;
    }
    protected CombatObserver initialize_copymap(){
        if (CopyMapObservable.getInstance().register(_combat_info.get_rt_zone().mapId, this) == null)
            throw new IllegalStateException("No combat arena available");
        copyMap()
        .set_isEnabledDeathPenalty(false)
        .set_isEscapable(false)
        .set_isMarkable(false)
        .set_isRecallPets(false)
        .set_isRuler(false)
        .set_isTeleportable(false)
        .set_isUseResurrection(false);
        return this;
    }
    protected void dispose_users(){
        Collection<L1PcInstance> col = visibleZonePlayers();
        
        // The quit countdown is the same S_EVENT frame for every participant.
        // Keep the original map collection iteration order; serialize once.
        try {
            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(
                    col, b -> b.put((byte)l1j.server.server.Opcodes.S_EVENT)
                            .put((byte)0x47)
                            .putShort((short)CombatLoadManager.COMBAT_QUIT_DELAY_SECOND));
        } catch (RuntimeException sendFailure) {
            // Failure of a notification cannot cancel the delayed player
            // evacuation and instance disposal that follows this block.
            java.util.logging.Logger.getLogger(CombatObserver.class.getName()).log(
                    java.util.logging.Level.WARNING, "Combat quit notice failed; scheduling exit", sendFailure);
        }
        final TeamKda[] team_kda = _team_kda;
        final CParty[] parties	= _parties;
        CInstanceWork.scheduleRequired(new Runnable(){
            @Override
            public void run(){
                try{
                    Collection<L1PcInstance> col = visibleZonePlayers();
                    for(L1PcInstance pc : col){
                        if(pc == null || pc.getNetConnection() == null)
                            continue;
                        
                        leave(pc);
                        int team_id = pc.get_current_combat_team_id();
                        if(team_id < 0)
                            continue;
                        
                        CParty party = pc.getParty();
                        if(party != null)
                            party.leaveMember(pc);
                    }
                    for(int i=team_kda.length - 1; i>=0; --i)
                        team_kda[i] = null;
                    for(int i=parties.length - 1; i>=0; --i)
                        parties[i] = null;
                }catch(Exception e){
                    e.printStackTrace();
                }
            }
        }, CombatLoadManager.COMBAT_QUIT_DELAY_SECOND * 1000L);
        _team_kda = null;
        _parties = null;
        if(_team_q != null){
            _team_q.clear();
            _team_q = null;
        }
        if(_user_kda_dictionary != null){
            _user_kda_dictionary.clear();
            _user_kda_dictionary = null;
        }
    }
    

    protected CombatObserver initialize_box(){
        _box_attr = null;
        SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box[] boxes = _combat_info.create_line_box();
        int boxes_size = boxes.length;
        _box_attr = new byte[boxes_size][];
        for(int i=boxes_size - 1; i>=0; --i){
            SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box b = boxes[i];
            _box_attr[i] = SC_BOX_ATTR_CHANGE_NOTI_PACKET.createBox(_copyMapId, 
                    SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box.of(b.get_sx(), b.get_sy(), b.get_ex(), b.get_ey()), 1);
        }
        return this;
    }
    
    protected CombatObserver initialize_team_box(){
        _team_box_attr = null;
        int size = _combat_info.team_informations_size();
        _team_box_attr = new byte[size][2][4][];
        for(int i=size - 1; i>=0; --i){
            CombatTeamInformation tInfo = _combat_info.get_team_informations(i);
            if(tInfo == null || !tInfo.is_use())
                continue;
            
            SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box[] boxes = tInfo.create_line_boxes();
            int boxes_size = boxes.length;
            for(int b=boxes_size - 1; b>=0; --b){
                SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box bb = boxes[b];
                _team_box_attr[i][0][b] = SC_BOX_ATTR_CHANGE_NOTI_PACKET.createBox(_copyMapId, 
                        SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box.of(bb.get_sx(), bb.get_sy(), bb.get_ex(), bb.get_ey()), 1);
                _team_box_attr[i][1][b] = SC_BOX_ATTR_CHANGE_NOTI_PACKET.createBox(_copyMapId, 
                        SC_BOX_ATTR_CHANGE_NOTI_PACKET.Box.of(
                                bb.get_sx(), bb.get_sy(), bb.get_ex(), bb.get_ey()), 0);
            }
        }
        return this;
    }
    
    public CombatObserver execute_combat(){
        if(is_closed()){
            _status = EStatus.READY;
            long ready_seconds = _combat_info.get_ready_seconds();
            
            _start_sec = (System.currentTimeMillis() / 1000L) + ready_seconds;
            readyTimer = CInstanceWork.scheduleRequired(this, ready_seconds * 1000L);
        }
        return this;
    }
    
    public void enter(L1PcInstance pc){
        if (pc != null && !enterZone(() -> enterParticipant(pc)))
            pc.sendPackets("입장 시간이 초과되었습니다.");
    }

    private void enterParticipant(L1PcInstance pc) {
        
        if(!is_ready()){
            pc.sendPackets("입장 시간이 초과되었습니다.");
            return;
        }
        
        if(!pc.is_world()){
            pc.sendPackets("현재 입장할 수 없는 상태입니다.");
            return;
        }
        
        int next_id = next_team_id();		
        CombatTeamInformation tInfo = _combat_info.get_team_informations(next_id);
        if(tInfo == null){
            pc.sendPackets("현재 입장할 수 없는 상태입니다.");
            return;
        }
        
        pc.delInvis();
        pc.set_is_non_action(true);
        pc.set_instance_status(EPcStatus.COMBAT_FIELD);
        pc.set_current_combat_id(_combat_info.get_combat_id());
        pc.set_current_combat_team_id(next_id);
        GameRectangle rt = tInfo.get_rt_position();
        pc.TeleportToLocation(rt.x, rt.y, _copyMapId, pc.getHeading(), 169, true, false);
        
        final int enter_team_id = next_id;
        CInstanceWork.scheduleRequired(new Runnable(){
            @Override
            public void run(){
                if (disposalStarted || pc.getMap() != copyMap()) return;
                PacketFactory.sendTime(pc, _start_sec - (System.currentTimeMillis() / 1000L));
                if(_box_attr != null){
                    for(byte[] data : _box_attr)
                        l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, data);
                }
                if(_team_box_attr != null && _team_box_attr[enter_team_id] != null
                        && _team_box_attr[enter_team_id][0] != null){
                    for(byte[] data : _team_box_attr[enter_team_id][0])
                        l1j.server.server.packets.Protocol.MainServer.Proto.Proto.sendRaw(pc, data);
                }
            }
        }, 800L);
    }
    
    private static byte[] encodeDelayNotice(String message, int duration) {
        return SC_NOTIFICATION_MESSAGE.encodeFields(SC_NOTIFICATION_MESSAGE.DisplayPosition.SCREEN_TOP.toInt(),
                message, CombatLoadManager.COMBAT_DELAY_MESSAGE_RGB.get_bytes(), duration, 0, false);
    }

    protected boolean validation_users(){
          Collection<L1PcInstance> col = visibleZonePlayers();
           if(col.size() < _team_size){
               String message = String.format("참가 인원이 부족하여 %s이(가) 종료되었습니다.", _combat_info.get_game_type().to_kr_desc());
               l1j.server.server.model.network.core.sc.packet.SC_SystemMessage.broadcast(message);
               byte[] stream = encodeDelayNotice(
                       String.format("%s\r\n%d초 후 마을로 이동합니다.", message, CombatLoadManager.COMBAT_QUIT_DELAY_SECOND),
                       CombatLoadManager.COMBAT_DELAY_MESSAGE_DURATION);
               
               final var sharedNotice = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(stream);
               try {
                   for(L1PcInstance pc : col){
                       if(pc == null || pc.getNetConnection() == null || !pc.getNetConnection().isConnected()) {
                           continue;
                       }
                       l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedNotice, pc);
                   }
                } finally {
                   l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(sharedNotice);
               }
               return false;
           }
           
           byte[] stream = encodeDelayNotice("팀 재조정 후 게임이 시작됩니다.", 5);
       
           int index = 0;
           int team_q_size = _team_q.size();
           
           final var sharedTeamFrames = _team_box_attr == null ? null :
                   new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer[_team_box_attr.length][];
           final var sharedNotice = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(stream);
               try {
           try {
           for(L1PcInstance pc : col){
               if(pc == null || pc.getNetConnection() == null || !pc.getNetConnection().isConnected() || !pc.is_combat_field())
                   continue;
               
               l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedNotice, pc);
            if(sharedTeamFrames != null && _team_box_attr[pc.get_current_combat_team_id()] != null){
                final int oldTeam = pc.get_current_combat_team_id();
                final byte[][] teamBoxes = _team_box_attr[oldTeam][1];
                if(teamBoxes != null){
                    var frames = sharedTeamFrames[oldTeam];
                    if(frames == null){
                        frames = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer[teamBoxes.length];
                        sharedTeamFrames[oldTeam] = frames; // keep partial frames visible to finally
                        for(int i = 0; i < frames.length; ++i)
                            frames[i] = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(teamBoxes[i]);
                    }
                    for(var frame : frames)
                        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(frame, pc);
                }
            }
            
            CParty party = pc.getParty();
            if(party != null){
                party.leaveMember(pc);
            }
            
            int team_id = _team_q.get(index % team_q_size);
            party = _parties[team_id];
            if(party == null){
                party = new Party();
                _parties[team_id] = party;
            }
            if (!party.tryAddMember(pc)) continue;
            
            CombatTeamInformation tInfo = _combat_info.get_team_informations(team_id);
            _user_kda_dictionary.put(pc.getId(), UserKda.newInstance(team_id, pc.getId(), pc.getName()));
            pc.set_current_combat_id(_combat_info.get_combat_id());
            pc.set_current_combat_team_id(team_id);
            pc.set_instance_status(EPcStatus.COMBAT_FIELD);
            pc.set_mark_status(tInfo.get_mark_id());
            pc.set_is_non_action(false);
            GameRectangle rt = tInfo.get_rt_position();
            pc.TeleportToLocation(rt.x, rt.y, _copyMapId, pc.getHeading(), 169, true, false);
            PacketFactory.sendTime(pc, _combat_info.get_play_seconds());
            
            ++index;
        }
           } finally {
               if(sharedTeamFrames != null)
                   for(var group : sharedTeamFrames)
                       if(group != null)for(var frame : group)if(frame != null)l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(frame);
           }
            } finally {
                   l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(sharedNotice);
               }
        CInstanceWork.scheduleRequired(new Runnable(){
            @Override
            public void run(){
                // Common arena UI packets: assemble each immutable frame once,
                // but keep the original per-player packet/FIFO order.
                final byte[][] sourceBoxes = _box_attr;
                final l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer[] frames =
                        sourceBoxes == null ? null :
                        new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer[sourceBoxes.length];
                try {
                    if (frames != null) {
                        for (int i = 0; i < frames.length; ++i)
                            frames[i] = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(sourceBoxes[i]);
                    }
                    for (L1PcInstance pc : visibleZonePlayers()) {
                        if (pc == null || pc.getNetConnection() == null || !pc.getNetConnection().isConnected() || !pc.is_combat_field())
                            continue;
                        if (frames != null)
                            for (var frame : frames)
                                l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(frame, pc);
                    }
                } finally {
                    if (frames != null)
                        for (var frame : frames)
                            if (frame != null) l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(frame);
                }
            }
        }, 800L);
        return true;
    }
    
    public void leave(L1PcInstance pc){
        if(pc == null || !pc.is_combat_field())
            return;
        
        CParty party = pc.getParty();
        if(party != null){
            party.leaveMember(pc);

        }
        
        
        pc.set_instance_status(EPcStatus.WORLD);
        pc.set_is_non_action(false);
        pc.set_mark_status(0);
        pc.set_current_combat_id(0);
        pc.set_current_combat_team_id(-1);
        if(!pc.isDead())
            pc.TeleportToLocation(CopyMapObservable.RESET_X, CopyMapObservable.RESET_Y, CopyMapObservable.RESET_MAPID, pc.getHeading(), 169, true, false);
        try{
            PacketFactory.sendOffTime(pc);
        }catch(Exception e){
            e.printStackTrace();
        }
    }
    
    public void remove(L1PcInstance pc){
        int team_id = pc.get_current_combat_team_id();
        pc.set_instance_status(EPcStatus.WORLD);
        pc.set_is_non_action(false);
        pc.set_mark_status(0);
        pc.set_current_combat_id(0);
        pc.set_current_combat_team_id(-1);
        if(team_id == -1)
            return;
        
        if(is_ready())
            return;
        
        _user_kda_dictionary.remove(pc.getId());
        CParty party = pc.getParty();
        if(party != null)
            party.leaveMember(pc);
        is_live_and_quit(team_id);
    }
    
    protected void is_live_and_quit(int team_id){
        try{
            _lock.lock();
            boolean is_live = is_live_team(team_id);
            if(!is_live && !is_disposing()){
                set_status(EStatus.DISPOSING);
                CInstanceWork.execute(new Runnable(){
                    @Override
                    public void run(){
                        batch_quit();					
                    }
                });
            }
        }catch(Exception e){
            e.printStackTrace();
        }finally{
            _lock.unlock();
        }
    }
    
    protected boolean is_live_team(int team_id){
        Collection<L1PcInstance> col = visibleZonePlayers();
        for(L1PcInstance p : col){
            if(p == null || p.getNetConnection() == null)
                continue;
            
            if(p.get_current_combat_team_id() == team_id && !p.isDead())
                return true;
        }
        return false;
    }
    
    private void do_rewards(AbstractReward[] rewards, L1PcInstance pc){
        if(rewards != null){
            for(AbstractReward reward : rewards){
                reward.do_reward(pc);
            }
        }
    }
    
    public void on_damage(L1PcInstance attacker, L1PcInstance receiver, int damage){
        if(attacker == null || !attacker.is_combat_field() || receiver == null || !receiver.is_combat_field())
            return;
        
        try{
            UserKda attacker_kda = _user_kda_dictionary.get(attacker.getId());
            UserKda receiver_kda = _user_kda_dictionary.get(receiver.getId());
            if(attacker_kda == null || receiver_kda == null)
                return;
            
            attacker_kda.add_damage(damage);
            receiver_kda.add_tanking(damage);
            try{
                _lock.lock();
                _team_kda[attacker_kda.get_team_id()].add_damage(damage);
            }finally{
                _lock.unlock();				
            }
        }catch(Exception e){
            e.printStackTrace();
        }
        
        if(receiver.getNetConnection() == null || !receiver.getNetConnection().isConnected()){
            on_kill(attacker, receiver);
            CInstanceWork.execute(new Runnable(){
                @Override
                public void run(){
                    try{
                        receiver.logout();
                    }catch(Exception e){
                        e.printStackTrace();
                    }
                }
            });
        }
    }
    
    /** The caller holds _lock; tower-specific checks remain under the same lock. */
    protected final int recordKillLocked(L1PcInstance attacker, L1PcInstance receiver) {
        UserKda attacker_kda = _user_kda_dictionary.get(attacker.getId());
        UserKda receiver_kda = _user_kda_dictionary.get(receiver.getId());
        if(attacker_kda == null || receiver_kda == null)
        return -1;

        int attacker_team_id = attacker_kda.get_team_id();
        _team_kda[attacker_team_id].inc_kill();
        attacker_kda.inc_kill();
        int deather_team_id = receiver_kda.get_team_id();
        receiver_kda.inc_death();
        _team_kda[deather_team_id].inc_death();
        return deather_team_id;
    }

    public void on_kill(L1PcInstance attacker, L1PcInstance receiver){
        if(attacker == null || !attacker.is_combat_field() || receiver == null || !receiver.is_combat_field())
            return;
        
        int deather_team_id = -1;
        try{
            _lock.lock();
            deather_team_id = recordKillLocked(attacker, receiver);
            if (deather_team_id < 0) return;
        }finally{
            _lock.unlock();
        }
        if(deather_team_id >= 0)
            is_live_and_quit(deather_team_id);
    }
    
    protected void on_running(){}
    
    @Override
    public void run() {
        enterZone(this::startReadyCombat);
    }

    private void startReadyCombat() {
        if (!is_ready() || disposalStarted) return;
        if(!validation_users()){
            notify_quit();
            dispose();
            return;
        }
        try{
            _lock.lock();
            try {
                if (!is_ready() || disposalStarted) return;
                set_status(EStatus.RUNNING);
            } finally { _lock.unlock(); }
            on_running();
            execute_traps();
            _lock.lock();
            try {
                if (is_running())
                    finishTimer = CInstanceWork.scheduleRequired(
                            this::finishCombat, _combat_info.get_play_seconds() * 1000L);
            } finally {
                _lock.unlock();
            }
        } catch (RuntimeException failure) {
            failure.printStackTrace();
            finishCombat();
        }
    }

    protected final void finishCombat() {
        _lock.lock();
        try {
            if (!is_running()) return;
            set_status(EStatus.DISPOSING);
        } finally {
            _lock.unlock();
        }
        batch_quit();
    }
    
    protected void execute_traps(){
        CInstanceEvents.start(new Runnable(){
            @Override
            public void run(){
                int sec = (int) _combat_info.get_play_seconds();
                try{
                    do{
                        if(!is_running())
                            return;
                        
                        if(sec % CombatLoadManager.COMBAT_TRAPS_SPAWN_SECOND == 0 && GameRandom.isWinning(1000000, CombatLoadManager.COMBAT_TRAPS_SPAWN_PROB_BY_MILLION)){
                            Collection<L1PcInstance> col = visibleZonePlayers();
                            AbstractTrap trap = CombatTrapsLoader.getInstance().to_rand_trap();
                            trap.do_traps(col);
                        }
                        
                        Thread.sleep(1000L);
                    }while(--sec > 0);
                }catch(Exception e){
                    e.printStackTrace();
                }
            }
        });
    }
    
    /**
     * [수정] 구 ProtoOutputStream[] 경로 제거 —
     * 신버전 SC_NOTIFICATION_MESSAGE[] 로 전환 + Proto.send로 전송.
     * (구 끝의 pck.dispose() 루프도 소멸 — 신버전은 dispose 불필요)
     */
    protected void on_closing(){
        final TeamKda winner_kda = select_winner_kda();
        final UserKda[] ranker_kdas = select_ranker_kda();
        final SC_NOTIFICATION_MESSAGE[] packets = CombatLoadManager.create_result_notify(winner_kda, ranker_kdas);
        final int winner_id = winner_kda.get_team_id();
        Collection<L1PcInstance> col = visibleZonePlayers();
        // Notifications are best effort; distributing the already decided
        // match rewards must not depend on Native broadcast admission.
        l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer win = null;
        l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer lose = null;
        l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer common = null;
        try {
            try {
                win = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(packets[0].encode());
                lose = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(packets[1].encode());
                common = l1j.server.server.model.network.core.broadcast.CSharedBroadcast.openRaw(packets[2].encode());
            } catch (RuntimeException sendFailure) {
                logCombatResultSendFailure("source", sendFailure);
            }
            for(L1PcInstance pc : col){
                if(pc == null || pc.getNetConnection() == null || !pc.getNetConnection().isConnected() || !pc.is_combat_field())
                    continue;
                int t_id = pc.get_current_combat_team_id();
                if(t_id == -1)continue;
                pc.set_is_non_action(true);
                if(t_id == winner_id){
                    trySendCombatResultNotice(win, pc);
                    trySendCombatResultNotice(common, pc);
                    if(_rewards != null)
                        do_rewards(_rewards[pc.isDead() ? REWARDS_INDEX_WINNER_DEAD : REWARDS_INDEX_WINNER_KEEP], pc);
                }else{
                    trySendCombatResultNotice(lose, pc);
                    trySendCombatResultNotice(common, pc);
                    if(_rewards != null)
                        do_rewards(_rewards[pc.isDead() ? REWARDS_INDEX_LOSER_DEAD : REWARDS_INDEX_LOSER_KEEP], pc);
                }
            }
        } finally {
            closeCombatResultSource(common);
            closeCombatResultSource(lose);
            closeCombatResultSource(win);
        }
    }

    private static void trySendCombatResultNotice(
            l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer source,
            L1PcInstance pc) {
        if(source == null)return;
        try {
            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(source, pc);
        } catch (RuntimeException sendFailure) {
            logCombatResultSendFailure("recipient="+pc.getId(), sendFailure);
        }
    }

    private static void closeCombatResultSource(
            l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer source) {
        if(source == null)return;
        try { source.close(); }
        catch (RuntimeException sendFailure) {
            logCombatResultSendFailure("source release", sendFailure);
        }
    }

    private static void logCombatResultSendFailure(String what, RuntimeException failure) {
        java.util.logging.Logger.getLogger(CombatObserver.class.getName()).log(
                java.util.logging.Level.WARNING, "Combat result notice failed: "+what, failure);
    }

    private TeamKda select_winner_kda(){
        LinkedList<TeamKda> kda_q = new LinkedList<TeamKda>();
        int size = _team_kda.length;
        for(int i=size - 1; i>=0; --i){
            TeamKda t_kda = _team_kda[i];
            if(t_kda == null)
                continue;
            
            kda_q.add(t_kda);
        }
        
        kda_q.sort(TeamKda.create_winner_comparator());
        TeamKda winner = kda_q.get(0);
        kda_q.clear();
        kda_q = null;
        return winner;
    }
    
    private UserKda[] select_ranker_kda(){
        UserKda[] kda_array = new UserKda[3];
        for(UserKda kda : _user_kda_dictionary.values()){
            if(kda_array[0] == null || kda_array[0].get_kill() < kda.get_kill())
                kda_array[0] = kda;
            if(kda_array[1] == null || kda_array[1].get_damage() < kda.get_damage())
                kda_array[1] = kda;
            if(kda_array[2] == null || kda_array[2].get_tanking() < kda.get_tanking())
                kda_array[2] = kda;
        }
        return kda_array;
    }
    
    public void notify_quit(){
        if(_quit_listener != null){
            for(SimpleListener listener : _quit_listener)
                listener.on(this);
            _quit_listener.clear();
            _quit_listener = null;
        }
    }
    
    @Override
    protected void closeImmediately() {
        try {
            for (L1PcInstance pc : visibleZonePlayers()) {
                try {
                    if (pc.getMap() == copyMap() && pc.is_combat_field()
                            && pc.get_current_combat_id() == _combat_info.get_combat_id()) leave(pc);
                } catch (RuntimeException failure) {
                    java.util.logging.Logger.getLogger(CombatObserver.class.getName()).log(
                            java.util.logging.Level.WARNING, "Arena exit failed for player " + pc.getId(), failure);
                }
            }
        } finally { closeCopyMap(); }
    }

    protected void disposeEncounterObjects() { }

    @Override
    public final void dispose() {
        _lock.lock();
        try {
            if (disposalStarted) return;
            disposalStarted = true;
            _status = EStatus.CLOSED;
            if (readyTimer != null) { readyTimer.cancel(); readyTimer = null; }
            if (finishTimer != null) { finishTimer.cancel(); finishTimer = null; }
        } finally {
            _lock.unlock();
        }
        boolean pending = false;
        try {
            disposeEncounterObjects();
            if (_quit_listener != null) {
                _quit_listener.clear();
                _quit_listener = null;
            }
            dispose_users();
            _box_attr = null;
            _team_box_attr = null;
            CInstanceWork.scheduleRequired(this::closeCopyMap, CombatLoadManager.COMBAT_QUIT_DELAY_SECOND * 2000L);
            pending = true;
        } finally {
            if (!pending) closeImmediately();
        }
    }

    protected void batch_quit(){
        if(get_status().equals(EStatus.DISPOSING)){
            try{
                on_closing();
            }catch(Exception e){
                e.printStackTrace();
            }
            try{
                notify_quit();
                dispose();
            }catch(Exception e){
                e.printStackTrace();
            }
        }
    }
    
    public int to_total_remain_seconds(){
        return (int) (_combat_info.get_play_seconds() + _combat_info.get_ready_seconds() + 10);
    }
}