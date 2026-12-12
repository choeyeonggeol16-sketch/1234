package l1j.server.server.model;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Clan.ClanMember;

public final class PledgeTest {
    static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
    static void unmodifiable(Runnable action) {
        try { action.run(); throw new AssertionError("mutable view"); }
        catch (UnsupportedOperationException expected) { }
    }
    // Exercise the memory-only name removal on both builds without dispatching a DB job.
    static Object roster(L1Clan clan) throws Exception {
        Field f = L1Clan.class.getDeclaredField("clanMemberList");
        f.setAccessible(true);
        return f.get(clan);
    }
    static ClanMember removeName(L1Clan clan, String name) throws Exception {
        Object roster = roster(clan);
        Method m = roster.getClass().getDeclaredMethod("RemoveDbMember", String.class);
        m.setAccessible(true);
        return (ClanMember) m.invoke(roster, name);
    }
    static void basic() throws Exception {
        L1Clan c = new L1Clan();
        var live = c.getClanMemberList();
        check(c.getClanMemberList() == live && live instanceof RandomAccess, "stable list");
        c.addLoadedClanMember("한글", 2, 90);
        c.addLoadedClanMember("ABC", 3, 11);
        c.addLoadedClanMember("abc", 5, 0);
        c.addLoadedClanMember("ABC", 6, -1);
        var frozen = c.getClanMemberSnapshot();
        var iter = live.iterator();
        var sub = live.subList(1,3);
        var stream = c.createMembersStream();
        var arr = live.toArray(new ClanMember[0]);
        check(live.size()==4 && Arrays.equals(c.getAllMembersName(), new String[]{"한글","ABC","abc"}), "order & duplicate");
        check(c.getAllMembersFP().equals("한글 ABC abc ABC "), "all names FP");
        check(c.getRosterRevision() == 4 && removeName(c,"Abc")==null, "case-sensitive removal");
        c.renameRosterMember(11,"abc","renamed");
        c.setClanMemberRank(11,3);
        check(c.getRosterRevision()==4, "unchanged rank & wrong-case rename");
        c.setClanMemberRank(11,5);
        c.renameRosterMember(11,"ABC","New");
        c.addLoadedClanMember("ABC",9,11);
        check(c.getRosterRevision()==7 && c.GetDbMember(11)==arr[1] && arr[1].name.equals("ABC") && arr[1].rank==9, "in-place upsert");
        check(removeName(c,"ABC")==arr[1] && c.GetDbMember(-1)==arr[3], "first exact duplicate");
        check(c.RemoveDbMember(90)==arr[0] && c.RemoveDbMember(90)==null, "idempotent deletion");
        check(c.getRosterRevision()==9 && c.GetDbMemberCount()==2, "removal revision");
        c.addLoadedClanMember("Other",10,11);
        check(c.GetDbMember(11)!=arr[1] && live.get(2).memberId==11, "remove/rejoin last");
        check(frozen.equals(Arrays.asList(arr)) && stream.toList().equals(frozen), "frozen structure");
        check(sub.equals(frozen.subList(1,3)), "old sublist");
        for (var e:arr) check(iter.next()==e, "old iterator");
        check(!iter.hasNext(), "iterator end");
        unmodifiable(iter::remove);
        unmodifiable(live::clear);
        unmodifiable(() -> frozen.set(0, arr[2]));
        unmodifiable(() -> sub.set(0,arr[1]));
        c.GetDbMember(-1).name="Changed";
        check(removeName(c,"ABC")==null && removeName(c,"Changed")==arr[3], "public field edit");
        c.RemoveDbMember(0);
        c.RemoveDbMember(11);
        check(c.GetDbMemberCount()==0 && live.isEmpty() && frozen.size()==4, "empty");
        System.out.println("roster views, revisions, first exact name, case, ID and rejoin OK");
    }
    record Info(String name, int rank) {}
    static void simulate() throws Exception {
        L1Clan c = new L1Clan();
        var expected = new LinkedHashMap<Integer,Info>();
        Random r = new Random(871731L);
        var names = new String[]{"a","A","한글","XYZ","","XyZ","𐐀"};
        long rev=0, digest=0;
        for (int step=0; step<20000; step++) {
            int id=r.nextInt(96)-30, rank=r.nextInt(16);
            String name=names[r.nextInt(names.length)];
            var old=expected.get(id);
            switch (r.nextInt(8)) {
                case 0,1,2 -> {
                    c.addLoadedClanMember(name,rank,id);
                    expected.put(id,new Info(name, rank)); rev++;
                }
                case 3 -> {
                    var got=c.RemoveDbMember(id);
                    check((got!=null)==(old!=null),"remove ID");
                    if (old!=null) { expected.remove(id); rev++; }
                }
                case 4 -> {
                    var got=removeName(c,name);
                    var key=expected.entrySet().stream().filter(e->name.equals(e.getValue().name)).map(Map.Entry::getKey).findFirst().orElse(null);
                    check(key==null?got==null:got!=null && key==got.memberId,"remove name");
                    if (key!=null) {expected.remove(key); rev++;}
                }
                case 5 -> {
                    c.setClanMemberRank(id,rank);
                    if (old!=null && old.rank!=rank) { expected.put(id,new Info(old.name,rank)); rev++; }
                }
                case 6 -> {
                    String from=old!=null && r.nextBoolean()?old.name:names[r.nextInt(names.length)];
                    c.renameRosterMember(id,from,name);
                    if (old!=null && from.equals(old.name) && !from.equals(name)) {expected.put(id,new Info(name,old.rank)); rev++;}
                }
                case 7 -> { c.invalidateRosterDetails(); rev++; }
            }
            var list=c.getClanMemberSnapshot();
            check(c.getRosterRevision()==rev && list.size()==expected.size() && list.size()==c.GetDbMemberCount(),"metadata");
            int i=0;
            for (var e:expected.entrySet()) {
                ClanMember got=list.get(i++);
                check(got==c.GetDbMember(e.getKey()) && got.memberId==e.getKey() && got.name.equals(e.getValue().name) && got.rank==e.getValue().rank, "ID, order or value");
                digest=31*digest+got.memberId+got.rank+got.name.hashCode();
            }
        }
        System.out.printf("20000 operations OK revision=%d count=%d digest=%016x%n",rev,expected.size(),digest);
    }
    static void concurrent() throws Exception {
        L1Clan c=new L1Clan();
        var barrier=new CyclicBarrier(5);
        var jobs=new ArrayList<Future<?>>();
        try(var exec=Executors.newFixedThreadPool(5)) {
            for (int k=0;k<3;k++) {
                int base=k*100;
                jobs.add(exec.submit(()->{
                    barrier.await();
                    for(int i=0;i<4000;i++) {
                        int id=base+i%40;
                        c.addLoadedClanMember("m"+id,7,id);
                        if(i%3==0) c.RemoveDbMember(id);
                    }
                    return null;
                }));
            }
            for(int k=0;k<2;k++) jobs.add(exec.submit(()->{
                barrier.await();
                for(int i=0;i<5000;i++) {
                    var list=c.getClanMemberSnapshot();
                    var arr=list.toArray();
                    var seen=new HashSet<Integer>();
                    for(var m:list) check(m!=null && seen.add(m.memberId) && m.name.equals("m"+m.memberId),"torn/duplicate row");
                    check(Arrays.equals(arr,list.toArray()),"snapshot changed");
                }
                return null;
            }));
            for(var job:jobs) job.get(20,TimeUnit.SECONDS);
        }
        check(c.GetDbMemberCount()==78 && c.getRosterRevision()==16002,"after concurrent writes");
        System.out.println("3 writers, 2 readers OK revision="+c.getRosterRevision()+" count="+c.GetDbMemberCount());
    }

    static L1PcInstance actor(int id, int clanId) {
        var pc=new L1PcInstance();
        pc.setId(id);
        pc.setName("p"+id);
        pc.setClanid(clanId);
        pc.setOnlineStatus(1);
        CWorld.getInstance().storeObject(pc);
        return pc;
    }
    static List<Integer> serve(L1Clan c) throws Exception {
        Object roster=roster(c);
        List<Integer> result=new ArrayList<>();
        c.ServeForAllMember((clan,pc,speaker,channel,buffer)->{
            check(!Thread.holdsLock(roster), "callback inside roster lock");
            result.add(pc.getId());
        }, null, 4, null);
        return result;
    }
    static void online() throws Exception {
        CWorld w=CWorld.getInstance();
        var c=new L1Clan();
        c.setClanId(332211);
        c.setClanName("Roster");
        w.storeClan(c);
        for (int id:new int[]{21003,21002,21001,21004}) c.addLoadedClanMember("p"+id,8,id);
        check(serve(c).isEmpty() && c.GetMemberCounts()==(4L<<32), "empty online");
        var a=actor(21001,c.getClanId());
        var b=actor(21002,c.getClanId());
        var other=actor(21003,4);
        var outsider=actor(21005,c.getClanId());
        var expected=List.of(21002,21001);
        check(c.hasAtLeastOnlineMembers(2) && !c.hasAtLeastOnlineMembers(3), "threshold");
        check(c.GetMemberCounts()==(4L<<32|2) && c.getOnlineMemberCount()==2,"counts");
        check(c.isOnlineMember(a) && !c.isOnlineMember(other) && !c.isOnlineMember(outsider),"identity");
        check(serve(c).equals(expected) && serve(c).equals(expected),"cached service order");
        check(c.onlinePlayers().toList().equals(List.of(b,a)) && Arrays.asList(c.getOnlineClanMember()).equals(List.of(b,a)), "online roster order");
        check(c.getOnlineMembersFP().equals("p21002 p21001 "), "online names");
        var prev=c.createOnlineMembers();
        c.RemoveDbMember(21002);
        check(c.GetMemberCounts()==(3L<<32|1) && serve(c).equals(List.of(21001)), "roster eviction");
        c.addLoadedClanMember("p21002",3,21002);
        check(prev.map(m->m.memberId).toList().equals(List.of(21001)), "old member no longer valid");
        check(serve(c).equals(List.of(21001,21002)), "updated service order");
        var successor=actor(21001,c.getClanId());
        check(!c.isOnlineMember(a) && c.isOnlineMember(successor) && serve(c).equals(List.of(21001,21002)), "PC replaced");
        b.setOnlineStatus(0);
        check(c.getOnlineMemberCount()==1 && serve(c).equals(List.of(21001)), "offline");
        c.TryBeginDismiss();
        check(!c.isOnlineMember(successor) && serve(c).isEmpty(), "dismissal");
        c.CancelDismiss();
        check(c.isOnlineMember(successor),"dismissal rollback");
        w.removeObject(successor);
        check(c.getOnlineMemberCount()==0 && c.GetMemberCounts()==(4L<<32),"left");
        w.removeObject(b); w.removeObject(other); w.removeObject(outsider); w.removeClan(c);
        System.out.println("CWorld online counts, service order, unlocked callback, rejoin, replacement and dismissal OK");
    }
    public static void main(String[] args) throws Exception {
        basic(); simulate(); concurrent(); online();
    }
}
