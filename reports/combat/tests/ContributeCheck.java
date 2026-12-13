import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import l1j.server.Config;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CParty;
import l1j.server.server.model.HateInfoList;
import l1j.server.server.model.HateInfoList.Snapshot;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.drop.CContributeData;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.templates.CNPCClassConst;

/** Real drop ledger, party rosters and retired sessions. No world publication or item timers. */
public final class ContributeCheck {
    static final int X=32756, Y=32758;
    static final long SECOND=1_000_000_000L;
    static CNPC victim;
    static User fallback;
    static Field tick;
    static long digest=1;
    static int checks;
    static volatile CContributeData sink;

    // Keep the real table order deterministic, including primary-owner ties.
    static final class Player extends User {
        @Override public int hashCode() { return getId()*0x9e3779b9; }
    }
    static Player player(int id) {
        var pc=new Player();
        pc.setId(id); pc.setName("P"+id); pc.setLocation(X,Y,0);
        return pc;
    }
    static CParty party(User... members) {
        var p=new CParty();
        for (User pc:members) check(p.tryAddMember(pc),"party join");
        return p;
    }
    static Snapshot single(CCreature c,int hate,int damage) {
        var ledger=new HateInfoList();
        ledger.AddCombatContribution(c,hate,damage);
        return ledger.CopyDropSnapshot();
    }
    static CContributeData distribute(Snapshot s,boolean damage) {
        return CContributeData.Distribute(victim,s,damage);
    }
    static void check(boolean ok,String msg) {
        if (!ok) throw new AssertionError(msg);
    }
    static void record(boolean actual,boolean expected,String op,int id) {
        if (actual!=expected) throw new AssertionError(op+" id="+id+" actual="+actual);
        digest=digest*31+(actual?1:0);
        checks++;
    }
    static boolean has(User[] ids,User pc) {
        for(User u:ids) if(u.getId()==pc.getId()) return true;
        return false;
    }
    static final User[] NONE={};
    static User[] users(User... members) { return members; }

    /** Expected permissions are specified by each scenario, independent of the grouping algorithm. */
    static CContributeData verify(Snapshot snapshot,boolean damage,User primary,int offline,
            boolean routed,User[] route,User[] first,User[] second,User... probes) throws Exception {
        var d=distribute(snapshot,damage);
        check(d!=null,"missing distribution");
        record(d.HasGroundPriority(),first.length>0,"priority",0);
        record(d.HasRouteCandidates(),routed,"routes",0);
        check(d.GetPrimaryOwner(fallback)==primary && d.GetOfflinePrimaryId()==offline,"primary");
        digest=digest*31+(primary==null?0:primary.getId());
        digest=digest*31+offline;
        for(User u:probes) {
            record(d.IsRouteContributor(u.getId()),has(route,u),"route",u.getId());
            record(d.TryPickItem(u,0L),false,"unarmed",u.getId());
        }
        d.StartDropPeriod();
        long start=tick.getLong(d);
        d.StartDropPeriod();
        check(start!=0 && tick.getLong(d)==start,"period reset");
        d.FinishRouting();
        d.FinishRouting();
        check(d.GetPrimaryOwner(fallback)==fallback && d.GetOfflinePrimaryId()==0,"owner retained");
        record(d.HasRouteCandidates(),routed,"routing flag",0);
        record(d.IsExpired(start+15*SECOND),false,"expired early",0);
        record(d.IsExpired(start+15*SECOND+1),true,"expired late",0);
        for(User u:probes) {
            int id=u.getId();
            boolean f=has(first,u), s=has(second,u);
            digest=digest*31+id;
            record(d.IsRouteContributor(id),false,"route retained",id);
            record(d.PickableIn5Sec(u),f,"winner",id);
            record(d.PickableIn15Sec(u),s,"damage",id);
            record(d.TryPickItem(u,start+5*SECOND),f,"exact 5s",id);
            record(d.TryPickItem(u,start+5*SECOND+1),s,"after 5s",id);
            record(d.TryPickItem(u,start+15*SECOND),s,"exact 15s",id);
            record(d.TryPickItem(u,start+15*SECOND+1),true,"after 15s",id);
        }
        return d;
    }

    static Snapshot partyCases() throws Exception {
        User a=player(81), b=player(82), c=player(83), edge=player(84), far=player(85),
                left=player(86), solo=player(87);
        CParty p=party(a,b,c,edge,far,left);
        edge.setX(X+Config.PARTY_LOOT_RANGE);
        far.setX(edge.getX()+1);
        left.setParty(null); // stale entry in the captured roster
        User[] probes=users(a,b,c,edge,far,left,solo);
        var one=single(a,12,23);
        var data=verify(one,true,a,0,true,users(a),users(a,b,c,edge,far),users(a,b,c,edge),probes);
        // First window follows current party membership, second uses the captured IDs.
        b.setParty(null); solo.setParty(p);
        check(!data.PickableIn5Sec(b) && data.PickableIn15Sec(b),"departed member");
        check(data.PickableIn5Sec(solo) && !data.PickableIn15Sec(solo),"late join");
        b.setParty(p); solo.setParty(null);
        verify(one,false,a,0,true,users(a),NONE,NONE,probes);
        var scores=new HateInfoList();
        scores.AddCombatContribution(a,2,1_700_000_000);
        scores.AddCombatContribution(b,3,1_600_000_000);
        scores.AddCombatContribution(solo,20,Integer.MAX_VALUE);
        scores.AddCombatContribution(far,800,Integer.MAX_VALUE);
        verify(scores.CopyDropSnapshot(),true,solo,0,true,users(a,b,solo),
                users(a,b,c,edge,far),users(a,b,c,edge,solo),probes);

        User d=player(91), e=player(92);
        CParty q=party(d,e);
        check(q.GetLootIdentity()>p.GetLootIdentity(),"party identity");
        var tied=new HateInfoList();
        tied.AddCombatContribution(a,8,18); tied.AddCombatContribution(b,0,12);
        tied.AddCombatContribution(d,4,30); tied.AddCombatContribution(solo,11,30);
        verify(tied.CopyDropSnapshot(),true,solo,0,true,users(a,d,solo),users(d,e),
                users(a,b,c,edge,d,e,solo),a,b,c,edge,far,left,d,e,solo);
        return one;
    }

    static Snapshot soloCases() throws Exception {
        User a=player(503), b=player(501), c=player(502);
        var s=new HateInfoList();
        for(User u:users(a,b,c)) s.AddCombatContribution(u,12,25);
        var three=s.CopyDropSnapshot();
        User first=(User)three.GetDropActor(0);
        verify(three,true,first,0,true,users(a,b,c),users(b),users(a,b,c),a,b,c,fallback);
        verify(three,false,first,0,true,users(a,b,c),NONE,NONE,a,b,c,fallback);
        verify(single(a,2,8),true,a,0,true,users(a),users(a),users(a),a,b);
        verify(single(b,-1,8),true,fallback,0,false,NONE,users(b),users(b),a,b);
        verify(single(c,1,0),true,c,0,true,users(c),NONE,NONE,a,c);
        check(distribute(single(b,0,8),false)==null,"damage leaked into routing");
        check(distribute(new HateInfoList().CopyDropSnapshot(),true)==null,"empty ledger");
        check(CContributeData.Distribute(null,three,true)==null && distribute(null,true)==null,"null input");

        var mixed=new HateInfoList();
        mixed.AddCombatContribution(a,0,52);
        mixed.AddCombatContribution(b,29,0);
        mixed.AddCombatContribution(c,-1,-1);
        verify(mixed.CopyDropSnapshot(),true,b,0,true,users(b),users(a),users(a),a,b,c);
        return three;
    }

    static void offlineCases() throws Exception {
        User old=player(850), current=player(850), challenger=player(851), far=player(852);
        var ledger=new HateInfoList();
        ledger.AddCombatContribution(old,100,11);
        old.lootPlayer().retire(old);
        old.setX(X+32);
        verify(ledger.CopyDropSnapshot(),true,null,850,true,users(current),users(current),
                users(current),current,challenger);
        verify(ledger.CopyDropSnapshot(),false,null,850,true,users(current),NONE,NONE,current,challenger);
        ledger.AddCombatContribution(challenger,80,20);
        ledger.AddCombatContribution(current,10,10); // same owner across sessions
        far.setX(X+18);
        ledger.AddCombatContribution(far,200,80);
        far.lootPlayer().retire(far);
        far.setX(X);
        verify(ledger.CopyDropSnapshot(),true,null,850,true,users(current,challenger),
                users(current),users(current,challenger),current,challenger,far);
        verify(ledger.CopyDropSnapshot(),false,null,850,true,users(current,challenger),
                NONE,NONE,current,challenger,far);
    }

    static void petCases() throws Exception {
        var ctor=CPet.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        var pet=ctor.newInstance();
        User master=player(3001), competitor=player(3002);
        pet.setId(3003); pet.set_master(master); pet.setLocation(X,Y,0);
        var s=new HateInfoList();
        s.AddCombatContribution(master,5,6); s.AddCombatContribution(pet,42,13);
        s.AddCombatContribution(competitor,8,15);
        Config.AUTO_LOOT=0;
        verify(s.CopyDropSnapshot(),true,competitor,0,true,users(master,competitor),
                users(master),users(master,competitor),master,competitor);
        check(distribute(single(pet,5,8),false)==null,"manual pet routing");
        Config.AUTO_LOOT=2;
        verify(s.CopyDropSnapshot(),true,fallback,0,true,users(master,competitor),
                users(master),users(master,competitor),master,competitor);
        var d=verify(single(pet,5,8),true,fallback,0,true,NONE,users(master),
                users(master),master,competitor);
        check(d.PickableIn5Sec(pet) && d.PickableIn15Sec(pet),"pet owner rights");
    }

    static void collisionCases() throws Exception {
        // Seven keys sharing the last initial slot of a seven-group probe table.
        // Filling the table exercises both wraparound and the no-slack case.
        int[] ids={10001,10007,10018,10021,10030,10035,10037};
        User[] rows=Arrays.stream(ids).mapToObj(ContributeCheck::player).toArray(User[]::new);
        var ledger=new HateInfoList();
        for(int i=0;i<rows.length;i++) ledger.AddCombatContribution(rows[i],i+1,99);
        verify(ledger.CopyDropSnapshot(),true,rows[6],0,true,rows,users(rows[0]),rows,rows);

        User high=player(-7), low=player(88), wrong=player(89);
        wrong.setMap(new CTileMap(2,new byte[64][64],32736,32736,
                false,true,true,true,true,true,true,true,true,true,true,false));
        var other=new HateInfoList();
        other.AddCombatContribution(high,18,20);
        other.AddCombatContribution(low,16,20);
        other.AddCombatContribution(wrong,100,100);
        verify(other.CopyDropSnapshot(),true,high,0,true,users(high,low),users(low),
                users(low,high),high,low,wrong);
        wrong.lootPlayer().retire(wrong);
        verify(other.CopyDropSnapshot(),true,high,0,true,users(high,low),users(low),
                users(low,high),high,low,wrong);
    }

    static Snapshot largeCases() throws Exception {
        User[] players=new User[257];
        for(int i=0;i<players.length;i++) players[i]=player(1_000_000+(257-i)*1024);
        Snapshot sixtyFour=null;
        for(int n:new int[]{2,4,7,8,9,15,16,17,31,32,33,63,64,65,127,128,129,257}) {
            var ledger=new HateInfoList();
            User[] rows=Arrays.copyOf(players,n);
            for(int i=0;i<n;i++) ledger.AddCombatContribution(rows[i],n-i,40);
            var snap=ledger.CopyDropSnapshot();
            check(snap.GetCount()==n,"group count");
            verify(snap,true,rows[0],0,true,rows,users(rows[n-1]),rows,rows);
            verify(snap,false,rows[0],0,true,rows,NONE,NONE,rows);
            if (n==64) sixtyFour=snap;
            if (n==128) {
                User same=player(rows[51].getId());
                ledger.AddCombatContribution(same,0,1);
                same.lootPlayer().retire(same);
                verify(ledger.CopyDropSnapshot(),true,rows[0],0,true,rows,users(rows[51]),rows,rows);
            }
        }
        return sixtyFour;
    }

    /** Snapshot setup is outside measurement. A volatile escape keeps the result observable. */
    static void measure(String key,Snapshot snapshot,boolean damage) {
        var bean=(ThreadMXBean)ManagementFactory.getThreadMXBean();
        if(!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long tid=Thread.currentThread().threadId();
        int rounds=8_000;
        for(int i=0;i<3*rounds;i++) sink=distribute(snapshot,damage);
        // Take the minimum of warmed batches to exclude compilation transitions.
        long delta=Long.MAX_VALUE;
        for(int pass=0;pass<5;pass++) {
            long before=bean.getThreadAllocatedBytes(tid);
            for(int i=0;i<rounds;i++) sink=distribute(snapshot,damage);
            delta=Math.min(delta,bean.getThreadAllocatedBytes(tid)-before);
        }
        check(delta>0 && sink!=null,"allocation counter");
        System.out.println("OBSERVATION "+key+"BytesPerCall="+Math.round((double)delta/rounds));
    }
    static void run() throws Exception {
        Config.MAX_PT=8; Config.PARTY_LOOT_RANGE=14; Config.AUTO_LOOT=2;
        var template=new CNPCClassConst();
        template.set_hp(100); template.set_level(3); template.set_name("Training"); template.set_nameid("$100");
        template.setImpl("CNPC");
        victim=new CNPC(template); victim.setLocation(X,Y,0); victim.setId(401);
        fallback=player(7001);
        tick=CContributeData.class.getDeclaredField("droppedTick");
        tick.setAccessible(true);
        var party=partyCases(); var three=soloCases();
        offlineCases(); petCases(); collisionCases();
        var many=largeCases();
        System.out.println("PASS contribution rights, routing, offline ties and pickup windows checks="+checks+
                " hash="+Long.toUnsignedString(digest,16));
        measure("contributeParty1",party,true);
        measure("contributeSolo3",three,true);
        measure("contributeSolo64",many,true);
        measure("contributeRoute64",many,false);
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
