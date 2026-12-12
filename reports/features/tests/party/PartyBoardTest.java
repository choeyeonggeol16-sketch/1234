package l1j.server.server.model;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import l1j.server.Config;
import l1j.server.server.BuilderCmdHandler;
import l1j.server.server.UserCommands;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.character.skill.L1SkillId;

public final class PartyBoardTest {
    static final CWorld world=CWorld.getInstance();
    static class PC extends L1PcInstance {
        CUserSocket socket=new CUserSocket(this);
        final List<String> output=Collections.synchronizedList(new ArrayList<>());
        boolean muted, leaving, silent;
        int level=50,food=80,blocked=-1,stamp=1,interval;
        PC(int id) {
            setId(id);setName("Leader"+id);setOnlineStatus(1);world.storeObject(this);
        }
        @Override public boolean isLogoutStarted() {return leaving;}
        @Override public int getSessionStamp() {return stamp;}
        @Override public CUserSocket getNetConnection() {return silent?null:socket;}
        @Override public int getLevel() {return level;}
        @Override public int get_food(){return food;}
        @Override public boolean hasSkillEffect(int id){return muted && id==L1SkillId.STATUS_CHAT_PROHIBITED;}
        @Override public boolean IsInBlockList(int type,int id,String name){return id==blocked;}
        @Override public void checkChatInterval(){interval++;}
        @Override public void sendPackets(String s) {output.add(s);}
        boolean has(String s) {return output.stream().anyMatch(line->line.contains(s));}
        void cmd(String s) {output.clear();UserCommands.getInstance().handleCommands(this,s);}
        void require(String s){if(!has(s))throw new AssertionError("wanted "+s+" got "+output);}
    }
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
    static final CPartyRoomRegistry board=CPartyRoomRegistry.inst();
    static void commands(PC a,PC v) {
        a.cmd("파티모집");a.require("최소레벨");
        v.cmd("파티찾기");v.require("없습니다");
        a.cmd("파티모집 49 50 용의 계곡");a.require("등록했");
        check(a.interval==1,"chat interval");
        v.cmd("파티찾기");v.require("Leader100 (1/4) 용의 계곡");check(a.output.size()==1,"no broadcast");
        v.level=49;v.cmd("파티찾기 용의 계곡");v.require("용의 계곡");
        v.level=48;v.cmd("파티찾기");v.require("없습니다");
        v.cmd("파티찾기 전체 1 lEadEr100");v.require("Leader100");
        v.level=51;v.cmd("파티찾기");v.require("없습니다");
        v.level=50;a.cmd("파티모집 1 99 Boss Room");a.require("갱신했");
        v.cmd("파티찾기 1 bOSs room");v.require("Boss Room");check(v.output.size()==2,"one post");
        a.cmd("파티모집 갱신");a.require("갱신했");
        v.blocked=100;v.cmd("파티찾기");v.require("없습니다");v.blocked=-1;
        a.muted=true;v.cmd("파티찾기");v.require("없습니다");a.muted=false;
        a.cmd("파티모집 취소");a.require("취소했습니다");v.cmd("파티찾기");v.require("없습니다");
        a.cmd("파티모집 취소");a.require("없습니다");
        check(a.getParty()==null && v.getParty()==null && a.getTempID()==0 && v.getTempID()==0,"no party/invite");
        System.out.println("commands: post, refresh, cancel, own/all levels, boundaries, title/name, blocks, no party/broadcast OK");
    }
    static void invalid(PC a,PC v) {
        for(String s:List.of("0 50 bad","51 20 bad","20 100 bad","20 30 ","-1 2 bad","abc 60 bad","1 99 x\u0001y","1 99 x\u202ey","1 99 a\\f3bad","1 99 x\u2028y","1 99 "+"x".repeat(41),"999999999999 90 bad","갱신")) {
            a.cmd("파티모집 "+s);
            v.cmd("파티찾기 전체");v.require("없습니다");
        }
        for(String s:List.of("0","-2","전체 99999999999999","\u202Ebad","z".repeat(41))) {
            v.cmd("파티찾기 "+s);v.require("[페이지]");
        }
        for(int i=0;i<6;i++) {
            a.muted=i==0;a.food=i==1?12:80;a.level=i==2?9:50;
            BuilderCmdHandler.일반채팅=i!=3;BuilderCmdHandler.전체채팅=i!=4;world.set_worldChatElabled(i!=5);
            a.cmd("파티모집 10 60 bad");a.require("사용할 수 없어");
        }
        world.set_worldChatElabled(true);
        v.cmd("파티찾기");v.require("없습니다");
        System.out.println("invalid levels, title controls, overflow, mute, hunger, chat flags and channel level OK");
    }
    static void expiry(PC a,PC v) {
        AtomicLong now=new AtomicLong(Long.MAX_VALUE-40);
        var reg=new CPartyRoomRegistry(now::get);
        reg.Recruit(a,"1 99 TTL");
        now.addAndGet(TimeUnit.MINUTES.toNanos(9));
        reg.Recruit(a,"갱신");
        now.addAndGet(TimeUnit.MINUTES.toNanos(10)-1);
        v.output.clear();reg.List(v,"");v.require("TTL");
        now.incrementAndGet();v.output.clear();reg.List(v,"");v.require("없습니다");
        check(!reg.Unregister(a),"expired entry");
        System.out.println("10-minute TTL with refresh and nanoTime wraparound OK");
    }
    static void lifecycle(PC a,PC v) {
        a.cmd("파티모집 1 99 before");a.stamp++;v.cmd("파티찾기");v.require("없습니다");
        a.cmd("파티모집 1 99 before");a.socket.connected=false;v.cmd("파티찾기");v.require("없습니다");a.socket.connected=true;
        a.cmd("파티모집 1 99 before");a.leaving=true;v.cmd("파티찾기");v.require("없습니다");a.leaving=false;
        a.cmd("파티모집 1 99 before");world.removeObject(a);
        PC replacement=new PC(a.getId());
        v.cmd("파티찾기");v.require("없습니다");
        replacement.cmd("파티모집 1 99 after");check(!board.Unregister(a),"late logout erased replacement");
        a.cmd("파티모집 취소");v.cmd("파티찾기");v.require("after");
        check(board.Unregister(replacement),"logout hook");v.cmd("파티찾기");v.require("없습니다");
        System.out.println("session rollover, disconnect, logout, replacement same id/name/stamp and late logout OK");
    }
    static void pages(PC v) {
        PC[] players=new PC[33];
        for(int i=0;i<players.length;i++) {
            PC a=players[i]=new PC(300+i);
            a.cmd("파티모집 10 99 "+(i%2==0?"OddPage":"Other"));
        }
        v.cmd("파티찾기 1 OddPage");v.require("1/2");v.require("Leader332");
        check(v.output.size()==16 && !v.has("Leader302"),"page one");
        v.cmd("파티찾기 2 OddPage");v.require("2/2");v.require("Leader302");v.require("Leader300");check(v.output.size()==3,"page two");
        v.cmd("파티찾기 3 OddPage");v.require("마지막 페이지는 2");
        players[0].cmd("파티모집 갱신");v.cmd("파티찾기 1");check(v.output.get(1).contains("Leader300"),"move to front");
        for(PC pc:players) {board.Unregister(pc);world.removeObject(pc);}
        System.out.println("33 notices, 17 matches, newest first, refresh moves to top, 15+2 pagination OK");
    }
    static void party(PC v) {
        PC l=new PC(500),b=new PC(501);
        l.silent=b.silent=true;
        var p=CParty.acceptInvite(l,b,0);
        l.silent=b.silent=false;check(p!=null,"party setup");
        b.cmd("파티모집 20 60 boss");b.require("파티장");
        l.cmd("파티모집 20 60 boss");v.cmd("파티찾기");v.require("Leader500 (2/4) boss");
        Config.MAX_PT=2;v.cmd("파티찾기");v.require("없습니다");
        l.cmd("파티모집 20 60 boss");l.require("파티장");
        Config.MAX_PT=4;v.cmd("파티찾기");v.require("없습니다");
        l.cmd("파티모집 20 60 boss");l.silent=b.silent=true;p.HandOverMaster(l,b);l.silent=b.silent=false;
        v.cmd("파티찾기");v.require("없습니다");b.cmd("파티모집 20 60 new leader");v.cmd("파티찾기");v.require("Leader501");
        b.setParty(null);
        PC newMember=new PC(502);
        b.silent=newMember.silent=true;
        var other=CParty.acceptInvite(b,newMember,0);
        b.silent=newMember.silent=false;
        check(other!=null && p.GetLootIdentity()!=other.GetLootIdentity(),"different party");
        v.cmd("파티찾기");v.require("없습니다");
        b.cmd("파티모집 20 60 second party");v.cmd("파티찾기");v.require("second party");
        b.setParty(null);v.cmd("파티찾기");v.require("없습니다");
        System.out.println("real CParty: nonleader, full, capacity, handover, party replacement and detached leader OK");
    }
    static void concurrent(PC v) throws Exception {
        PC p=new PC(600);
        var barrier=new CyclicBarrier(4);
        var futures=new ArrayList<Future<?>>();
        try (var pool=Executors.newFixedThreadPool(4)) {
            for (int k=0;k<4;k++) {
                int mode=k;
                futures.add(pool.submit(()->{
                    barrier.await();
                    for(int i=0;i<600;i++) {
                        if(mode<2)board.Recruit(p,"15 60 actor "+mode);
                        if(mode==2)board.Unregister(p);
                        if(mode==3) {
                            v.output.clear();board.List(v,"actor");check(v.output.size()<=2,"duplicate");
                        }
                    }
                    return null;
                }));
            }
            for(var f:futures)f.get(15,TimeUnit.SECONDS);
        }
        board.Unregister(p);v.cmd("파티찾기");v.require("없습니다");
        System.out.println("4 threads 2400 operations, no duplicate posts OK");
    }
    public static void main(String[] args) throws Exception {
        Config.MAX_PT=4;Config.GLOBAL_CHAT_LEVEL=10;
        PC a=new PC(100),v=new PC(101);
        var route=l1j.server.server.model.network.core.cs.packet.CS_Craft.class.getDeclaredMethod(
                "handleClientCommand",L1PcInstance.class,String.class);
        route.setAccessible(true);
        Config.GMCODE=9999;
        Config.SUB_GMCODE=8888;
        for (short access : new short[]{0,8888,9999}) {
            a.setAccessLevel(access);
            a.output.clear();
            check((boolean)route.invoke(null,a,"파티모집"),"dispatch");
            a.require("최소레벨");
            a.output.clear();
            check((boolean)route.invoke(null,a,"파티찾기 전체"),"search dispatch");
            a.require("없습니다");
        }
        a.setAccessLevel((short)0);
        check(!UserCommands.isPartyBoardCommand("파티모집중"),"exact command");
        System.out.println("party commands routed for player and both operator levels");
        commands(a,v);invalid(a,v);expiry(a,v);lifecycle(a,v);pages(v);party(v);concurrent(v);
    }
}
