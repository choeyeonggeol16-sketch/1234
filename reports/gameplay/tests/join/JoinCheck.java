package l1j.server.server.model;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import java.util.logging.*;
import java.nio.charset.Charset;
import l1j.server.Config;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1ClanJoinInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.cs.packet.CS_ActionUi;
import static joinchecks.Trace.*;

public final class JoinCheck {
    static class PC extends L1PcInstance {
        final CUserSocket socket=new CUserSocket();
        boolean crown,valid=true;
        int stamp=1;
        PC(int id,String name) { setId(id);setName(name);socket.pc=this; }
        @Override public CUserSocket getNetConnection(){return socket;}
        @Override public boolean isItemTransferSession(CUserSocket s,int t) {return valid && t==stamp && s==socket;}
        @Override public int getSessionStamp(){return stamp;}
        @Override public boolean isCrown(){return crown;}
        @Override public void sendPackets(String text){add("npc:"+text);}
    }
    static class Clan extends L1Clan {
        PC officer;
        @Override public L1PcInstance getonline간부(){add("officer");return officer;}
        @Override public JoinPolicy getJoinPolicy(){add("policy");return super.getJoinPolicy();}
        @Override public void setJoinPolicy(JoinPolicy policy){super.setJoinPolicy(policy);add("policySet:"+policy.setting()+":"+policy.type());}
        @Override public void suspendJoinPolicy(){super.suspendJoinPolicy();add("suspend");}
    }
    static PC pc,officer;
    static Clan clan;
    static CWorld world;
    static L1ClanJoinInstance sign;
    static int total;
    static final String name="한글Test";
    static final byte[] encoded=name.getBytes(Charset.forName("MS949"));
    static void require(boolean ok) { if(!ok) throw new AssertionError(events.toString()); }
    static void report(String tag) {System.out.println(++total+" "+tag+" "+events); reset();}
    static void handle(int code,int a,int b,String pwd,byte[] bytes) {
        CS_ActionUi.handle(pc.socket,code,a,b,0,0,0,pwd,null,bytes);
    }
    static void ui(String password) {handle(322,encoded.length,0,password,encoded);}
    static void settings(int setting,int type,String password) {handle(0x146,setting,type,password,null);}
    static void policy(int t,String p) {clan.setJoinPolicy(new L1Clan.JoinPolicy(1,t,p));reset();}
    static void admission() throws Exception {
        policy(1,null);ui(null);require(events.contains("ui:67:11"));report("no officer");
        sign.join(pc);require(events.getLast().contains("가입 불가"));report("npc no officer");
        clan.officer=officer;
        ui(null);require(events.contains("approval:97:applicant:84") && events.getLast().equals("ui:67:1"));report("request approval");
        sign.join(pc);require(events.contains("approval:97:applicant:84") && events.getLast().contains("기다리는 중"));report("npc approval");
        for(int t:new int[]{-1,3}) {
            policy(t,null);ui(null);require(events.getLast().equals("ui:67:11"));report("unknown "+t);
            sign.join(pc);require(events.getLast().contains("가입 불가"));report("npc unknown "+t);
        }
        policy(2,null);ui(null);require(events.getLast().equals("ui:67:3"));report("missing password");
        policy(2,"aB");ui("wrong");require(events.getLast().equals("ui:67:3"));report("wrong password");
        sign.join(pc);require(events.getLast().contains("가입 불가"));report("npc protected");
        ui("Ab");require(mutation!=null && events.stream().noneMatch(e->e.startsWith("ui:")));
        lockChecks();
        failure.run();require(events.getLast().equals("ui:67:1") && pc.getClanid()==0);report("valid password deferred failure");
        policy(0,null);sign.join(pc);require(success!=null && events.getLast().equals("release"));
        failure.run();require(events.getLast().contains("가입에 실패"));report("npc deferred failure");
        policy(0,null);rejectTx=true;ui(null);require(success==null && events.getLast().equals("ui:67:1"));report("admission rejected");
        rejectTx=true;sign.join(pc);require(success==null && events.getLast().contains("가입에 실패"));report("npc rejected");
        var copy=new L1Clan.JoinPolicy(1,0,null);
        require(!L1ClanJoin.getInstance().ClanJoinUsingPolicy(clan,pc,copy,null) && mutation==null);report("equal but stale policy");
        clan.TryBeginDismiss();ui(null);require(success==null && events.getLast().equals("ui:67:1"));clan.CancelDismiss();report("dismissed");
        pc.crown=true;ui(null);require(events.equals(List.of("ui:67:4")));pc.crown=false;report("crown");
        handle(322,1,0,null,new byte[]{65});require(events.equals(List.of("ui:67:13")));report("unknown clan");
        handle(322,3,0,null,null);require(events.isEmpty());report("missing bytes");
        pc.setClanid(1);ui(null);require(events.equals(List.of("ui:67:9")));pc.setClanid(0);report("has clan");
        policy(0,null);ui(null);require(pc.getClanid()==0 && success!=null && events.getLast().equals("release"));
        success.run();require(pc.getClanid()==clan.getClanId() && clan.GetDbMember(84)!=null && events.getLast().equals("ui:67:0"));report("direct after commit");
        clan.RemoveDbMember(84);pc.setClanid(0);sign.join(pc);require(pc.getClanid()==0 && success!=null);
        success.run();require(pc.getClanid()==clan.getClanId() && events.getLast().contains("가입하였습니다"));report("npc after commit");
    }
    @SuppressWarnings("unchecked")
    static <T>T proxy(Class<T> type,java.lang.reflect.InvocationHandler h) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},h);
    }
    static final String locked="SELECT clan_name,join_type,join_password FROM clan_data WHERE clan_id=? FOR UPDATE";
    static void lockChecks() throws Exception {
        Config.MAX_CLAN_MEMBER=40;
        for(String test:new String[]{"changed","type","missing","password","null","ok"}) {
            Connection connection=proxy(Connection.class,(o,m,a)->{
                if(!m.getName().equals("prepareStatement"))throw new AssertionError(m.getName());
                String sql=(String)a[0];boolean row=sql.equals(locked);
                require(row || sql.startsWith("SELECT objid FROM characters") || sql.startsWith("UPDATE characters SET ClanID="));
                add(row?"locked":sql.substring(0,6));
                return proxy(PreparedStatement.class,(s,f,p)->{
                    switch(f.getName()) {
                        case "close","setString":return null;
                        case "setInt": if(row)require(p[0].equals(1) && p[1].equals(551));return null;
                        case "executeUpdate":return 1;
                        case "executeQuery":return proxy(ResultSet.class,(q,g,b)->switch(g.getName()) {
                           case "next" -> row && !test.equals("missing");
                           case "getString" -> b[0].equals(1)?(test.equals("changed")?"other":name):
                                test.equals("null")?null:test.equals("password")?"bad":"Ab";
                           case "getInt" -> test.equals("type")?0:2;
                           case "close" -> null;
                           default -> throw new AssertionError(g.getName());
                        });
                        default:throw new AssertionError(f.getName());
                    }
                });
            });
            try {mutation.apply(connection);require(test.equals("ok") && events.getLast().equals("UPDATE"));}
            catch(SQLException ex) {require(!test.equals("ok") && events.getLast().equals("locked"));add("sql:"+ex.getMessage());}
        }
    }
    static void edits() {
        pc.setClanRank(L1Clan.일반);
        settings(-1,1,null);settings(0,-1,null);settings(1,3,null);settings(2,0,null);settings(1,0,null);
        require(job==null);report("bounds and rank");
        pc.setClanRank(L1Clan.수호);
        settings(1,2,"ab"); require(job!=null && completion==null); pc.stamp++;job.run();require(completion==null);report("stale worker");
        settings(1,2,"ab");job.run();require(completion!=null && !events.contains("server:3980"));pc.stamp++;completion.run();
        require(!events.contains("server:3980"));report("stale reply");
        settings(1,2,null);job.run();completion.run();require(events.contains("server:3980") && clan.getJoinPolicy().password().equals("kept"));report("null keeps password");
        handle(0x14C,0,0,null,null);require(events.contains("info:77:1:2"));report("query");
        for (String mode:new String[]{"ok","fail","unknown","mismatch","lost"}) {
            policy(0,"prior");db=mode;stored=new L1Clan.JoinPolicy(0,2,mode.equals("mismatch")?"Ab":"ab");
            settings(0,2,"ab");job.run();require(completion!=null);completion.run();
            boolean accepted=mode.equals("ok")||mode.equals("unknown");
            require(events.contains("server:3980")==accepted && events.contains("published:551:0:2")==accepted);
            require(accepted || events.getLast().contains("저장하지 못했습니다"));
            require(clan.getJoinPolicy().type()==(mode.equals("lost")?-1:mode.equals("fail")?0:2));
            report("save "+mode);
        }
        handle(0x14C,0,0,null,null);require(events.getLast().contains("확인할 수 없습니다"));report("suspended query");
        rejectJob=true;settings(0,2,null);require(events.getLast().contains("저장하지 못했습니다"));report("queue rejection");
        pc.setClanRank(L1Clan.일반);pc.crown=true;
        settings(1,1,null);duringWrite=()->clan.TryBeginDismiss();job.run();require(completion==null);clan.CancelDismiss();report("dismissed during write");
        settings(1,1,null);job.run();completion.run();require(events.getLast().equals("server:3980"));report("crown save");
    }
    public static void main(String[] args) throws Exception {
        Logger.getLogger("").setLevel(Level.OFF);
        world=CWorld.getInstance();clan=new Clan();active=clan;
        clan.setClanId(551);clan.setClanName(name);world.storeClan(clan);
        pc=new PC(84,"applicant");officer=new PC(777,"officer");
        sign=L1ClanJoinInstance.newInstance().set_clan_id(551);
        admission();edits();
        System.out.println("OK "+total);
    }
}
