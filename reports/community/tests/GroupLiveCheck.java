import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import l1j.server.Config;
import l1j.server.server.model.CChatParty;
import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.User;

/** Standalone group APIs. No network session, fee, persistence or packet dispatcher. */
public final class GroupLiveCheck {
    static final boolean updated = Boolean.getBoolean("rkern.community");
    static int id = 5500;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static final class Member extends User {
        boolean retireOnParty, retireOnChat;
        Member() {
            setId(id++);
            setName("Group" + getId());
            setMap((short)0);
            setMaxHp(100);
            setCurrentHp(100);
        }
        // Pause publication exactly where logout could see a null back-reference.
        void claim() {
            try {
                var method = User.class.getDeclaredMethod("claimLogout");
                method.setAccessible(true);
                check((Boolean)method.invoke(this));
                check(isLogoutStarted() && getParty() == null && getChatParty() == null);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        @Override public void setParty(CParty party) {
            if (party != null && retireOnParty) { retireOnParty = false; claim(); }
            super.setParty(party);
        }
        @Override public void setChatParty(CChatParty party) {
            if (party != null && retireOnChat) { retireOnChat = false; claim(); }
            super.setChatParty(party);
        }
    }

    static void retirement() {
        Member leader = new Member(), other = new Member();
        leader.setPartyType(0);
        leader.retireOnParty = true;
        CParty pair = CParty.acceptInvite(leader, other, 1);
        check(leader.isLogoutStarted());
        boolean staleLeader = other.getParty() != null && other.getParty().isMember(leader);
        check(staleLeader != updated);
        if (updated) check(pair == null && leader.getParty() == null
                && other.getParty() == null && leader.getPartyType() == 0);
        else check(leader.getParty() == pair && pair.getNumOfMembers() == 2);

        Member inviter = new Member(), replier = new Member();
        inviter.setPartyType(0);
        replier.retireOnParty = true;
        CParty rejected = CParty.acceptInvite(inviter, replier, 1);
        check(replier.isLogoutStarted() && replier.getParty() == null && inviter.getParty() == null);
        if (updated) check(rejected == null && inviter.getPartyType() == 0);
        else check(rejected != null && rejected.getNumOfMembers() == 0);
        System.out.println("PASS retiring replier detached from both players");

        Member a = new Member(), b = new Member(), retired = new Member();
        CChatParty chat = new CChatParty();
        chat.addMember(a);
        chat.addMember(b);
        retired.retireOnChat = true;
        chat.addMember(retired);
        check(retired.isLogoutStarted());
        boolean staleChat = chat.isMember(retired);
        check(staleChat != updated && (retired.getChatParty() == null) == updated);
        check(chat.getNumOfMembers() == (updated ? 2 : 3));
        check(chat.isLeader(a) && chat.isMember(b));
        Member late = new Member();
        late.claim();
        chat.addMember(late);
        check(!chat.isMember(late) && late.getChatParty() == null);
        check(CParty.acceptInvite(late, new Member(), 0) == null);
        System.out.printf("OBSERVATION directAdmission retainedInviter=%d retainedChatMember=%d%n",
                staleLeader ? 1 : 0, staleChat ? 1 : 0);
        System.out.println("PASS already retired users refused and original chat members preserved");
    }

    static void chat() {
        Member a = new Member(), b = new Member(), c = new Member();
        var chat = new CChatParty();
        chat.addMember(a); chat.addMember(b); chat.addMember(c);
        chat.addMember(c);
        var users = chat.getMembers();
        users[0] = null;
        check(chat.getLeader() == a && chat.getNumOfMembers() == 3);
        chat.kickMember(b);
        check(b.getChatParty() == null && Arrays.equals(chat.getMembers(), new User[]{a,c}));
        chat.leaveMember(c);
        check(chat.getNumOfMembers() == 0 && a.getChatParty() == null && c.getChatParty() == null);
        System.out.println("PASS chat join order, duplicate suppression, kick, detached copy and dissolution");
    }

    static void transfers(CParty party, Member a, Member b, int count) {
        for (int i=0; i<count; i+=2) {
            party.HandOverMaster(a,b);
            party.HandOverMaster(b,a);
        }
        check(party.getLeader() == a);
    }

    static void roster() throws Exception {
        Member a = new Member(), b = new Member();
        CParty party = CParty.acceptInvite(a,b,1);
        for (int i=2;i<8;i++) check(party.tryAddMember(new Member()));
        var count = Class.forName("l1j.server.server.model.CPartyRoomInfo")
                .getDeclaredMethod("MemberCount", User.class, CParty.class, long.class);
        count.setAccessible(true);
        final long identity = party.GetLootIdentity();
        check((int)count.invoke(null,a,party,identity) == 8);
        var snapshots = new IdentityHashMap<List<User>,Boolean>();
        var arrays = new IdentityHashMap<Object,Boolean>();
        var players = CParty.Roster.class.getDeclaredField("players");
        players.setAccessible(true);
        var original = party.GetAllMember();
        var view = party.getList();
        var bSlot = party.GetAuraMembership(b);
        party.setPartyMark(a,b,7);
        for (int i=0;i<21;i++) {
            var old = party.GetAllMember();
            snapshots.put(party.getList(), true);
            arrays.put(players.get(old),true);
            if (i == 20) break;
            var previous = old.GetLeader();
            var next = previous == a ? b : a;
            party.HandOverMaster(previous,next);
            check(party.GetAllMember() != old && old.GetLeader() == previous && party.getLeader() == next);
            check((int)count.invoke(null,previous,party,identity) == 0);
            check((int)count.invoke(null,next,party,identity) == 8);
            check(party.GetAuraMembership(b) == bSlot && party.GetAllMember().applyAsInt(1) == 7);
        }
        check(arrays.size() == (updated ? 1 : 21) && snapshots.size() == arrays.size());
        System.out.printf("OBSERVATION leaderChanges=20 distinctPlayerArrays=%d distinctMemberViews=%d%n",
                arrays.size(), snapshots.size());

        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        transfers(party,a,b,4000);
        long[] sample = new long[5];
        for (int i=0;i<sample.length;i++) {
            long before = bean.getCurrentThreadAllocatedBytes();
            transfers(party,a,b,2000);
            sample[i] = bean.getCurrentThreadAllocatedBytes()-before;
        }
        Arrays.sort(sample);
        System.out.printf("OBSERVATION handovers=2000 medianAllocatedBytes=%d%n", sample[2]);
        User[] copy = party.getMembers();
        copy[0] = null;
        check(view.get(0) == a && party.getMembers()[0] == a);
        try { view.set(0,b); throw new AssertionError(); }
        catch (UnsupportedOperationException expected) { }
        try { view.iterator().remove(); throw new AssertionError(); }
        catch (UnsupportedOperationException expected) { }
        party.leaveMember(b);
        check(view.size() == 8 && view.get(1) == b && original.IsMember(b));
        check(!party.isMember(b) && party.getList().size() == 7 && party.getList() != view);
        check(party.tryAddMember(b) && party.GetAuraMembership(b) != bSlot);
        check(party.getList().get(7) == b && party.GetAllMember().applyAsInt(7) == 0);
        check((int)count.invoke(null,a,party,identity+1) == 0);
        System.out.println("PASS leader-specific recruitment, immutable views, old snapshots and fresh rejoin slots");
    }

    public static void main(String[] args) {
        try {
            Config.MAX_PT = 8;
            Config.MAX_CHAT_PT = 8;
            retirement();
            chat();
            roster();
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
