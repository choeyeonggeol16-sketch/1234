// 경기장 한 곳의 대기와 경기 종료 절차를 실행한다.
package l1j.server.server.model.character.combat.arena.stadium;

import java.util.Collection;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.CInstantZoneEvents;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_EVENT_COUNTDOWN_NOTI_PACKET;

public class StadiumObject {
    private int m_map_id;
    private int m_ready_seconds;
    private int m_play_seconds;
    private boolean m_is_on;
    private String m_name;
    public StadiumObject(int map_id, int ready_seconds, int play_seconds, String name){
        m_map_id = map_id;
        m_ready_seconds = ready_seconds;
        m_play_seconds = play_seconds;
        m_is_on = false;
        m_name = name;
    }

    public void execute(){
        StadiumManager.getInstance().regist(this);
        CInstantZoneEvents.start(new Runnable(){
            @Override
            public void run(){
                try{
                    for(int i=m_ready_seconds; i>=0; --i){
                        Collection<User> col = CWorld.getInstance().getVisiblePlayers(m_map_id);
                        String message = null;
                        if(i > 0){
                            message = String.format("%d초 후 경기가 시작됩니다.", i);
                        }else{
                            message = "Go!!";
                        }
                        byte[] countDownData = null;
                        if(i == 0){
                            countDownData = SC_EVENT_COUNTDOWN_NOTI_PACKET.create(m_play_seconds, String.format("\\f3%s", m_name)).encode();
                        }
                        try(var shared=new CAsyncSendConstBuffer(
                SC_PacketBox.nativeGreenWriter(message),Integer.MIN_VALUE,Integer.MAX_VALUE);
                            var sharedCountdown = CSharedBroadcast.openRaw(countDownData)){
            for(User pc : col){
                            if(!check_pc(pc))
                                continue;

                            CSharedBroadcast.sendRecipientBestEffort(shared,pc);
                            if(sharedCountdown != null)
                                CSharedBroadcast.sendRecipientBestEffort(sharedCountdown, pc);
                        }
        } catch (RuntimeException noticeFailure) {
                            Logger.getLogger(StadiumObject.class.getName()).log(
                                    Level.WARNING, "Stadium start countdown notice failed", noticeFailure);
                        }
                        message = null;
                        Thread.sleep(1000);
                    }
                    m_is_on = true;
                    do_wait();
                }catch(Exception e){
                    e.printStackTrace();
                }
            }
        });
    }

    private void do_wait(){
        try{
            Thread.sleep(m_play_seconds * 1000);
            if(m_is_on)
                do_ended();
        }catch(Exception e){
            e.printStackTrace();
        }
    }

    public void do_ended() throws Exception{
        m_is_on = false;
        StadiumManager.getInstance().remove(this);
        byte[] countDownData = SC_EVENT_COUNTDOWN_NOTI_PACKET.create(0, String.format("\\f3%s", m_name)).encode();
        String message = String.format("%s 경기가 종료되었습니다.", m_name);
        Collection<User> col = CWorld.getInstance().getVisiblePlayers(m_map_id);
        byte[] countDown = countDownData;
        try(var shared=new CAsyncSendConstBuffer(
                SC_SystemMessage.nativeWriter(message),Integer.MIN_VALUE,Integer.MAX_VALUE);
                            var sharedCountdown = CSharedBroadcast.openRaw(countDown)){
            for(User pc : col){
            if(!check_pc(pc))
                continue;

            CSharedBroadcast.sendRecipientBestEffort(sharedCountdown, pc);
            CSharedBroadcast.sendRecipientBestEffort(shared,pc);
        }
        }
    }

    public boolean is_on(){
        return m_is_on;
    }

    public int get_current_play_map_id(){
        return m_map_id;
    }

    private boolean check_pc(User pc){
        return !(pc == null || pc.getNetConnection() == null || pc.getNetConnection().isClosed());
    }

}
